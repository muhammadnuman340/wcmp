package com.numan.wcmp.core.access

import android.Manifest
import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ComponentInfo
import android.content.pm.PackageManager
import android.os.Looper
import android.os.Process
import android.os.UserManager
import androidx.test.core.app.ApplicationProvider
import com.numan.wcmp.WcmpApplication
import com.numan.wcmp.core.problems.Problems
import com.numan.wcmp.data.BeforeUnlock
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.data.local.database.WcmpDatabaseProvider
import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.domain.evidence.PhotoProblem
import com.numan.wcmp.domain.protection.PhoneLockLog
import com.numan.wcmp.domain.protection.unlockedAfter
import com.numan.wcmp.feature.phonelock.PhoneLockPhotoActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** After a restart the phone keeps WCMP's files locked until it is unlocked. Wrong PINs can come before that. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = WcmpApplication::class)
class BeforeFirstUnlockTest {

    private val context: WcmpApplication = ApplicationProvider.getApplicationContext()
    private val users = shadowOf(context.getSystemService(UserManager::class.java))
    private val before = BeforeUnlock(context)
    private val early = WcmpDatabaseProvider.getEarlyDatabase(before.storage).securityEventDao()
    private val main = WcmpDatabaseProvider.getDatabase(context).securityEventDao()
    private val receiver = PhoneLockReceiver()

    @Before
    fun startAgain() {
        // A restart ends the process. In a test these would stay from the one before
        ReflectionHelpers.setField(WcmpRepositoryProvider, "earlyPhoneLockLog", null)
        // WCMP itself has only just started. On a slow computer it could still be looking for early tries when the
        // phone is locked again below, and then it would never look for the ones of the test
        runBlocking { WcmpRepositoryProvider.moveEarlyTries(context) }
        shadowOf(context).grantPermissions(Manifest.permission.CAMERA)
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        waitUntil("the settings being noted") { before.photoAfter == 2 && before.takesPhotos }
        users.setUserUnlocked(false)
        ReflectionHelpers.setField(WcmpRepositoryProvider, "mayHaveEarlyTries", true)
    }

    @After
    fun deleteAll() = runBlocking {
        users.setUserUnlocked(true)
        WcmpRepositoryProvider.getSecurityRepository(context).setCameraEvidence(true)
        early.deleteAllEvents()
        main.deleteAllEvents()
        Unit
    }

    private fun waitUntil(what: String, isTrue: suspend () -> Boolean) = runBlocking {
        repeat(300) {
            shadowOf(Looper.getMainLooper()).idle()
            if (isTrue()) return@runBlocking
            Thread.sleep(10)
        }
        fail("Waited in vain for $what")
    }

    private fun wrongPin() = receiver.onPasswordFailed(context, Intent(), Process.myUserHandle())
    private fun rightPin() = receiver.onPasswordSucceeded(context, Intent(), Process.myUserHandle())
    private suspend fun tries(): SecurityEventEntity? =
        main.observeAllEvents().first().singleOrNull { it.type == PhoneLockLog.EVENT_TYPE }

    private fun openedPhotoScreens(): Int = generateSequence { shadowOf(context).nextStartedActivity }
        .count { it.component?.className == PhoneLockPhotoActivity::class.java.name }

    @Test
    fun `wrong PINs are noted, get their photo and come over when the phone is unlocked`() {
        openedPhotoScreens()
        for (tries in 1..3) {
            wrongPin()
            waitUntil("try $tries") { early.openPhoneLockTries()?.metadata == "$tries" }
        }
        assertNull("The real database can't be opened yet", runBlocking { tries() })
        assertEquals("One photo for the whole series", 1, openedPhotoScreens())
        runBlocking { early.setPhotoResult(early.openPhoneLockTries()!!.id, 1, null) }

        users.setUserUnlocked(true)
        rightPin()
        waitUntil("the entry being closed") { tries()?.unlockedAfter != null }
        val entry = runBlocking { tries() }!!
        assertEquals("3", entry.metadata)
        assertEquals(1, entry.evidenceCount)
        assertTrue(runBlocking { early.observeAllEvents().first() }.isEmpty())
    }

    @Test
    fun `one slip of the owner after a restart isn't kept`() {
        wrongPin()
        waitUntil("the try") { early.openPhoneLockTries() != null }
        users.setUserUnlocked(true)
        rightPin()
        waitUntil("it being gone") { early.openPhoneLockTries() == null && tries() == null }
        Thread.sleep(200)
        assertNull(runBlocking { tries() })
    }

    /** Android can say that the PIN was right a moment before it says that the phone is unlocked. */
    @Test
    fun `the right PIN counts even if the files are still locked`() {
        repeat(2) { wrongPin() }
        waitUntil("both tries") { early.openPhoneLockTries()?.metadata == "2" }
        rightPin()
        waitUntil("the entry being closed") { early.openPhoneLockTries() == null }
        users.setUserUnlocked(true)
        runBlocking { WcmpRepositoryProvider.moveEarlyTries(context) }
        assertNotNull(runBlocking { tries() }?.unlockedAfter)
    }

    @Test
    fun `the owner's choice about photos holds before the first unlock too`() {
        users.setUserUnlocked(true)
        runBlocking { WcmpRepositoryProvider.getSecurityRepository(context).setCameraEvidence(false) }
        waitUntil("the choice being noted") { !before.takesPhotos }
        users.setUserUnlocked(false)
        openedPhotoScreens()
        repeat(2) { wrongPin() }
        waitUntil("the reason") { early.openPhoneLockTries()?.photoProblem == PhotoProblem.SWITCHED_OFF.name }
        assertEquals(0, openedPhotoScreens())
    }

    @Test
    fun `nothing noted means no photo`() {
        val nothing = BeforeUnlock(context).apply {
            storage.getSharedPreferences("before_unlock", Context.MODE_PRIVATE).edit().clear().commit()
        }
        assertEquals(Int.MAX_VALUE, nothing.photoAfter)
        assertEquals(false, nothing.takesPhotos)
    }

    @Test
    fun `an error from before the unlock is kept as well`() {
        Problems.note("Taking a photo", "No camera")
        waitUntil("it being noted") { early.newestProblem()?.description == "No camera" }
        users.setUserUnlocked(true)
        wrongPin()
        waitUntil("it coming over") { main.newestProblem()?.description == "No camera" }
    }

    /** Everything else would run into files that are still locked. */
    @Test
    fun `only the two parts for wrong PINs run before the unlock`() {
        val flags = PackageManager.GET_ACTIVITIES or PackageManager.GET_RECEIVERS or PackageManager.GET_SERVICES or
            PackageManager.GET_PROVIDERS
        val info = context.packageManager.getPackageInfo(context.packageName, flags)
        val parts = mutableListOf<ComponentInfo>()
        info.activities?.let { parts += it }
        info.receivers?.let { parts += it }
        info.services?.let { parts += it }
        info.providers?.let { parts += it }
        assertEquals(
            setOf(PhoneLockReceiver::class.java.name, PhoneLockPhotoActivity::class.java.name),
            parts.filter { it.directBootAware && it.name.startsWith("com.numan") }.map { it.name }.toSet()
        )
    }
}

/** WCMP itself, when the first thing that wakes it after a restart is a wrong PIN. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StartBeforeFirstUnlockTest {

    private val phone: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `WCMP waits for the unlock before it really starts`() {
        val users = shadowOf(phone.getSystemService(UserManager::class.java))
        users.setUserUnlocked(false)
        val wcmp = WcmpApplication()
        ReflectionHelpers.callInstanceMethod<Unit>(wcmp, "attach", ClassParameter.from(Context::class.java, phone))
        wcmp.onCreate()
        fun hears(action: String) = shadowOf(phone).registeredReceivers.any { it.intentFilter.hasAction(action) }
        assertTrue(hears(Intent.ACTION_USER_UNLOCKED))
        assertEquals("It started with its files still locked", false, hears(Intent.ACTION_SCREEN_OFF))

        users.setUserUnlocked(true)
        phone.sendBroadcast(Intent(Intent.ACTION_USER_UNLOCKED))
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(hears(Intent.ACTION_SCREEN_OFF))
        val count = shadowOf(phone).registeredReceivers.count { it.intentFilter.hasAction(Intent.ACTION_SCREEN_OFF) }
        wcmp.startIfUnlocked()
        assertEquals(
            "It started twice", count,
            shadowOf(phone).registeredReceivers.count { it.intentFilter.hasAction(Intent.ACTION_SCREEN_OFF) }
        )
    }
}
