package com.numan.wcmp.phonetest

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import com.numan.wcmp.phonetest.Phone.device
import com.numan.wcmp.phonetest.Phone.fact
import com.numan.wcmp.phonetest.Phone.find
import com.numan.wcmp.phonetest.Phone.front
import com.numan.wcmp.phonetest.Phone.isPhoneLocked
import com.numan.wcmp.phonetest.Phone.openTab
import com.numan.wcmp.phonetest.Phone.screenOff
import com.numan.wcmp.phonetest.Phone.scrollTo
import com.numan.wcmp.phonetest.Phone.sees
import com.numan.wcmp.phonetest.Phone.setUpWcmp
import com.numan.wcmp.phonetest.Phone.shell
import com.numan.wcmp.phonetest.Phone.tap
import com.numan.wcmp.phonetest.Phone.text
import com.numan.wcmp.phonetest.Phone.textWith
import com.numan.wcmp.phonetest.Phone.tryPinOnThePhone
import com.numan.wcmp.phonetest.Phone.waitUntil
import com.numan.wcmp.phonetest.Phone.wakeAndUnlock
import java.util.regex.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/** Wrong PINs on the phone's own lock, which Android only tells WCMP about after the owner allowed it. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PhoneLockTest {

    @get:Rule
    val phone = PhoneRule()

    @Before
    fun setUp() = setUpWcmp()

    private val isAllowed: Boolean get() = "PhoneLockReceiver" in shell("dumpsys device_policy")
    private val photoScreen = text("That didn't unlock the phone")
    private val entry = text("Failed to unlock your phone")

    private fun lockPhone() {
        screenOff()
        device.wakeUp()
        SystemClock.sleep(1000)
        assertTrue("The phone did not lock", isPhoneLocked)
    }

    /** Leaves the list of tries open. */
    private fun countEntries(): Int {
        Phone.openActivityTab()
        SystemClock.sleep(1000)
        return device.findObjects(entry).size
    }

    @Test
    fun t1_theOwnerAllowsItOnAndroidsOwnPage() {
        openTab("Settings")
        scrollTo(text("Wrong tries")).click()
        find(text("Wrong tries at your phone's lock"))
        tap(text("Continue"))
        waitUntil("Android's page for device admin apps", 15) { "DeviceAdminAdd" in front() }
        SystemClock.sleep(1000)
        Phone.picture("the-device-admin-page")
        fact("Android's page says:\n" + Phone.screenText())
        assertFalse("It was allowed before anyone agreed", isAllowed)
        scrollTo(By.text(Pattern.compile("Activate this .*"))).click()
        waitUntil("Android making WCMP a device admin app", 15) { isAllowed }
    }

    @Test
    fun t2_aSlipOfTheOwnerIsNotKept() {
        val before = countEntries()
        lockPhone()
        tryPinOnThePhone("9999")
        assertTrue("A wrong PIN opened the phone", isPhoneLocked)
        wakeAndUnlock()
        assertEquals("One wrong PIN and then the right one left an entry", before, countEntries())
    }

    @Test
    fun t3_wrongPinsLeaveOneEntryWithAPhoto() {
        val before = countEntries()
        lockPhone()
        tryPinOnThePhone("9999")
        assertFalse("The first wrong PIN is often the owner's", sees(photoScreen, 1))
        tryPinOnThePhone("8888")
        val saidSo = sees(photoScreen, 8)
        val since = SystemClock.elapsedRealtime()
        if (saidSo) waitUntil("the phone's lock coming back", 12) { !sees(photoScreen) }
        fact(
            "WCMP said on the lock screen that it takes a photo: $saidSo, and gave the lock back after " +
                "${SystemClock.elapsedRealtime() - since} ms"
        )
        assertTrue("The photo screen opened the phone", isPhoneLocked)
        SystemClock.sleep(1000)
        tryPinOnThePhone("7777")
        assertFalse("It takes a photo for each wrong PIN", sees(photoScreen, 3))
        assertTrue("A wrong PIN opened the phone", isPhoneLocked)
        wakeAndUnlock()

        assertEquals("Wrong PINs shortly after each other are one entry", before + 1, countEntries())
        device.findObjects(entry).minByOrNull { it.visibleBounds.top }!!.click()
        find(text("Wrong PIN, pattern or password"))
        fact("The entry says:\n" + Phone.screenText())
        val hasPhoto = sees(By.desc("Front camera photo from this try"), 5)
        scrollTo(text("Unlocked after that"))
        find(By.text(Pattern.compile("3(, the last one at .*)?")))
        assertTrue("There is no photo", hasPhoto)
        assertTrue("WCMP didn't say that it took a photo", saidSo)
    }

    @Test
    fun t3b_theOwnerCanHaveAPhotoOfTheFirstOne() {
        fun choose(tries: String) {
            openTab("Settings")
            scrollTo(text("Take it after")).click()
            find(textWith("The first one is often your own."))
            // Only one of them is on the screen twice: the choice that is already made
            tap(text(tries))
            Phone.home()
        }
        val before = countEntries()
        choose("1 wrong try")
        try {
            lockPhone()
            tryPinOnThePhone("9999")
            assertTrue("No photo of the first wrong PIN", sees(photoScreen, 8))
            waitUntil("the phone's lock coming back", 12) { !sees(photoScreen) }
            assertTrue("The photo screen opened the phone", isPhoneLocked)
            wakeAndUnlock()
            assertEquals("It was not kept", before + 1, countEntries())
        } finally {
            if (isPhoneLocked) wakeAndUnlock()
            choose("2 wrong tries")
        }
    }

    /** The same PIN opens a locked app, and a wrong one there has an entry of its own. */
    @Test
    fun t4_aWrongPinOnALockedAppIsNotCalledThePhonesLock() {
        val before = countEntries()
        repeat(2) {
            Phone.home()
            Phone.openNotes()
            Phone.waitForLock()
            Phone.enterPin("9999")
        }
        assertFalse("It covered the lock of an app", sees(photoScreen, 3))
        Phone.home()
        assertEquals(before, countEntries())
    }

    @Test
    fun t5_itCanBeSwitchedOffInWcmp() {
        openTab("Settings")
        scrollTo(text("Wrong tries")).click()
        waitUntil("WCMP no longer being a device admin app", 10) { !isAllowed }
        lockPhone()
        repeat(2) { tryPinOnThePhone("9999") }
        assertFalse("It still takes photos", sees(photoScreen, 4))
        wakeAndUnlock()
    }
}
