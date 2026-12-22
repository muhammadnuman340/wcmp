package com.numan.wcmp.phonetest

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
        device.waitForIdle(2000)
        // Android opens the app before last when the button is pressed again
        device.pressRecentApps()
        SystemClock.sleep(2500)
        assertFalse("The notes can be read from the list of recent apps", seesSecret && "NotesActivity" in front())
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
        waitUntil("the notes opening after the PIN") { seesSecret }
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
        lockSettings(true)
        try {
            unlockNotes()
            home()
            Phone.shell("am start -W -a android.settings.SETTINGS")
            waitForLock()
            enterPin()
            waitUntil("Settings opening after the PIN") { "com.android.settings" in front() && !asksForPin() }
        } finally {
            home()
            lockSettings(false)
        }
    }

    private fun lockSettings(on: Boolean) {
        Phone.openTab("Apps")
        Phone.searchApps("Settings")
        // The row, not the search field above it or the tab below it
        fun row() = device.findObjects(text("Settings"))
            .filter { it.className != "android.widget.EditText" && it.visibleBounds.top < device.displayHeight * 7 / 10 }
            .minByOrNull { it.visibleBounds.top }
        waitUntil("Settings in the list") { row() != null }
        row()!!.click()
        find(text(if (on) "Locked (2)" else "Locked (1)"))
        back()
        home()
        Phone.shell("am force-stop com.android.settings")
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
        Phone.openTab("Home")
        Phone.scrollTo(text("Watch my phone")).click()
        find(textWith("Watching since"))
        screenOff()
        // Somebody else
        wakeAndUnlock()
        Phone.shell("am start -W -a android.settings.SETTINGS")
        SystemClock.sleep(3000)
        fact("Opened while watching: ${front()}")
        openNotes()
        waitForLock()
        home()
        screenOff()
        // The owner is back. Their own unlock is left out of the report
        wakeAndUnlock()
        Phone.openTab("Home")
        Phone.scrollTo(text("Stop")).click()
        find(text("While you were away"))
        var report = Phone.screenText()
        repeat(3) {
            device.swipe(device.displayWidth / 2, device.displayHeight * 7 / 10, device.displayWidth / 2, device.displayHeight * 4 / 10, 20)
            SystemClock.sleep(500)
            report += "\n" + Phone.screenText()
        }
        report = report.lines().distinct().joinToString("\n")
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
        val allow = By.res(java.util.regex.Pattern.compile(".*:id/permission_allow_button"))
        if (android.os.Build.VERSION.SDK_INT >= 33) tap(allow, 15)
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
