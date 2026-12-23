package com.numan.wcmp.feature.activity

import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.domain.evidence.PhotoProblem
import com.numan.wcmp.domain.protection.GapCause
import com.numan.wcmp.feature.vault.model.VaultCategory
import com.numan.wcmp.feature.vault.model.VaultEvidence
import com.numan.wcmp.feature.vault.model.VaultEvidenceType
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AttemptTest {

    private fun event(id: String, type: String, time: Long, label: String? = null) = SecurityEventEntity(
        id = id, type = type, severity = "HIGH", title = "", description = "", trigger = "",
        packageName = "com.chat", applicationLabel = label, timestamp = time, evidenceCount = 0, duration = 0
    )

    private fun photo(id: String, relatedEvent: String, time: Long) = VaultEvidence(
        id = id, title = "", type = VaultEvidenceType.PHOTO, relatedEvent = relatedEvent,
        timestamp = time.toString(), size = "", category = VaultCategory.PHOTOS
    )

    @Test
    fun `a photo is shown with the try it belongs to`() {
        val attempts = buildAttempts(
            listOf(event("e1", "AUTHENTICATION_FAILED", 10, "Messages")),
            listOf(photo("p1", "e1", 9))
        )
        assertEquals(1, attempts.size)
        assertEquals(Attempt.Kind.FAILED, attempts[0].kind)
        assertEquals("Messages", attempts[0].appName)
        assertEquals("p1", attempts[0].photoId)
    }

    @Test
    fun `a try without a photo says why, if WCMP knows`() {
        val missed = event("e1", "AUTHENTICATION_CANCELLED", 10).copy(photoProblem = "SCREEN_GONE")
        val older = event("e2", "AUTHENTICATION_CANCELLED", 5)
        val fromNewerVersion = event("e3", "AUTHENTICATION_CANCELLED", 1).copy(photoProblem = "SOMETHING_NEW")
        assertEquals(
            listOf(PhotoProblem.SCREEN_GONE, null, null),
            buildAttempts(listOf(missed, older, fromNewerVersion), emptyList()).map { it.photoProblem }
        )
    }

    @Test
    fun `a gap says why and until when, and is not a try`() {
        val open = event("g1", "PROTECTION_OFF", 100).copy(trigger = "ACCESS_OFF", status = "OPEN")
        val ended = event("g2", "PROTECTION_OFF", 50).copy(trigger = "SOMETHING_NEW", status = "ENDED", duration = 7)
        val entries = buildAttempts(listOf(open, ended), emptyList())
        assertEquals(
            listOf(ProtectionGap(GapCause.ACCESS_OFF, null), ProtectionGap(null, 57)), entries.map { it.gap }
        )
        assertEquals(0, entries.countNew(0))
    }

    @Test
    fun `older entries without a name use the installed app's name`() {
        val events = listOf(event("e1", "AUTHENTICATION_CANCELLED", 10))
        assertEquals("Messages", buildAttempts(events, emptyList(), mapOf("com.chat" to "Messages"))[0].appName)
        assertNull(buildAttempts(events, emptyList())[0].appName)
    }

    @Test
    fun `just opening a locked app is not listed as a try`() {
        assertEquals(emptyList<Attempt>(), buildAttempts(listOf(event("e", "PROTECTED_APP_ACCESS", 1)), emptyList()))
    }

    @Test
    fun `a photo whose entry was lost can still be seen`() {
        val attempts = buildAttempts(emptyList(), listOf(photo("p1", "gone", 5), photo("p2", "MANUAL_TEST", 6)))
        assertEquals(listOf(Attempt.Kind.TEST_PHOTO, Attempt.Kind.FAILED), attempts.map { it.kind })
    }

    @Test
    fun `newest first`() {
        val events = listOf(event("a", "AUTHENTICATION_FAILED", 1), event("b", "AUTHENTICATION_SUCCESS", 2))
        assertEquals(listOf("b", "a"), buildAttempts(events, emptyList()).map { it.id })
    }

    private fun attempt(kind: Attempt.Kind, time: Long) =
        Attempt("$kind$time", kind, "com.chat", "Messages", time, null)

    @Test
    fun `only failed tries since the last look count as new`() {
        val attempts = listOf(
            attempt(Attempt.Kind.FAILED, 30), attempt(Attempt.Kind.UNLOCKED, 25),
            attempt(Attempt.Kind.LEFT, 20), attempt(Attempt.Kind.FAILED, 10)
        )
        assertEquals(2, attempts.countNew(seenAt = 10))
        assertEquals(0, attempts.countNew(seenAt = 30))
    }

    @Test
    fun `the week counts failed tries by day and ends today`() {
        val today = LocalDate.of(2026, 3, 2)
        fun at(day: LocalDate, hour: Int) =
            day.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        val week = listOf(
            attempt(Attempt.Kind.FAILED, at(today, 9)),
            attempt(Attempt.Kind.LEFT, at(today, 0)),
            attempt(Attempt.Kind.UNLOCKED, at(today, 10)),
            attempt(Attempt.Kind.FAILED, at(today.minusDays(6), 23)),
            attempt(Attempt.Kind.FAILED, at(today.minusDays(7), 23))
        ).lastSevenDays(today)

        assertEquals(listOf(1, 0, 0, 0, 0, 0, 2), week.map { it.count })
        assertEquals(today, week.last().day)
    }

    @Test
    fun `a week is only called unusual next to weeks that are known`() {
        val today = LocalDate.of(2026, 12, 22)
        fun on(daysAgo: Long) = today.minusDays(daysAgo).atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        fun attempt(kind: Attempt.Kind, daysAgo: Long) = Attempt("id", kind, "chat", "Messages", on(daysAgo), null)
        fun tries(count: Int, daysAgo: Long) = List(count) { attempt(Attempt.Kind.FAILED, daysAgo) }
        fun first(daysAgo: Long) = listOf(attempt(Attempt.Kind.UNLOCKED, daysAgo))

        assertNull("A new owner has nothing to compare with", (tries(9, 0) + first(19)).usualWhenUnusual(today))
        assertEquals("Two quiet weeks", 0, (tries(3, 0) + first(20)).usualWhenUnusual(today))
        assertNull("Two are too few", (tries(2, 0) + first(20)).usualWhenUnusual(today))
        // The four weeks before had 2 each
        val before = listOf(8L, 15L, 22L, 29L).flatMap { tries(2, it) } + first(34)
        assertEquals(2, (tries(2, 6) + tries(2, 1) + before).usualWhenUnusual(today))
        assertNull("Not clearly more", (tries(3, 1) + before).usualWhenUnusual(today))
        assertNull("The owner getting in is no try", (first(0) + first(1) + first(2) + before).usualWhenUnusual(today))
        assertNull(emptyList<Attempt>().usualWhenUnusual(today))
    }
}
