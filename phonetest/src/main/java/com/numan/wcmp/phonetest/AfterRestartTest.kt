package com.numan.wcmp.phonetest

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.numan.wcmp.phonetest.Phone.device
import com.numan.wcmp.phonetest.Phone.fact
import com.numan.wcmp.phonetest.Phone.find
import com.numan.wcmp.phonetest.Phone.openActivityTab
import com.numan.wcmp.phonetest.Phone.openNotes
import com.numan.wcmp.phonetest.Phone.openTab
import com.numan.wcmp.phonetest.Phone.sees
import com.numan.wcmp.phonetest.Phone.seesSecret
import com.numan.wcmp.phonetest.Phone.tap
import com.numan.wcmp.phonetest.Phone.text
import com.numan.wcmp.phonetest.Phone.waitForLock
import com.numan.wcmp.phonetest.Phone.wakeAndUnlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** Runs after the phone was restarted, and again after WCMP was updated. Nothing is set up here. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class AfterRestartTest {

    @get:Rule
    val phone = PhoneRule()

    @Before
    fun unlockPhone() = wakeAndUnlock()

    @Test
    fun t1_appsAreLockedWithoutOpeningWcmpFirst() {
        openNotes()
        waitForLock()
        SystemClock.sleep(1500)
        assertFalse(seesSecret)
    }

    @Test
    fun t2_thePauseIsNotCalledAGap() {
        // Longer than WCMP waits before it says that Android isn't running it
        SystemClock.sleep(100_000)
        openActivityTab()
        val open = sees(Phone.textWith("Since "), 1)
        fact("Entries after a restart or update:\n" + Phone.screenText())
        assertFalse("WCMP says that apps are not locked now", open)
        assertFalse("WCMP says that Android wasn't running it", device.hasObject(Phone.textWith("wasn't running it")))
    }

    @Test
    fun t3_olderPhotosStillOpen() {
        openTab("Activity")
        tap(text("Photos"))
        val photo = androidx.test.uiautomator.By.clickable(true).desc(java.util.regex.Pattern.compile(".*(Secret notes|Test photo).*"))
        assertTrue("There are no photos to open", sees(photo, 5))
        tap(photo)
        find(text("Encrypted on this phone"))
        assertTrue("The photo did not open", sees(androidx.test.uiautomator.By.desc("Front camera photo from this try"), 5))
        assertEquals(false, sees(Phone.textWith("isn't giving WCMP the key"), 1))
    }

    @Test
    fun t4_errorsThatWcmpNoted() {
        openTab("Settings")
        repeat(8) { device.swipe(device.displayWidth / 2, device.displayHeight * 7 / 10, device.displayWidth / 2, device.displayHeight * 3 / 10, 20) }
        device.waitForIdle(1000)
        if (sees(text("Problems"), 2)) {
            tap(text("Problems"))
            fact("WCMP noted errors:\n" + Phone.screenText())
        } else {
            fact("WCMP noted no errors")
        }
    }
}
