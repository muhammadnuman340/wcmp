package com.numan.wcmp.phonetest

import android.os.Build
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
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.regex.Pattern
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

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

    /** Taps a line that leads to one of Android's own pages, and checks that it is the right one. */
    private fun follow(button: String, page: String) {
        scrollTo(text(button)).click()
        waitUntil("$button opening $page", 15) { Regex(page) in front() }
        // Android 14 opens some pages in steps, and the last step would come back over what is next
        SystemClock.sleep(2500)
        fact("$button: ${front()}")
        if (Regex(page) !in front()) Phone.fail("$button opened $page, but it did not stay")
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
            follow("Open App info", "InstalledAppDetails|AppInfo|Spa")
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

    /** A line of the health check about [part] of another app, and the page its button opens. */
    private class Line(val part: String?, val title: String, val button: String, val page: String)

    /** With apps that came with the phone, because Android hides most of those from other apps. */
    @Test
    fun otherAppsWithAccessAreNamed() {
        fun parts(kind: String, action: String) = shell("cmd package query-$kind --components -a $action")
            .lines().map { it.trim() }.filter { '/' in it && Phone.WCMP !in it }

        // TalkBack would change how this phone is tapped
        val reader = parts("services", "android.accessibilityservice.AccessibilityService")
            .firstOrNull { "accessibilitymenu" in it || "SelectToSpeak" in it }
        val listener = parts("services", "android.service.notification.NotificationListenerService").firstOrNull()
        val admin = parts("receivers", "android.app.action.DEVICE_ADMIN_ENABLED")
            // Others give it up again when they have no use for it
            .let { all -> all.firstOrNull { "com.google.android.gms" in it } ?: all.firstOrNull() }
        setUpWcmp()
        if (reader != null) setAccess(true, alsoFor = reader)
        if (listener != null) shell("cmd notification allow_listener $listener")
        if (admin != null) fact("Making $admin a device admin: " + shell("dpm set-active-admin $admin"))
        // What Android itself says, since that is what WCMP has to agree with
        val dump = shell("dumpsys device_policy").substringAfter("Enabled Device Admins", "nothing found").lines().take(40)
        val admins = dump.mapNotNull { Regex("""^\s+(\S+/\S+):$""").find(it)?.groupValues?.get(1) }
        fact("Device admins according to Android: " + admins.ifEmpty { dump.take(4) })
        val hasAdmin = admins.isNotEmpty()
        try {
            val hidden = listOf(
                Line(reader, "Can read your screen and tap for you", "Open Accessibility settings", "AccessibilitySettings"),
                Line(listener, "Can read your notifications", "Open notification access", "NotificationAccessSettings"),
                Line(
                    admin.takeIf { hasAdmin }, "Device admin apps", "Open Security settings", "Security|SafetyCenter"
                )
            ).filter { line ->
                if (line.part == null) {
                    fact("${line.title}: this phone has no app for that")
                    return@filter false
                }
                openHealthCheck()
                val names = textsBelow(line.title)
                fact("${line.title}: ${line.part} is shown as $names")
                follow(line.button, line.page)
                names.any { line.part.substringBefore('/') in it }
            }
            if (!hasAdmin) {
                openHealthCheck()
                scrollTo(text("No device admin apps"))
            }
            if (hidden.isNotEmpty()) Phone.fail("WCMP can't name ${hidden.map { it.part }}")
        } finally {
            setAccess(true)
        }
    }

    /** Android 17 takes WCMP's access away with it, so the owner has to hear about it. */
    @Test
    fun advancedProtectionShows() {
        if (Build.VERSION.SDK_INT < 36) return
        setUpWcmp()
        fact("Turning Advanced Protection on: " + shell("cmd advanced_protection set-protection-enabled true"))
        try {
            val answer = shell("cmd advanced_protection is-protection-enabled")
            fact("Android says that Advanced Protection is on: $answer")
            openHealthCheck()
            if ("true" in answer.lowercase()) scrollTo(text("Android's Advanced Protection is on"))
        } finally {
            shell("cmd advanced_protection set-protection-enabled false")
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
            follow("Set a screen lock", "Security|SafetyCenter")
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
        fact("Developer options are shown: " + shell("settings get global development_settings_enabled"))
        shell("settings put global development_settings_enabled 0")
        openHealthCheck()
        if (textsBelow("USB debugging is on").none { "is hidden" in it }) Phone.fail("It does not say what is hidden")
        follow("Open About phone", "DeviceInfo")
        shell("settings put global development_settings_enabled 1")
        // Tapping Build number in About phone also makes Settings bring the page back. That has to run for it
        shell("am start -W -a android.settings.DEVICE_INFO_SETTINGS")
        SystemClock.sleep(3000)
        home()
        openHealthCheck()
        follow("Open Developer options", "Development")
        openHealthCheck()
        // Only there when the update is old
        if (runCatching { scrollTo(text("Open About phone")) }.isSuccess) follow("Open About phone", "DeviceInfo")
        else fact("Open About phone: not shown, because the update is new")
    }
}
