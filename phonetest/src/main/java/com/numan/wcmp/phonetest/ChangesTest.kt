package com.numan.wcmp.phonetest

import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import com.numan.wcmp.phonetest.Phone.asksForPin
import com.numan.wcmp.phonetest.Phone.device
import com.numan.wcmp.phonetest.Phone.fact
import com.numan.wcmp.phonetest.Phone.find
import com.numan.wcmp.phonetest.Phone.front
import com.numan.wcmp.phonetest.Phone.home
import com.numan.wcmp.phonetest.Phone.openTab
import com.numan.wcmp.phonetest.Phone.otherApp
import com.numan.wcmp.phonetest.Phone.screenOff
import com.numan.wcmp.phonetest.Phone.scrollTo
import com.numan.wcmp.phonetest.Phone.sees
import com.numan.wcmp.phonetest.Phone.setUpWcmp
import com.numan.wcmp.phonetest.Phone.shell
import com.numan.wcmp.phonetest.Phone.tap
import com.numan.wcmp.phonetest.Phone.text
import com.numan.wcmp.phonetest.Phone.waitUntil
import com.numan.wcmp.phonetest.Phone.wakeAndUnlock
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The charger, and apps that come and go. A virtual phone has no SIM card to take out. */
@RunWith(AndroidJUnit4::class)
class ChangesTest {

    @get:Rule
    val phone = PhoneRule()

    @Before
    fun setUp() = setUpWcmp()

    @After
    fun putEverythingBack() {
        shell("dumpsys battery reset")
        if (otherApp.id !in shell("pm list packages --user 0 ${otherApp.id}")) Phone.putBack(otherApp)
    }

    @Test
    fun theReportNamesThem() {
        shell("dumpsys battery set ac 1")
        Phone.startWatching()
        screenOff()
        wakeAndUnlock()
        asksForPin(8)
        home()
        shell("dumpsys battery unplug")
        SystemClock.sleep(2500)
        shell("dumpsys battery set ac 1")
        SystemClock.sleep(2500)
        Phone.takeAwayAndPutBack(otherApp)
        screenOff()
        wakeAndUnlock()

        val report = Phone.stopWatching()
        fact("The report:\n$report")
        val missing = listOf(
            "Charger disconnected", "Charger connected", "${otherApp.name} removed", "${otherApp.name} installed",
            "Phone unlocked"
        ).filter { it !in report }
        assertTrue("Missing: $missing\n$report", missing.isEmpty())
    }

    @Test
    fun aNewAppCanBeLockedFromItsNotification() {
        if (Build.VERSION.SDK_INT >= 33) shell("pm grant ${Phone.WCMP} android.permission.POST_NOTIFICATIONS")
        fun tapTheSwitch() {
            openTab("Settings")
            scrollTo(text("New apps")).click()
            home()
        }
        tapTheSwitch()
        var isLocked = false
        try {
            Phone.takeAwayAndPutBack(otherApp)
            device.openNotification()
            find(text("${otherApp.name} was installed"), 15)
            // Quiet notifications start out closed
            if (!sees(text("Lock it"), 2)) {
                fact("The notification had to be opened to see its button")
                val title = find(text("${otherApp.name} was installed")).visibleBounds
                device.findObjects(By.res("android:id/expand_button"))
                    .minByOrNull { kotlin.math.abs(it.visibleBounds.centerY() - title.centerY()) }?.click()
            }
            Phone.picture("a-new-app")
            tap(text("Lock it"))
            find(text("${otherApp.name} is locked now"))
            isLocked = true
            home()
            shell("monkey -p ${otherApp.id} -c android.intent.category.LAUNCHER 1")
            waitUntil("the lock covering ${otherApp.name}") { "AppLockActivity" in front() || asksForPin() }
        } finally {
            home()
            if (isLocked) Phone.setLocked(otherApp.name, false)
            tapTheSwitch()
        }
    }
}
