package com.numan.wcmp.phonetest

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import com.numan.wcmp.phonetest.Phone.device
import com.numan.wcmp.phonetest.Phone.fact
import com.numan.wcmp.phonetest.Phone.find
import com.numan.wcmp.phonetest.Phone.isPhoneLockAllowed
import com.numan.wcmp.phonetest.Phone.isPhoneLocked
import com.numan.wcmp.phonetest.Phone.openTab
import com.numan.wcmp.phonetest.Phone.photoScreenComes
import com.numan.wcmp.phonetest.Phone.screenOff
import com.numan.wcmp.phonetest.Phone.scrollTo
import com.numan.wcmp.phonetest.Phone.sees
import com.numan.wcmp.phonetest.Phone.setUpWcmp
import com.numan.wcmp.phonetest.Phone.tap
import com.numan.wcmp.phonetest.Phone.text
import com.numan.wcmp.phonetest.Phone.textWith
import com.numan.wcmp.phonetest.Phone.tryPinOnThePhone
import com.numan.wcmp.phonetest.Phone.waitUntil
import com.numan.wcmp.phonetest.Phone.waitUntilPhotoScreenIsGone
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
        Phone.allowPhoneLock {
            Phone.picture("the-device-admin-page")
            fact("Android's page says:\n" + Phone.screenText())
            assertFalse("It was allowed before anyone agreed", isPhoneLockAllowed)
        }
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
        assertFalse("The first wrong PIN is often the owner's", photoScreenComes(1) { tryPinOnThePhone("9999") })
        val came = photoScreenComes(8) { tryPinOnThePhone("8888") }
        val since = SystemClock.elapsedRealtime()
        val saidSo = came && sees(text("That didn't unlock the phone"), 2)
        waitUntilPhotoScreenIsGone()
        fact(
            "WCMP covered the lock for the photo: $came, the test could read why: $saidSo, and the lock was back " +
                "after ${SystemClock.elapsedRealtime() - since} ms"
        )
        assertTrue("The photo screen opened the phone", isPhoneLocked)
        SystemClock.sleep(1000)
        assertFalse("It takes a photo for each wrong PIN", photoScreenComes(3) { tryPinOnThePhone("7777") })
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
        assertTrue("WCMP didn't say that it took a photo", came)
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
            assertTrue("No photo of the first wrong PIN", photoScreenComes(8) { tryPinOnThePhone("9999") })
            waitUntilPhotoScreenIsGone()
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
        val came = photoScreenComes(3) {
            repeat(2) {
                Phone.home()
                Phone.openNotes()
                Phone.waitForLock()
                Phone.enterPin("9999")
            }
        }
        assertFalse("It covered the lock of an app", came)
        Phone.home()
        assertEquals(before, countEntries())
    }

    @Test
    fun t5_itCanBeSwitchedOffInWcmp() {
        openTab("Settings")
        scrollTo(text("Wrong tries")).click()
        waitUntil("WCMP no longer being a device admin app", 10) { !isPhoneLockAllowed }
        lockPhone()
        assertFalse("It still takes photos", photoScreenComes(4) { repeat(2) { tryPinOnThePhone("9999") } })
        wakeAndUnlock()
    }
}
