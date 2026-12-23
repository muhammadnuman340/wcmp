package com.numan.wcmp.core.health

import android.app.Application
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ServiceInfo
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.numan.wcmp.core.monitoring.WcmpAccessibilityService
import com.numan.wcmp.core.problems.Problems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Each reading follows the phone's own setting. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PhoneReaderTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val resolver = context.contentResolver
    private fun read() = PhoneReader(context).read()

    private fun install(packageName: String, name: String, isBuiltIn: Boolean) =
        shadowOf(context.packageManager).installPackage(
            PackageInfo().apply {
                this.packageName = packageName
                applicationInfo = ApplicationInfo().apply {
                    this.packageName = packageName
                    this.name = name
                    nonLocalizedLabel = name
                    flags = if (isBuiltIn) ApplicationInfo.FLAG_SYSTEM else 0
                }
            }
        )

    @Test
    fun `the screen lock and USB debugging`() {
        assertFalse(read().hasScreenLock)
        assertEquals(false, read().hasUsbDebugging)
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        Settings.Global.putInt(resolver, Settings.Global.ADB_ENABLED, 1)
        assertTrue(read().hasScreenLock)
        assertEquals(true, read().hasUsbDebugging)
    }

    @Test
    fun `whether the page to turn USB debugging off is hidden`() {
        assertFalse(read().showsDeveloperOptions)
        Settings.Global.putInt(resolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 1)
        assertTrue(read().showsDeveloperOptions)
    }

    @Test
    fun `other apps that read the screen are named, WCMP itself is not`() {
        install("com.phone.talkback", "TalkBack", isBuiltIn = true)
        install("com.helper", "Zoom helper", isBuiltIn = false)
        val own = ComponentName(context, WcmpAccessibilityService::class.java).flattenToString()
        Settings.Secure.putString(
            resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "$own:com.phone.talkback/.Service:com.helper/.One:com.helper/.Two:com.hidden/.Service"
        )
        val readings = read()
        assertTrue(readings.isAccessAllowed)
        assertEquals(
            listOf(
                // Android hides this one, so all there is to show is what it is called inside
                SpecialApp("com.hidden", false),
                SpecialApp("Zoom helper", false),
                SpecialApp("TalkBack", true)
            ),
            readings.screenReaders
        )
    }

    @Test
    fun `one refused question does not stop the others`() {
        Settings.Global.putInt(resolver, Settings.Global.ADB_ENABLED, 1)
        val noted = mutableListOf<String>()
        Problems.keepWith { place, _ -> noted += place }
        try {
            val strictPhone = object : ContextWrapper(context) {
                override fun getSystemService(name: String): Any? =
                    if (name == Context.DEVICE_POLICY_SERVICE) throw SecurityException("Not for you")
                    else super.getSystemService(name)
            }
            val readings = PhoneReader(strictPhone).read()
            assertNull(readings.admins)
            assertEquals(true, readings.hasUsbDebugging)
            assertEquals(emptyList<SpecialApp>(), readings.notificationReaders)
            assertEquals(listOf("Reading device admin apps"), noted)
        } finally {
            Problems.keepWith { _, _ -> }
        }
    }

    /** Found on virtual phones: Android's own accessibility menu has no name, but its service does. */
    @Test
    fun `an app without a name is called what its service is called`() {
        val menu = ApplicationInfo().apply {
            packageName = "com.menu"
            flags = ApplicationInfo.FLAG_SYSTEM
        }
        shadowOf(context.packageManager).installPackage(
            PackageInfo().apply {
                packageName = "com.menu"
                applicationInfo = menu
                services = arrayOf(
                    ServiceInfo().apply {
                        packageName = "com.menu"
                        name = "com.menu.Service"
                        nonLocalizedLabel = "Accessibility Menu"
                        applicationInfo = menu
                    }
                )
            }
        )
        Settings.Secure.putString(
            resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "com.menu/.Service:com.menu/.Gone"
        )
        assertEquals(listOf(SpecialApp("Accessibility Menu", true)), read().screenReaders)
    }

    @Test
    fun `apps that read notifications, and device admins`() {
        assertEquals(emptyList<SpecialApp>(), read().notificationReaders)
        assertEquals(emptyList<SpecialApp>(), read().admins)
        install("com.watch", "Watch", isBuiltIn = false)
        Settings.Secure.putString(resolver, "enabled_notification_listeners", "com.watch/.Listener")
        shadowOf(context.getSystemService(DevicePolicyManager::class.java))
            .setActiveAdmin(ComponentName("com.watch", "com.watch.Admin"))
        assertEquals(listOf(SpecialApp("Watch", false)), read().notificationReaders)
        assertEquals(listOf(SpecialApp("Watch", false)), read().admins)
    }
}
