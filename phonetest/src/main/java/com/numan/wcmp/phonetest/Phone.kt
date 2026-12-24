package com.numan.wcmp.phonetest

import android.app.KeyguardManager
import android.app.UiAutomation
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.regex.Pattern

/** The virtual phone, and what a person can do with it. */
object Phone {
    const val PIN = "1234"
    const val WCMP = "com.numan.wcmp"
    const val NOTES = "com.numan.wcmp.phonetest"
    const val SETTINGS = "com.android.settings"
    private const val PICTURES = "/data/local/tmp/pictures"
    private const val ACCESS = "$WCMP/$WCMP.core.monitoring.WcmpAccessibilityService"
    private const val PHOTO_SCREEN = "PhoneLockPhotoActivity"

    val device: UiDevice by lazy {
        // Without this, reading the screen switches every accessibility service off, WCMP's included
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        // Asking what is on the screen should not wait for it to be quiet, or short moments are missed
        Configurator.getInstance().waitForIdleTimeout = 300
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    }

    fun shell(command: String): String = device.executeShellCommand(command).trim()

    /** Something worth knowing, whether or not a test fails. Ends up in the report. */
    fun fact(text: String) {
        Log.i("PhoneTest", "FACT Android ${Build.VERSION.RELEASE}: $text")
    }

    /** Class names of the windows that came to the front, as Android announced them. */
    val windows: MutableList<String> = CopyOnWriteArrayList()

    // What is on the screen

    fun text(text: String): BySelector = By.text(text)
    fun textWith(part: String): BySelector = By.text(Pattern.compile(".*" + Pattern.quote(part) + ".*", Pattern.DOTALL))

    fun sees(selector: BySelector, seconds: Int = 0): Boolean =
        device.wait(Until.hasObject(selector), seconds * 1000L) ?: false

    fun find(selector: BySelector, seconds: Int = 10): UiObject2 =
        device.wait(Until.findObject(selector), seconds * 1000L) ?: fail("Not on the screen: $selector")

    fun tap(selector: BySelector, seconds: Int = 10) {
        // The screen can change between finding something and tapping it
        repeat(3) {
            try {
                find(selector, seconds).click()
                return
            } catch (_: StaleObjectException) {
                SystemClock.sleep(200)
            }
        }
        fail("Kept moving: $selector")
    }

    /** Android ignores taps on a permission question that has only just appeared. */
    fun allowPermission() {
        val allow = By.res(Pattern.compile(".*:id/permission_allow(_foreground_only)?_button"))
        find(allow, 15)
        waitUntil("the permission question closing", 15) {
            SystemClock.sleep(700)
            if (sees(allow)) runCatching { find(allow, 1).click() }
            !sees(allow)
        }
    }

    /** Scrolls until it is there: up first, because WCMP remembers where someone was, then down. */
    fun scrollTo(selector: BySelector): UiObject2 {
        val x = device.displayWidth / 2
        val high = device.displayHeight * 4 / 10
        val low = device.displayHeight * 7 / 10
        if (sees(selector, 1)) return atRest(selector)
        repeat(6) {
            device.swipe(x, high, x, low, 10)
            device.waitForIdle(1000)
        }
        repeat(14) {
            if (sees(selector, 1)) return atRest(selector)
            device.swipe(x, low, x, high, 30)
            device.waitForIdle(1000)
        }
        fail("Not found by scrolling: $selector")
    }

    /** While a list still glides, a tap only stops it. */
    private fun atRest(selector: BySelector): UiObject2 {
        var before = find(selector).visibleBounds
        repeat(20) {
            SystemClock.sleep(150)
            val now = runCatching { find(selector, 1).visibleBounds }.getOrNull()
            if (now == before) return find(selector)
            if (now != null) before = now
        }
        return find(selector)
    }

    fun fail(message: String): Nothing =
        throw AssertionError("$message\nIn front: ${front()}\nOn the screen:\n${screenText()}")

    /** Every text on the screen, with the app it belongs to. */
    fun screenText(): String {
        val out = ByteArrayOutputStream()
        runCatching { device.dumpWindowHierarchy(out) }
        val node = Regex("""<node [^>]*>""")
        fun attribute(tag: String, name: String) = Regex(""" $name="([^"]*)"""").find(tag)?.groupValues?.get(1).orEmpty()
        return node.findAll(out.toString()).mapNotNull {
            val words = attribute(it.value, "text").ifEmpty { attribute(it.value, "content-desc") }
            val id = attribute(it.value, "resource-id").substringAfterLast('/')
            // The status and navigation bars are always there
            val isBar = words.isEmpty() || Regex("status_bar|clock|wifi|mobile|battery|notification|back|recent_apps|home").containsMatchIn(id)
            if ("inputmethod" in it.value) return@mapNotNull null
            if ("systemui" in it.value && isBar || words.isEmpty() && id.isEmpty()) null
            else "${attribute(it.value, "package").substringAfterLast('.')} [$id] ${words.take(700)}"
        }.distinct().take(60).joinToString("\n")
    }

    /** The app and screen in front, as Android itself says. */
    fun front(): String = shell("dumpsys activity activities").lineSequence()
        .firstOrNull { "ResumedActivity" in it && "u0" in it }
        ?.substringAfter("u0 ")?.substringBefore(' ')?.substringBefore('}').orEmpty()

    fun waitUntil(what: String, seconds: Int = 10, isTrue: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + seconds * 1000L
        while (SystemClock.elapsedRealtime() < end) {
            if (isTrue()) return
            SystemClock.sleep(150)
        }
        fail("Did not happen: $what")
    }

    // Buttons and the PIN

    fun home() {
        device.pressHome()
        device.waitForIdle(1500)
    }

    fun back() {
        device.pressBack()
        device.waitForIdle(1000)
    }

    /** Where Android asks for the PIN: its own window, or on Android 10 a screen of Settings. */
    private val pinField: BySelector =
        By.res(Pattern.compile(".*:id/(lockPassword|password_entry|pinEntry|passwordEntry)"))

    fun asksForPin(seconds: Int = 0) = sees(pinField, seconds)

    fun enterPin(pin: String = PIN) {
        find(pinField)
        SystemClock.sleep(500)
        shell("input text $pin")
        shell("input keyevent ${KeyEvent.KEYCODE_ENTER}")
        SystemClock.sleep(700)
    }

    fun screenOff() {
        device.sleep()
        waitUntil("the screen turning off") { !device.isScreenOn }
        SystemClock.sleep(1000)
    }

    /** Wakes the phone and gets past its own lock screen. */
    fun wakeAndUnlock() {
        device.wakeUp()
        SystemClock.sleep(1000)
        repeat(3) {
            if (!isPhoneLocked) return
            tryPinOnThePhone(PIN)
            SystemClock.sleep(1700)
        }
        if (isPhoneLocked) fail("The phone did not unlock")
    }

    val isPhoneLocked: Boolean
        get() = InstrumentationRegistry.getInstrumentation().context
            .getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun phoneKey(name: Any): BySelector = By.res("com.android.systemui:id/key$name")

    /** Enters it on the phone's own lock screen, right or wrong. */
    fun tryPinOnThePhone(pin: String) {
        shell("wm dismiss-keyguard")
        SystemClock.sleep(1000)
        if (sees(phoneKey(pin.first()), 3)) {
            // Android 14 doesn't hear a keyboard any more after a wrong PIN, only its own keys
            pin.forEach { tap(phoneKey(it), 3) }
            tap(phoneKey("_enter"), 3)
        } else {
            shell("input text $pin")
            shell("input keyevent ${KeyEvent.KEYCODE_ENTER}")
        }
        SystemClock.sleep(300)
    }

    /**
     * Whether WCMP's screen that takes the photo came up. It is only there for about a second, which a look at
     * the screen can miss.
     */
    fun photoScreenComes(seconds: Int, after: () -> Unit): Boolean {
        windows.clear()
        after()
        val end = SystemClock.elapsedRealtime() + seconds * 1000L
        while (SystemClock.elapsedRealtime() < end) {
            if (windows.any { it.endsWith(PHOTO_SCREEN) }) return true
            SystemClock.sleep(50)
        }
        return false
    }

    fun waitUntilPhotoScreenIsGone() =
        waitUntil("the phone's lock coming back", 12) { PHOTO_SCREEN !in shell("dumpsys activity activities") }

    // WCMP

    val isAccessOn: Boolean get() = ACCESS in shell("settings get secure enabled_accessibility_services")

    /** @param alsoFor another app's accessibility service. */
    fun setAccess(on: Boolean, alsoFor: String? = null) {
        if (on) {
            shell("settings put secure enabled_accessibility_services " + listOfNotNull(ACCESS, alsoFor).joinToString(":"))
            shell("settings put secure accessibility_enabled 1")
            waitUntil("Android running WCMP's access", 20) { isAccessRunning }
        } else {
            shell("settings put secure enabled_accessibility_services null")
            shell("settings put secure accessibility_enabled 0")
            waitUntil("Android stopping WCMP's access", 20) { !isAccessRunning }
        }
        SystemClock.sleep(1000)
    }

    val isAccessRunning: Boolean
        get() = shell("dumpsys accessibility").substringAfter("Bound services", "").substringBefore("Enabled services")
            .let { WCMP in it || "WCMP" in it }

    /** Opens WCMP and gets as far as its tabs, doing whatever is asked on the way. */
    fun openWcmp() {
        shell("am start -W -n $WCMP/.MainActivity")
        val end = SystemClock.elapsedRealtime() + 40_000
        while (SystemClock.elapsedRealtime() < end) {
            when {
                asksForPin() -> enterPin()
                // It covers the tabs
                isKeyboardOpen -> back()
                sees(text("Skip")) -> tap(text("Skip"))
                // Left open by a test that failed
                "permissioncontroller" in front() -> back()
                sees(text("No thanks")) -> tap(text("No thanks"))
                sees(text("Close")) -> tap(text("Close"))
                sees(text("Settings")) && sees(text("Activity")) && sees(text("Home")) -> return
                sees(text("Unlock")) -> tap(text("Unlock"))
                // A locked app that was still opening came in between, and led here
                "auncher" in front() -> shell("am start -W -n $WCMP/.MainActivity")
            }
            SystemClock.sleep(300)
        }
        fail("WCMP did not open")
    }

    private val isKeyboardOpen: Boolean get() = "mInputShown=true" in shell("dumpsys input_method")

    fun openTab(name: String) {
        openWcmp()
        // The tabs are at the bottom. "Settings" is also a title, and an app in the list of apps
        device.findObjects(text(name)).maxByOrNull { it.visibleBounds.top }?.click() ?: fail("No tab $name")
        device.waitForIdle(1500)
        SystemClock.sleep(500)
    }

    /** Locks the notes app and allows the camera, if that has not been done yet. */
    fun setUpWcmp() {
        if (!isAccessRunning) setAccess(true)
        shell("pm grant $WCMP android.permission.CAMERA")
        openTab("Apps")
        when {
            sees(text("Locked (1)"), 3) -> Unit
            sees(text("Locked (0)")) -> lockNotes()
            // A test that failed left another app locked. Tapping the notes would now take their lock away
            else -> fact("Not only the notes are locked")
        }
        home()
    }

    val isPhoneLockAllowed: Boolean get() = "PhoneLockReceiver" in shell("dumpsys device_policy")

    /** Lets WCMP hear about wrong PINs on the phone's own lock. @param look at Android's page, before agreeing. */
    fun allowPhoneLock(look: () -> Unit = {}) {
        openTab("Settings")
        scrollTo(text("Wrong tries")).click()
        find(text("Wrong tries at your phone's lock"))
        tap(text("Continue"))
        waitUntil("Android's page for device admin apps", 15) { "DeviceAdminAdd" in front() }
        SystemClock.sleep(1000)
        look()
        scrollTo(By.text(Pattern.compile("Activate this .*"))).click()
        waitUntil("Android making WCMP a device admin app", 15) { isPhoneLockAllowed }
    }

    fun lockNotes() {
        searchApps("Secret")
        tap(text("Secret notes"))
        find(text("Locked (1)"))
    }

    /** Locks Android's own Settings app next to the notes, or no longer. */
    fun lockSettings(on: Boolean) {
        setLocked("Settings", on)
        shell("am force-stop $SETTINGS")
    }

    /** Locks an app next to the notes, or no longer. */
    fun setLocked(app: String, on: Boolean) {
        openTab("Apps")
        searchApps(app)
        // The row, not the search field above it or the tab below it
        fun row() = device.findObjects(text(app))
            .filter { it.className != "android.widget.EditText" && it.visibleBounds.top < device.displayHeight * 7 / 10 }
            .minByOrNull { it.visibleBounds.top }
        waitUntil("$app in the list") { row() != null }
        row()!!.click()
        find(text(if (on) "Locked (2)" else "Locked (1)"))
        back()
        home()
    }

    /** Fills it in as a whole. Keys typed while the keyboard is still opening can get lost. */
    fun searchApps(name: String) {
        find(By.clazz("android.widget.EditText")).text = name
        SystemClock.sleep(800)
    }

    // The locked app

    fun openNotes() {
        shell("am start -n $NOTES/.NotesActivity")
    }

    /** Whether a person could read the notes. Android also lists what is under WCMP's cover. */
    val seesSecret: Boolean get() = sees(text(NotesActivity.SECRET)) && notesAreInView()

    /** Goes back to the notes the way a person does: by tapping their card in the list of recent apps. */
    fun openNotesFromRecentApps() {
        device.pressRecentApps()
        val end = SystemClock.elapsedRealtime() + 3_000
        while (SystemClock.elapsedRealtime() < end) {
            val card = runCatching {
                // The home screen can also have a small icon with this name
                device.findObjects(By.descContains("Secret notes"))
                    .firstOrNull { it.visibleBounds.height() > device.displayHeight / 4 }
            }.getOrNull()
            if (card != null && runCatching { card.click() }.isSuccess) return
            SystemClock.sleep(100)
        }
        fact("The list of recent apps doesn't name the notes: ${screenText().lines().joinToString(" / ").take(300)}")
        // The app that was used last is in the middle
        device.click(device.displayWidth / 2, device.displayHeight / 2)
    }

    /** Keeps a picture of the screen with the results. WCMP's own screens come out black. */
    fun picture(name: String) {
        shell("mkdir -p $PICTURES")
        shell("screencap -p $PICTURES/$name.png")
    }

    /** Looks for their colour, also when it is dimmed, in a picture of the screen. */
    fun notesAreInView(): Boolean {
        val picture = InstrumentationRegistry.getInstrumentation()
            .getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).takeScreenshot()
        if (picture == null) {
            fact("Android gave no picture of the screen")
            return true
        }
        val pixels = if (picture.config == Bitmap.Config.HARDWARE) picture.copy(Bitmap.Config.ARGB_8888, false) else picture
        val points = (1..9).flatMap { x -> (1..9).map { y -> pixels.getPixel(pixels.width * x / 10, pixels.height * y / 10) } }
        return points.count { Color.red(it) > 30 && Color.blue(it) > 30 && Color.green(it) * 3 < Color.red(it) } > points.size / 10
    }

    /** The lock is up: WCMP's screen, with or without the PIN over it. */
    fun waitForLock() {
        waitUntil("the lock covering the notes", 8) { "AppLockActivity" in front() || asksForPin() }
        waitUntil("the notes being hidden", 3) { !seesSecret }
    }

    /** Gives up: closes the PIN, which also leaves the lock screen. */
    fun giveUp() {
        asksForPin(5)
        // The first time may only close the keyboard
        repeat(3) {
            if (!asksForPin()) return
            device.pressBack()
            SystemClock.sleep(400)
        }
    }

    /** Whether someone could be reading the notes. */
    fun assertCovered(what: String, forSeconds: Int = 2) {
        waitForLock()
        val end = SystemClock.elapsedRealtime() + forSeconds * 1000L
        while (SystemClock.elapsedRealtime() < end) {
            if (seesSecret) fail("The notes can be read after $what")
            SystemClock.sleep(200)
        }
    }

    // Watch my phone

    fun startWatching() {
        openTab("Home")
        scrollTo(text("Watch my phone")).click()
        find(textWith("Watching since"))
    }

    /** @return every text in the report. */
    fun stopWatching(): String {
        openTab("Home")
        scrollTo(text("Stop")).click()
        find(text("While you were away"))
        var report = screenText()
        repeat(4) {
            device.swipe(device.displayWidth / 2, device.displayHeight * 7 / 10, device.displayWidth / 2, device.displayHeight * 4 / 10, 20)
            SystemClock.sleep(500)
            report += "\n" + screenText()
        }
        return report.lines().distinct().joinToString("\n")
    }

    // Another app, to take away and put back

    class OtherApp(val id: String, val name: String)

    /** One that came with the phone, so that it can be put back without a file. */
    val otherApp: OtherApp by lazy {
        val packages = InstrumentationRegistry.getInstrumentation().context.packageManager
        val apps = packages.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.applicationInfo }
            .filter { it.flags and ApplicationInfo.FLAG_SYSTEM != 0 && it.packageName !in setOf(SETTINGS, WCMP, NOTES) }
        val small = listOf("calculator", "deskclock", "calendar", "contacts", "camera", "maps", "youtube", "chrome")
        val app = small.firstNotNullOfOrNull { word -> apps.find { word in it.packageName.lowercase() } }
            ?: fail("No app to take away among ${apps.map { it.packageName }}")
        OtherApp(app.packageName, packages.getApplicationLabel(app).toString())
    }

    fun takeAwayAndPutBack(app: OtherApp) {
        fact("Taking away ${app.name} (${app.id}): " + shell("pm uninstall --user 0 ${app.id}"))
        SystemClock.sleep(3000)
        putBack(app)
        SystemClock.sleep(2000)
    }

    fun putBack(app: OtherApp) {
        fact("Putting back ${app.name}: " + shell("cmd package install-existing --user 0 ${app.id}"))
    }

    fun openActivityTab() {
        openTab("Activity")
        if (sees(text("Tries"), 5)) tap(text("Tries"))
    }
}
