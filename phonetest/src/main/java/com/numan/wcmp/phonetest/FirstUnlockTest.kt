package com.numan.wcmp.phonetest

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import com.numan.wcmp.phonetest.Phone.fact
import com.numan.wcmp.phonetest.Phone.find
import com.numan.wcmp.phonetest.Phone.isPhoneLocked
import com.numan.wcmp.phonetest.Phone.openActivityTab
import com.numan.wcmp.phonetest.Phone.photoScreenComes
import com.numan.wcmp.phonetest.Phone.scrollTo
import com.numan.wcmp.phonetest.Phone.sees
import com.numan.wcmp.phonetest.Phone.setUpWcmp
import com.numan.wcmp.phonetest.Phone.shell
import com.numan.wcmp.phonetest.Phone.tap
import com.numan.wcmp.phonetest.Phone.text
import com.numan.wcmp.phonetest.Phone.tryPinOnThePhone
import com.numan.wcmp.phonetest.Phone.waitUntilPhotoScreenIsGone
import com.numan.wcmp.phonetest.Phone.wakeAndUnlock
import java.util.regex.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Somebody restarts the phone and tries PINs before it was unlocked again. Android keeps WCMP's files locked
 * then. No test can run at that point either, so the script does it between these two.
 */
@RunWith(AndroidJUnit4::class)
class FirstUnlockTest {

    @get:Rule
    val phone = PhoneRule()

    private val entry = text("Failed to unlock your phone")
    private val photo = By.desc("Front camera photo from this try")

    @Test
    fun before() {
        setUpWcmp()
        Phone.allowPhoneLock()
    }

    @Test
    fun after() {
        wakeAndUnlock()
        assertEquals("The PINs were not tried before the first unlock", "yes", shell("getprop debug.wcmp.early"))
        val photoScreens = shell("getprop debug.wcmp.early.screens")

        openActivityTab()
        tap(entry)
        find(text("Wrong PIN, pattern or password"))
        fact("The entry from before the first unlock (the photo screen was seen after try $photoScreens):\n" + Phone.screenText())
        val hasPhoto = sees(photo, 5)
        scrollTo(text("Unlocked after that"))
        find(By.text(Pattern.compile("3(, the last one at .*)?")))
        assertTrue("There is no photo", hasPhoto)
        assertEquals("WCMP didn't say that it took a photo, or not after the second try", "2", photoScreens)
    }

    /** The same again, now that the phone has been unlocked once. */
    @Test
    fun later() {
        wakeAndUnlock()
        Phone.screenOff()
        Phone.device.wakeUp()
        SystemClock.sleep(1000)
        assertTrue("The phone did not lock", isPhoneLocked)
        tryPinOnThePhone("9999")
        assertTrue("No photo of wrong PINs after a restart", photoScreenComes(8) { tryPinOnThePhone("8888") })
        waitUntilPhotoScreenIsGone()
        wakeAndUnlock()

        openActivityTab()
        SystemClock.sleep(1000)
        Phone.device.findObjects(entry).minByOrNull { it.visibleBounds.top }!!.click()
        find(text("Wrong PIN, pattern or password"))
        val hasPhoto = sees(photo, 5)
        // The one from before the first unlock has three, so this is an entry of its own
        scrollTo(text("Unlocked after that"))
        find(By.text(Pattern.compile("2(, the last one at .*)?")))
        assertTrue("There is no photo", hasPhoto)
    }
}
