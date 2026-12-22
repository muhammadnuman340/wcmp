package com.numan.wcmp.data.repository

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.numan.wcmp.data.local.database.WcmpDatabase
import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.data.local.preferences.WcmpPreferences
import com.numan.wcmp.domain.evidence.PhotoProblem
import com.numan.wcmp.feature.vault.model.VaultCategory
import com.numan.wcmp.feature.vault.model.VaultEvidence
import com.numan.wcmp.feature.vault.model.VaultEvidenceType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What is written down, read back from a real database. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SecurityRecordsTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val database = Room.inMemoryDatabaseBuilder(context, WcmpDatabase::class.java)
        .allowMainThreadQueries().build()
    private val repository = DefaultSecurityRepository(
        database.securityEventDao(), database.vaultEvidenceDao(), database.protectedAppDao(), WcmpPreferences(context)
    )

    @After
    fun close() = database.close()

    private fun event(id: String, type: String, time: Long, problem: String? = null, status: String? = null) =
        SecurityEventEntity(
            id = id, type = type, severity = "", title = "", description = "", trigger = "",
            timestamp = time, evidenceCount = 0, duration = 0, status = status, photoProblem = problem
        )

    private suspend fun problemOf(id: String) = repository.getSecurityEvent(id).first()!!.photoProblem

    @Test
    fun `a photo that was cut off gets its reason when WCMP starts again`() = runBlocking {
        repository.insertSecurityEvent(event("before", "AUTHENTICATION_FAILED", 10, PhotoProblem.PENDING.name))
        repository.insertSecurityEvent(event("from an old version", "AUTHENTICATION_FAILED", 10))
        repository.insertSecurityEvent(event("being taken now", "AUTHENTICATION_FAILED", 30, PhotoProblem.PENDING.name))

        repository.markInterruptedPhotos(startedAt = 20)

        assertEquals("INTERRUPTED", problemOf("before"))
        assertNull(problemOf("from an old version"))
        assertEquals("PENDING", problemOf("being taken now"))
    }

    @Test
    fun `only failed tries are counted, and only new ones`() = runBlocking {
        repository.insertSecurityEvent(event("1", "AUTHENTICATION_FAILED", 10))
        repository.insertSecurityEvent(event("2", "AUTHENTICATION_CANCELLED", 20))
        repository.insertSecurityEvent(event("3", "AUTHENTICATION_FAILED", 21))
        repository.insertSecurityEvent(event("4", "AUTHENTICATION_SUCCESS", 22))
        assertEquals(2, repository.countFailedTriesSince(10))
    }

    @Test
    fun `a gap is found while it is open and closed with its length`() = runBlocking {
        repository.insertSecurityEvent(event("gap", "PROTECTION_OFF", 100, status = "OPEN"))
        assertEquals("gap", repository.openProtectionGap()?.id)
        repository.endProtectionGap("gap", 50)
        assertNull(repository.openProtectionGap())
        assertEquals(50, repository.getSecurityEvent("gap").first()!!.duration)
    }

    @Test
    fun `the same error over and over is kept once an hour, and at most 50 are kept`() = runBlocking {
        val minute = 60_000L
        listOf(0, 1, 59, 61).forEach { repository.addProblem("Taking a photo", "Camera in use", it * minute) }
        assertEquals(listOf(61 * minute, 0L), repository.observeProblems().first().map { it.timestamp })

        repeat(70) { repository.addProblem("Taking a photo", "Error $it", 1000 * minute + it) }
        val kept = repository.observeProblems().first()
        assertEquals(50, kept.size)
        assertEquals("Error 69", kept.first().description)
    }

    @Test
    fun `a photo keeps the time it was taken`() = runBlocking {
        val photo = VaultEvidence(
            id = "p", title = "", type = VaultEvidenceType.PHOTO, relatedEvent = "e", timestamp = "1234",
            size = "", category = VaultCategory.PHOTOS, isEncrypted = true
        )
        repository.insertVaultEvidence(photo)
        assertEquals("1234", repository.observeVaultEvidence().first().single().timestamp)
        assertEquals("STORED", database.vaultEvidenceDao().observeAllEvidence().first().single().storageStatus)
    }
}
