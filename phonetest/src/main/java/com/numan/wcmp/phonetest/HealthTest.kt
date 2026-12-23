package com.numan.wcmp.phonetest

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import com.numan.wcmp.phonetest.Phone.device
import com.numan.wcmp.phonetest.Phone.fact
import com.numan.wcmp.phonetest.Phone.find
import com.numan.wcmp.phonetest.Phone.front
import com.numan.wcmp.phonetest.Phone.home
import com.numan.wcmp.phonetest.Phone.lockSettings
import com.numan.wcmp.phonetest.Phone.openTab
import com.numan.wcmp.phonetest.Phone.scrollTo
import com.numan.wcmp.phonetest.Phone.sees
import com.numan.wcmp.phonetest.Phone.setAccess
import com.numan.wcmp.phonetest.Phone.setUpWcmp
import com.numan.wcmp.phonetest.Phone.shell
import com.numan.wcmp.phonetest.Phone.tap
import com.numan.wcmp.phonetest.Phone.text
import com.numan.wcmp.phonetest.Phone.textWith
import com.numan.wcmp.phonetest.Phone.waitUntil
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.regex.Pattern

/** The health check against what this phone is really set to. Runs after photos were taken. */
@RunWith(AndroidJUnit4::class)
class HealthTest {

    @get:Rule
    val phone = PhoneRule()

    private fun openHealthCheck() {
        openTab("Settings")
        scrollTo(text("Health check")).click()
        find(textWith("This is what Android tells WCMP"))
    }

    /** What WCMP says about something, under its title. */
    private fun textsBelow(title: String): List<String> {
        val height = device.displayHeight
        if (scrollTo(text(title)).visibleBounds.top > height * 55 / 100) {
            device.swipe(device.displayWidth / 2, height * 7 / 10, device.displayWidth / 2, height * 4 / 10, 30)
            device.waitForIdle(1000)
        }
        val lines = Phone.screenText().lines().map { it.substringAfter("] ") }
        return lines.dropWhile { it != title }.drop(1).take(2)
    }

    /** Taps a line that leads to one of Android's own pages, and says which page that is. */
    private fun follow(button: String) {
        scrollTo(text(button)).click()
        waitUntil("$button leaving WCMP", 15) { front().let { it.isNotEmpty() && Phone.WCMP !in it } }
        fact("$button: ${front()}")
        home()
    }

    @Test
    fun theReadingsAreTrue() {
        setUpWcmp()
        openHealthCheck()
        scrollTo(text("This phone has a screen lock"))
        scrollTo(text("WCMP can see which app opens"))
        scrollTo(text("Android lets WCMP run in the background"))
        // These tests reach the phone over it
        scrollTo(text("USB debugging is on"))
        val update = LocalDate.parse(shell("getprop ro.build.version.security_patch"))
        scrollTo(text("Security update: " + update.format(DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US))))
        scrollTo(text("Other apps with special access"))
    }

    @Test
    fun aChangedBatterySettingShows() {
        setUpWcmp()
        shell("cmd appops set ${Phone.WCMP} RUN_ANY_IN_BACKGROUND ignore")
        try {
            openHealthCheck()
            scrollTo(text("Battery use is set to Restricted"))
            follow("Open App info")
        } finally {
            shell("cmd appops set ${Phone.WCMP} RUN_ANY_IN_BACKGROUND allow")
        }
        // The health check is still open. Coming back to it is enough
        Phone.openWcmp()
        scrollTo(text("Android lets WCMP run in the background"))
    }

    @Test
    fun lockingSettingsShows() {
        setUpWcmp()
        openHealthCheck()
        scrollTo(text("The Settings app isn't locked"))
        scrollTo(text("Lock it under Apps")).click()
        find(By.clazz("android.widget.EditText"))
        lockSettings(true)
        try {
            openHealthCheck()
            scrollTo(text("The Settings app is locked"))
        } finally {
            lockSettings(false)
        }
    }

    @Test
    fun switchingPhotosOffShows() {
        setUpWcmp()
        fun tapTheSwitch() {
            openTab("Settings")
            scrollTo(text("Photo after a failed unlock")).click()
        }
        tapTheSwitch()
        try {
            openHealthCheck()
            scrollTo(text("Photos are switched off"))
            scrollTo(text("Change this in Settings")).click()
            waitUntil("Settings opening") { !sees(textWith("This is what Android tells WCMP")) }
            scrollTo(text("Photo after a failed unlock"))
        } finally {
            tapTheSwitch()
        }
        openHealthCheck()
        scrollTo(text("WCMP can take photos"))
    }

    @Test
    fun turningTheAccessOffShows() {
        setUpWcmp()
        setAccess(false)
        try {
            openHealthCheck()
            scrollTo(text("WCMP can't see which app opens"))
            tap(text("Allow access"))
            find(text("Allow Accessibility access?"))
            tap(text("No thanks"))
            home()
        } finally {
            setAccess(true)
        }
        openHealthCheck()
        scrollTo(text("WCMP can see which app opens"))
    }

    /** With apps that came with the phone, because Android hides most of those from other apps. */
    @Test
    fun otherAppsWithAccessAreNamed() {
        fun parts(kind: String, action: String) = shell("cmd package query-$kind --components -a $action")
            .lines().map { it.trim() }.filter { '/' in it && Phone.WCMP !in it }

        // TalkBack would change how this phone is tapped
        val reader = parts("services", "android.accessibilityservice.AccessibilityService")
            .firstOrNull { "accessibilitymenu" in it || "SelectToSpeak" in it }
        val listener = parts("services", "android.service.notification.NotificationListenerService").firstOrNull()
        val admin = parts("receivers", "android.app.action.DEVICE_ADMIN_ENABLED").firstOrNull()
        setUpWcmp()
        if (reader != null) setAccess(true, alsoFor = reader)
        if (listener != null) shell("cmd notification allow_listener $listener")
        if (admin != null) fact("Making $admin a device admin: " + shell("dpm set-active-admin $admin"))
        try {
            openHealthCheck()
            val hidden = listOf(
                Triple(reader, "Can read your screen and tap for you", "Open Accessibility settings"),
                Triple(listener, "Can read your notifications", "Open notification access"),
                Triple(admin, "Device admin apps", "Open Security settings")
            ).filter { (part, title, button) ->
                if (part == null) {
                    fact("$title: this phone has no app for that")
                    return@filter false
                }
                openHealthCheck()
                val names = textsBelow(title)
                fact("$title: $part is shown as $names")
                follow(button)
                names.any { part.substringBefore('/') in it }
            }
            if (hidden.isNotEmpty()) Phone.fail("WCMP can't name ${hidden.map { it.first }}")
        } finally {
            setAccess(true)
        }
    }

    /** Photos have to survive a change of PIN, and the owner has to hear that there is none. */
    @Test
    fun everySavedPhotoOpensAlsoWithoutAPin() {
        setUpWcmp()
        fun check() {
            openHealthCheck()
            scrollTo(By.text(Pattern.compile("Check them now|Check again"))).click()
            SystemClock.sleep(500)
            waitUntil("the photo check ending", 90) { !sees(textWith("Checking ")) }
            val answer = By.text(
                Pattern.compile("All \\d+ saved photos open|Your saved photo opens|\\d+ saved photos? do(es)?n't open")
            )
            val said = scrollTo(answer).text
            fact("The photo check says: $said")
            if ("n't open" in said) Phone.fail("A saved photo does not open")
        }
        check()
        home()
        fact("Taking the PIN away: " + shell("locksettings clear --old ${Phone.PIN}"))
        try {
            openHealthCheck()
            scrollTo(text("This phone has no screen lock"))
            check()
            openHealthCheck()
            follow("Set a screen lock")
        } finally {
            home()
            fact("Setting it again: " + shell("locksettings set-pin ${Phone.PIN}"))
        }
        openHealthCheck()
        scrollTo(text("This phone has a screen lock"))
        check()
    }

    @Test
    fun thePhoneButtonsOpenTheirPages() {
        setUpWcmp()
        openHealthCheck()
        follow("Open Developer options")
        openHealthCheck()
        // Only there when the update is old
        if (runCatching { scrollTo(text("Look for an update")) }.isSuccess) follow("Look for an update")
        else fact("Look for an update: not shown, because the update is new")
    }
}
