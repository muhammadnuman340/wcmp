package com.numan.wcmp.phonetest

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.numan.wcmp.phonetest.Phone.asksForPin
import com.numan.wcmp.phonetest.Phone.device
import com.numan.wcmp.phonetest.Phone.enterPin
import com.numan.wcmp.phonetest.Phone.find
import com.numan.wcmp.phonetest.Phone.openTab
import com.numan.wcmp.phonetest.Phone.scrollTo
import com.numan.wcmp.phonetest.Phone.sees
import com.numan.wcmp.phonetest.Phone.setAccess
import com.numan.wcmp.phonetest.Phone.shell
import com.numan.wcmp.phonetest.Phone.tap
import com.numan.wcmp.phonetest.Phone.text
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import androidx.test.uiautomator.By
import java.util.regex.Pattern

/** From installing WCMP to the first locked app, through its own screens. Runs once, first. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class FirstUseTest {

    @get:Rule
    val phone = PhoneRule()

    @Test
    fun t1_wcmpAsksForThePinAndThenWelcomes() {
        shell("am start -W -n ${Phone.WCMP}/.MainActivity")
        assertTrue("WCMP did not ask for the PIN", asksForPin(60))
        enterPin()
        find(text("Know who checked your phone"))
        repeat(3) {
            tap(text("Next"))
            device.waitForIdle(1500)
        }
        tap(text("Get started"))
        find(text("Your apps are not locked"))
        find(text("Allow access"))
    }

    @Test
    fun t2_theAccessibilityMessageComesFirst() {
        openTab("Home")
        tap(text("Allow access"))
        // Google Play wants this before Android's own page
        find(text("Allow Accessibility access?"))
        device.pressBack()
        // Going back must not count as an answer
        find(text("Allow Accessibility access?"))
        tap(text("No thanks"))
        find(text("Allow access"))
    }

    @Test
    fun t3_anAppCanBeLocked() {
        setAccess(true)
        openTab("Home")
        find(text("Choose apps"))
        openTab("Apps")
        Phone.lockNotes()
        openTab("Home")
        find(text("Your apps are locked"))
    }

    @Test
    fun t4_theCameraCanBeAllowed() {
        openTab("Home")
        scrollTo(text("Allow the camera")).click()
        val allow = By.res(Pattern.compile(".*:id/permission_allow(_foreground_only)?_button"))
        tap(allow)
        Phone.waitUntil("the camera being allowed") {
            "android.permission.CAMERA: granted=true" in shell("dumpsys package ${Phone.WCMP}")
        }
        Phone.waitUntil("Home no longer asking for the camera") { !sees(text("Allow the camera")) }
    }

    @Test
    fun t5_aTestPhotoWorks() {
        openTab("Settings")
        scrollTo(text("Take a test photo")).click()
        Phone.waitUntil("the test photo", 15) {
            sees(Phone.textWith("Saved. You")) || sees(Phone.textWith("That didn't work"))
        }
        if (sees(Phone.textWith("That didn't work"))) Phone.fail("The test photo did not work")
        openTab("Activity")
        find(text("Test photo"))
    }
}
