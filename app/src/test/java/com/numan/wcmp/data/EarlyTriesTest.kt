package com.numan.wcmp.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.numan.wcmp.core.security.evidence.PhotoStore
import com.numan.wcmp.data.local.database.WcmpDatabase
import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.data.local.database.entity.VaultEvidenceEntity
import com.numan.wcmp.domain.evidence.PhotoProblem
import com.numan.wcmp.domain.protection.PhoneLockLog
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What was noted between a restart and the first unlock has to arrive whole, whenever WCMP is stopped. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class EarlyTriesTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val early = newDatabase()
    private val main = newDatabase()
    private val earlyFiles by lazy { folder.newFolder("early") }
    private val mainFiles by lazy { folder.newFolder("main") }

    private fun newDatabase() = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Application>(), WcmpDatabase::class.java
    ).allowMainThreadQueries().build()

    @After
    fun close() {
        early.close()
        main.close()
    }

    private suspend fun move(to: File = mainFiles) = EarlyTries(early, earlyFiles, main, to).moveAll(processStartedAt = STARTED)

    private suspend fun note(
        id: String, tries: Int = 2, photos: Int = 0, problem: PhotoProblem? = null, time: Long = STARTED + 1
    ) =
        early.securityEventDao().insertEvent(
            SecurityEventEntity(
                id = id, type = PhoneLockLog.EVENT_TYPE, severity = "HIGH", title = "", description = "", trigger = "",
                timestamp = time, evidenceCount = photos, duration = 0, status = PhoneLockLog.STATUS_OPEN,
                metadata = tries.toString(), photoProblem = problem?.name
            )
        )

    private suspend fun addPhoto(id: String, eventId: String) {
        PhotoStore.file(earlyFiles, id).apply { parentFile!!.mkdirs() }.writeText("encrypted $id")
        early.vaultEvidenceDao().insertEvidence(
            VaultEvidenceEntity(
                id = id, title = "", type = "PHOTO", relatedEventId = eventId, timestamp = 1_000, size = "", category = "",
                storageStatus = "", isEncrypted = true, encryptionVersion = 2
            )
        )
    }

    private suspend fun entry(id: String) = main.securityEventDao().observeEventById(id).first()
    private suspend fun photoIds() = main.vaultEvidenceDao().observeAllEvidence().first().map { it.id }

    private suspend fun assertNothingLeft() {
        assertEquals(emptyList<Any>(), early.securityEventDao().observeAllEvents().first())
        assertEquals(emptyList<Any>(), early.vaultEvidenceDao().observeAllEvidence().first())
        assertEquals(emptyList<String>(), PhotoStore.folder(earlyFiles).list().orEmpty().toList())
    }

    @Test
    fun `a try comes over with its photo`() = runBlocking {
        note("a", tries = 3, photos = 1)
        addPhoto("p", "a")
        assertEquals(1, move())

        assertEquals("3", entry("a")?.metadata)
        assertEquals(1, entry("a")?.evidenceCount)
        assertEquals(listOf("p"), photoIds())
        assertEquals("encrypted p", PhotoStore.file(mainFiles, "p").readText())
        assertNothingLeft()
    }

    @Test
    fun `a photo that is still being taken follows, and what happened since stays`() = runBlocking {
        note("a", problem = PhotoProblem.PENDING)
        assertEquals("Not finished, so nobody is told yet", 0, move())
        assertEquals(PhotoProblem.PENDING.name, entry("a")?.photoProblem)

        // Meanwhile it goes on in the real database
        main.securityEventDao().setPhoneLockTries("a", "4", 9_000)
        main.securityEventDao().endPhoneLockTries("a", "12000")
        addPhoto("p", "a")
        early.securityEventDao().setPhotoResult("a", 1, null)

        assertEquals(1, move())
        val entry = entry("a")!!
        assertEquals(listOf("4", "12000", 1), listOf(entry.metadata, entry.status, entry.evidenceCount))
        assertNull(entry.photoProblem)
        assertEquals(listOf("p"), photoIds())
        assertNothingLeft()
    }

    /** The photo is written down a moment before its entry says so. */
    @Test
    fun `moving between those two loses nothing`() = runBlocking {
        note("a", problem = PhotoProblem.PENDING)
        addPhoto("p", "a")
        move()
        assertEquals(listOf("p"), photoIds())

        early.securityEventDao().setPhotoResult("a", 1, null)
        assertEquals(1, move())
        assertEquals(1, entry("a")?.evidenceCount)
        assertNull(entry("a")?.photoProblem)
        assertNothingLeft()
    }

    @Test
    fun `the reason for no photo comes over too`() = runBlocking {
        note("a", problem = PhotoProblem.NO_SCREEN)
        note("slip", tries = 1)
        assertEquals("One slip is nothing to tell the owner about", 1, move())
        assertEquals(PhotoProblem.NO_SCREEN.name, entry("a")?.photoProblem)
        assertEquals(PhoneLockLog.STATUS_OPEN, entry("slip")?.status)
        assertNothingLeft()
    }

    @Test
    fun `when it can't be moved it is still there the next time`() = runBlocking {
        note("a", photos = 1)
        addPhoto("p", "a")
        val noFolder = folder.newFile("not a folder")
        assertThrows(Exception::class.java) { runBlocking { move(to = noFolder) } }
        assertTrue(PhotoStore.file(earlyFiles, "p").exists())

        assertEquals(1, move())
        assertEquals("encrypted p", PhotoStore.file(mainFiles, "p").readText())
        assertNothingLeft()
    }

    @Test
    fun `WCMP was stopped while it took the photo`() = runBlocking {
        note("a", problem = PhotoProblem.PENDING, time = STARTED - 1)
        assertEquals(1, move())
        assertEquals(PhotoProblem.INTERRUPTED.name, entry("a")?.photoProblem)
        assertNothingLeft()
    }

    @Test
    fun `deleting everything covers what is still waiting`() = runBlocking {
        note("a", problem = PhotoProblem.PENDING)
        addPhoto("p", "a")
        EarlyTries(early, earlyFiles, main, mainFiles).deleteAll()
        assertNothingLeft()
        assertEquals(0, move())
        assertNull(entry("a"))
    }

    @Test
    fun `a photo that was never written down doesn't stay`() = runBlocking {
        val lost = PhotoStore.file(earlyFiles, "lost").apply { parentFile!!.mkdirs() }.apply { writeText("x") }
        note("a", problem = PhotoProblem.PENDING)
        move()
        assertTrue("It may be about to be", lost.exists())
        early.securityEventDao().setPhotoResult("a", 0, PhotoProblem.CAMERA_FAILED.name)
        move()
        assertFalse(lost.exists())
    }
}

private const val STARTED = 1_000L
