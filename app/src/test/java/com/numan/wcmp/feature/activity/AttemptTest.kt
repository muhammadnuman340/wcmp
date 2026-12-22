package com.numan.wcmp.feature.activity

import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.feature.vault.model.VaultCategory
import com.numan.wcmp.feature.vault.model.VaultEvidence
import com.numan.wcmp.feature.vault.model.VaultEvidenceType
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
}
