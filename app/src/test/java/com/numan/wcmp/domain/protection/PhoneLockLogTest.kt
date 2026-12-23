package com.numan.wcmp.domain.protection

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.numan.wcmp.data.local.database.WcmpDatabase
import com.numan.wcmp.domain.evidence.EvidenceCaptureCoordinator
import com.numan.wcmp.domain.evidence.EvidenceCaptureRequest
import com.numan.wcmp.domain.evidence.EvidenceCaptureResult
import com.numan.wcmp.domain.evidence.PhotoProblem
import com.numan.wcmp.feature.activity.Attempt
import com.numan.wcmp.feature.activity.PhoneLockTries
import com.numan.wcmp.feature.activity.buildAttempts
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Wrong PINs, patterns and passwords on the phone's own lock. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PhoneLockLogTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Application>(), WcmpDatabase::class.java
    ).allowMainThreadQueries().setQueryExecutor(Runnable::run).setTransactionExecutor(Runnable::run).build()
    private val dao = database.securityEventDao()

    private var whyNoPhoto: PhotoProblem? = null
    private var photoAfter = 2
    private var cameraResult: EvidenceCaptureResult = EvidenceCaptureResult.Failure(PhotoProblem.CAMERA_FAILED, "")
    private val photosOf = mutableListOf<String?>()
    private val opened = mutableListOf<String>()
    private var told = 0

    @After
    fun close() = database.close()

    private fun TestScope.newLog() = PhoneLockLog(
        events = dao,
        evidence = object : EvidenceCaptureCoordinator {
            override suspend fun requestCapture(request: EvidenceCaptureRequest): EvidenceCaptureResult {
                photosOf += request.relatedEventId
                return cameraResult
            }
        },
        photoAfter = { photoAfter },
        whyNoPhoto = { whyNoPhoto },
        openPhotoScreen = { opened += it },
        onFailedTry = { told++ },
        scope = backgroundScope,
        now = { START + testScheduler.currentTime }
    )

    private fun TestScope.passSeconds(seconds: Int) {
        advanceTimeBy(seconds * 1_000L)
        runCurrent()
    }

    private suspend fun entries(): List<Attempt> = buildAttempts(dao.observeAllEvents().first(), emptyList())

    @Test
    fun `one slip and then the right PIN is most likely the owner`() = runTest {
        val log = newLog()
        log.onWrongTry()
        assertEquals("Until then it counts", 1, entries().single().phoneLock?.count)
        passSeconds(5)
        log.onUnlocked()
        assertEquals(emptyList<Attempt>(), entries())
        assertTrue(opened.isEmpty())
        assertEquals(0, told)
    }

    @Test
    fun `one wrong try that nobody follows up stays`() = runTest {
        val log = newLog()
        log.onWrongTry()
        assertNull("Nobody knows yet", entries().single().phoneLock?.unlockedAt)
        passSeconds(3_600)
        log.onUnlocked()
        val entry = entries().single()
        assertEquals(PhoneLockTries(1, START, unlockedAt = START + 3_600_000), entry.phoneLock)
        assertEquals(Attempt.Kind.PHONE_LOCK, entry.kind)
        assertTrue(entry.isSuspicious)
        assertNull("There was no reason to take a photo", entry.photoProblem)
        assertEquals(1, dao.countFailedTriesSince(START - 1))
    }

    @Test
    fun `several in a row are one entry, with a photo from the second one`() = runTest {
        val log = newLog()
        log.onWrongTry()
        passSeconds(4)
        log.onWrongTry()
        val id = opened.single()
        assertEquals(PhotoProblem.PENDING, entries().single().photoProblem)
        log.takePhoto(id)
        runCurrent()
        assertEquals(listOf<String?>(id), photosOf)
        assertEquals(PhotoProblem.CAMERA_FAILED, entries().single().photoProblem)
        assertEquals("Told once there is a photo or a reason", 1, told)

        passSeconds(30)
        log.onWrongTry()
        passSeconds(10)
        log.onUnlocked()
        log.onUnlocked()
        assertEquals("One photo is enough", 1, opened.size)
        assertEquals(
            PhoneLockTries(3, START + 34_000, unlockedAt = START + 44_000), entries().single().phoneLock
        )
        assertEquals("The photo's result wasn't lost", PhotoProblem.CAMERA_FAILED, entries().single().photoProblem)
    }

    @Test
    fun `the owner decides after how many a photo is taken`() = runTest {
        photoAfter = 3
        val log = newLog()
        repeat(2) { log.onWrongTry() }
        assertTrue(opened.isEmpty())
        assertNull(entries().single().photoProblem)
        log.onWrongTry()
        assertEquals(1, opened.size)
        log.onWrongTry()
        assertEquals(1, opened.size)
    }

    @Test
    fun `with a photo of each first one, a slip is kept as well`() = runTest {
        photoAfter = 1
        val log = newLog()
        log.onWrongTry()
        assertEquals(1, opened.size)
        passSeconds(3)
        log.onUnlocked()
        assertEquals(PhoneLockTries(1, START, START + 3_000), entries().single().phoneLock)
    }

    @Test
    fun `tries a long time apart are different entries`() = runTest {
        val log = newLog()
        log.onWrongTry()
        passSeconds(11 * 60)
        log.onWrongTry()
        passSeconds(9 * 60)
        log.onWrongTry()
        assertEquals(listOf(2, 1), entries().map { it.phoneLock?.count })
    }

    @Test
    fun `without the camera it says why, and doesn't cover the lock`() = runTest {
        whyNoPhoto = PhotoProblem.SWITCHED_OFF
        val log = newLog()
        repeat(2) { log.onWrongTry() }
        assertTrue(opened.isEmpty())
        assertEquals(PhotoProblem.SWITCHED_OFF, entries().single().photoProblem)
        assertEquals(1, told)
    }

    @Test
    fun `Android not opening the photo screen is said too`() = runTest {
        val log = newLog()
        repeat(2) { log.onWrongTry() }
        passSeconds(9)
        assertEquals(PhotoProblem.NO_SCREEN, entries().single().photoProblem)
        assertEquals(1, told)
    }

    /** A finger isn't reported while WCMP's access is off, so it can't say that the phone stayed locked. */
    @Test
    fun `it doesn't claim to know what it never heard`() = runTest {
        val log = newLog()
        log.onWrongTry()
        passSeconds(3_600)
        log.onWrongTry()
        log.onUnlocked()
        assertEquals(listOf(null), entries().map { it.phoneLock?.unlockedAt })
    }

    /** WCMP can be stopped between two tries. Only the database is still there then. */
    @Test
    fun `a new start of WCMP goes on counting`() = runTest {
        newLog().onWrongTry()
        passSeconds(5)
        newLog().onWrongTry()
        assertEquals(2, entries().single().phoneLock?.count)
    }

    private companion object {
        const val START = 1_700_000_000_000L
    }
}
