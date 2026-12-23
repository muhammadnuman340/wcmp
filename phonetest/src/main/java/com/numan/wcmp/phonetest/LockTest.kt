package com.numan.wcmp.phonetest

import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import com.numan.wcmp.phonetest.Phone.asksForPin
import com.numan.wcmp.phonetest.Phone.assertCovered
import com.numan.wcmp.phonetest.Phone.back
import com.numan.wcmp.phonetest.Phone.device
import com.numan.wcmp.phonetest.Phone.enterPin
import com.numan.wcmp.phonetest.Phone.fact
import com.numan.wcmp.phonetest.Phone.find
import com.numan.wcmp.phonetest.Phone.front
import com.numan.wcmp.phonetest.Phone.giveUp
import com.numan.wcmp.phonetest.Phone.home
import com.numan.wcmp.phonetest.Phone.openActivityTab
import com.numan.wcmp.phonetest.Phone.openNotes
import com.numan.wcmp.phonetest.Phone.screenOff
import com.numan.wcmp.phonetest.Phone.sees
import com.numan.wcmp.phonetest.Phone.seesSecret
import com.numan.wcmp.phonetest.Phone.setUpWcmp
import com.numan.wcmp.phonetest.Phone.tap
import com.numan.wcmp.phonetest.Phone.text
import com.numan.wcmp.phonetest.Phone.textWith
import com.numan.wcmp.phonetest.Phone.waitForLock
import com.numan.wcmp.phonetest.Phone.waitUntil
import com.numan.wcmp.phonetest.Phone.wakeAndUnlock
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Trying to get past the lock, and what WCMP writes down about it. */
@RunWith(AndroidJUnit4::class)
class LockTest {

    @get:Rule
    val phone = PhoneRule()

    @Before
    fun setUp() = setUpWcmp()

    private fun unlockNotes() {
        openNotes()
        waitForLock()
        enterPin()
        waitUntil("the notes opening after the PIN") { seesSecret }
    }

    @Test
    fun theRightPinOpensTheApp() {
        unlockNotes()
        SystemClock.sleep(2000)
        assertTrue("The app was covered again right after unlocking", seesSecret)
        Phone.picture("the-notes-open")
    }

    @Test
    fun itLocksAgainAfterLeaving() {
        unlockNotes()
        home()
        SystemClock.sleep(500)
        openNotes()
        assertCovered("leaving and coming back")
    }

    @Test
    fun itLocksAgainWhenTheScreenTurnsOff() {
        unlockNotes()
        screenOff()
        wakeAndUnlock()
        assertCovered("the screen was off")
    }

    @Test
    fun aWrongPinDoesNotOpenIt() {
        openNotes()
        waitForLock()
        enterPin("9999")
        SystemClock.sleep(1500)
        assertFalse(seesSecret)
        assertTrue("Neither the PIN nor the lock is there", asksForPin(3) || sees(text("Unlock"), 1))
    }

    @Test
    fun pressingBackNeverShowsTheApp() {
        openNotes()
        waitForLock()
        repeat(4) {
            back()
            assertFalse("The notes can be read after going back", seesSecret)
        }
        waitUntil("the phone's home screen", 10) { "launcher" in front().lowercase() }
    }

    @Test
    fun switchingAppsDoesNotShowIt() {
        openNotes()
        waitForLock()
        home()
        openNotes()
        assertCovered("pressing Home and coming back")
        home()
        device.pressRecentApps()
        SystemClock.sleep(1500)
        fact("The list of recent apps shows a small picture of the locked notes: ${Phone.notesAreInView()}")
        Phone.picture("the-recent-apps")
    }

    /**
     * Found here: for five seconds after Home was pressed, Android 10 doesn't open WCMP's lock screen over an
     * app that comes back through the recent apps. WCMP has to cover it in another way until then.
     */
    @Test
    fun theRecentAppsAreNoWayAroundTheLock() {
        openNotes()
        waitForLock()
        // On a busy phone those five seconds can be over before the notes are back
        var tries = if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.R) 4 else 1
        while (tries > 0) tries = if (comeBackThroughTheRecentApps()) 0 else tries - 1
        assertCovered("coming back through the recent apps")

        enterPin()
        waitUntil("the notes opening after the PIN, with nothing over them") { seesSecret }
    }

    /** @return whether WCMP had to cover the notes itself, because Android held the lock screen back. */
    private fun comeBackThroughTheRecentApps(): Boolean {
        home()
        device.pressHome()
        SystemClock.sleep(500)
        Phone.openNotesFromRecentApps()
        val opened = SystemClock.elapsedRealtime()
        fun passed() = SystemClock.elapsedRealtime() - opened
        var readable = 0L
        var isCovered = false
        var lockCameAfter = 0L
        while (lockCameAfter == 0L && passed() < 10_000) {
            val from = passed()
            val front = front()
            if ("NotesActivity" in front) {
                if (Phone.notesAreInView()) {
                    readable += passed() - from
                } else if (!isCovered && sees(text("Secret notes is locked"))) {
                    isCovered = true
                    Phone.picture("the-notes-covered")
                }
            }
            if ("AppLockActivity" in front || asksForPin()) lockCameAfter = passed()
        }
        fact(
            "Through the recent apps: the notes could be read for $readable ms, WCMP covered them itself: " +
                "$isCovered, the lock came after $lockCameAfter ms"
        )
        if (lockCameAfter == 0L) Phone.fail("The lock did not come")
        assertTrue("The notes could be read for $readable ms", readable < 1_200)
        return isCovered
    }

    /** The heart of WCMP: someone gives up, and there is a photo. */
    @Test
    fun givingUpLeavesAnEntryWithAPhoto() {
        openNotes()
        waitForLock()
        asksForPin(5)
        val end = SystemClock.elapsedRealtime() + 5_000
        var saidSo = false
        var nextBack = 0L
        while (!saidSo && SystemClock.elapsedRealtime() < end) {
            if (SystemClock.elapsedRealtime() > nextBack && asksForPin()) {
                device.pressBack()
                nextBack = SystemClock.elapsedRealtime() + 900
            }
            saidSo = sees(text("Taking a photo"))
        }
        waitUntil("the phone's home screen", 12) { "launcher" in front().lowercase() }
        assertFalse(seesSecret)
        fact("\"Taking a photo\" was on the lock screen: $saidSo")

        val reason = openNewestTry("Left Secret notes without unlocking it")
        assertTrue("There is no photo. WCMP says: $reason", reason == null)
    }

    @Test
    fun pressingHomeStraightAwayStillLeavesAnEntry() {
        openNotes()
        waitForLock()
        giveUp()
        device.pressHome()
        SystemClock.sleep(6000)
        val reason = openNewestTry("Left Secret notes without unlocking it")
        fact("Home pressed during the photo: ${reason ?: "there is a photo"}")
        assertTrue("No photo and no reason", reason != "none given")
        openNotes()
        assertCovered("Home was pressed during the photo")
    }

    /** Found here: the lock went away by itself, because the last visit had not finished. */
    @Test
    fun openingItAgainRightAfterGivingUpAsksAgain() {
        openNotes()
        waitForLock()
        giveUp()
        SystemClock.sleep(600)
        openNotes()
        assertCovered("giving up and opening it again", forSeconds = 7)
        assertTrue("The lock went away by itself. In front: ${front()}", asksForPin(3) || sees(text("Unlock")))
        enterPin()
        waitUntil("the notes or the home screen opening after the PIN") { seesSecret || "auncher" in front() }
        if (seesSecret) return
        // The lock was just on its way to the home screen when the notes were opened again
        fact("Opened again while the lock was leaving, the PIN led to the home screen")
        openNotes()
        assertCovered("a PIN that led to the home screen")
    }

    /** Found here: Android 14 can tell the lock so late about Home that it sent them away again. */
    @Test
    fun openingItAgainRightAfterPressingHomeAsksAgain() {
        listOf(200L, 700L).forEach { wait ->
            openNotes()
            waitForLock()
            asksForPin(5)
            device.pressHome()
            SystemClock.sleep(wait)
            openNotes()
            assertCovered("pressing Home and opening it again after $wait ms", forSeconds = 6)
            assertTrue("The lock went away by itself. In front: ${front()}", asksForPin(3) || sees(text("Unlock")))
            home()
            SystemClock.sleep(3000)
        }
    }

    /** Found here: a PIN that was entered while the lock was hidden opened the app much later. */
    @Test
    fun aPinEnteredEarlierDoesNotOpenItLater() {
        openNotes()
        waitForLock()
        asksForPin(5)
        Phone.shell("am start -W -n ${Phone.WCMP}/.MainActivity")
        SystemClock.sleep(1000)
        if (asksForPin()) enterPin() else fact("Android closed the PIN itself when WCMP came to the front")
        home()
        SystemClock.sleep(3000)
        openNotes()
        assertCovered("entering the PIN earlier, somewhere else", forSeconds = 4)
    }

    /** WCMP suggests locking Settings. On Android 10 that app also shows the PIN screen. */
    @Test
    fun lockingSettingsToo() {
        Phone.lockSettings(true)
        try {
            unlockNotes()
            home()
            Phone.shell("am start -W -a android.settings.SETTINGS")
            waitForLock()
            enterPin()
            waitUntil("Settings opening after the PIN") { "com.android.settings" in front() && !asksForPin() }
        } finally {
            home()
            Phone.lockSettings(false)
        }
    }

    /** @return null when it has a photo, or else what WCMP says about it. */
    private fun openNewestTry(title: String): String? {
        openActivityTab()
        // Newest first
        find(text(title))
        device.findObjects(text(title)).minByOrNull { it.visibleBounds.top }!!.click()
        find(By.desc("Back"))
        if (sees(By.desc("Front camera photo from this try"), 5)) return null
        val said = Phone.screenText().lines().firstOrNull { "photo" in it.lowercase() || "camera" in it.lowercase() }
        return said ?: "none given"
    }

    @Test
    fun wcmpItselfIsLockedAfterAWhile() {
        Phone.openWcmp()
        screenOff()
        wakeAndUnlock()
        Phone.shell("am start -W -n ${Phone.WCMP}/.MainActivity")
        assertTrue("WCMP opened without asking", asksForPin(8) || sees(text("Unlock"), 1))
        assertFalse(sees(text("Tries")))
    }

    @Test
    fun turningTheAccessOffAndOnIsRecorded() {
        Phone.setAccess(false)
        openNotes()
        fact("With the access off the notes open freely: ${sees(text(NotesActivity.SECRET), 5)}")
        home()
        Phone.setAccess(true)
        openNotes()
        assertCovered("the access came back")
        openActivityTab()
        tap(text("Your apps weren't locked"))
        find(textWith("access was turned off in Android settings"))
        assertFalse("The gap did not end", sees(text("Still not locked"), 1))
    }

    @Test
    fun watchMyPhoneReportsWhatWasOpened() {
        Phone.startWatching()
        screenOff()
        // Somebody else. WCMP was left open, so it asks for the PIN, and they leave it
        wakeAndUnlock()
        asksForPin(8)
        home()
        Phone.shell("am start -W -a android.settings.SETTINGS")
        SystemClock.sleep(3000)
        fact("Opened while watching: ${front()}")
        openNotes()
        waitForLock()
        home()
        screenOff()
        // The owner is back. Their own unlock is left out of the report
        wakeAndUnlock()
        val report = Phone.stopWatching()
        fact("Report: " + report.lines().filter { "opened" in it || "locked" in it })
        assertTrue("The unlock is missing\n$report", "Phone unlocked" in report)
        assertFalse("Going home is not opening an app\n$report", "Google opened" in report)
        assertTrue("Settings is missing\n$report", "Settings opened" in report)
        assertTrue("The locked app is missing\n$report", "Secret notes stayed locked" in report)
    }

    @Test
    fun aNotificationTellsAboutATry() {
        Phone.openTab("Settings")
        Phone.scrollTo(text("New tries")).click()
        if (Build.VERSION.SDK_INT >= 33) Phone.allowPermission()
        openNotes()
        waitForLock()
        giveUp()
        waitUntil("the phone's home screen", 12) { "launcher" in front().lowercase() }
        device.openNotification()
        val notification = textWith("to open")
        find(notification)
        tap(notification)
        SystemClock.sleep(1500)
        assertTrue("It opened WCMP without the PIN", asksForPin(8) || sees(text("Unlock")) || sees(text("Tries")))
        openActivityTab()
        Phone.openTab("Settings")
        Phone.scrollTo(text("New tries")).click()
    }
}
