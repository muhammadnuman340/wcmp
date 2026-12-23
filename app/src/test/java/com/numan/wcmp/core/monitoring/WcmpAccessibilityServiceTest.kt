package com.numan.wcmp.core.monitoring

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import androidx.test.core.app.ApplicationProvider
import com.numan.wcmp.R
import com.numan.wcmp.domain.watch.PhoneEvent
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.xmlpull.v1.XmlPullParser

/** What Android is asked to report. These faults were found on virtual phones. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WcmpAccessibilityServiceTest {

    private val application: Application = ApplicationProvider.getApplicationContext()

    /** The phone's lock screen is a separate app, so an unexported receiver never hears from it. */
    @Test
    fun `the phone's lock screen can say that the phone was unlocked`() {
        val service = Robolectric.buildService(WcmpAccessibilityService::class.java).create()
        ReflectionHelpers.callInstanceMethod<Unit>(service.get(), "onServiceConnected")
        try {
            val receiver = shadowOf(application).registeredReceivers
                .single { it.intentFilter.hasAction(Intent.ACTION_USER_PRESENT) }
            assertNotEquals(0, receiver.flags and Context.RECEIVER_EXPORTED)
            assertEquals(0, receiver.flags and Context.RECEIVER_NOT_EXPORTED)
        } finally {
            service.destroy()
        }
    }

    @Test
    fun `the charger, the power and new apps are reported`() {
        val told = mutableListOf<PhoneEvent>()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        scope.launch { AccessibilityForegroundMonitor.events.collect { told += it } }
        val service = Robolectric.buildService(WcmpAccessibilityService::class.java).create()
        ReflectionHelpers.callInstanceMethod<Unit>(service.get(), "onServiceConnected")
        fun send(action: String, app: String? = null, isUpdate: Boolean = false) {
            application.sendBroadcast(
                Intent(action, app?.let { Uri.fromParts("package", it, null) }).putExtra(Intent.EXTRA_REPLACING, isUpdate)
            )
            shadowOf(Looper.getMainLooper()).idle()
        }
        try {
            send(Intent.ACTION_POWER_CONNECTED)
            send(Intent.ACTION_POWER_DISCONNECTED)
            send(Intent.ACTION_PACKAGE_REMOVED, "com.updated", isUpdate = true)
            send(Intent.ACTION_PACKAGE_ADDED, "com.updated", isUpdate = true)
            send(Intent.ACTION_PACKAGE_ADDED, "com.new")
            send(Intent.ACTION_PACKAGE_REMOVED, "com.old")
            send(Intent.ACTION_SHUTDOWN)
            assertEquals(
                listOf(
                    PhoneEvent.Charger(true, 0), PhoneEvent.Charger(false, 0), PhoneEvent.AppInstalled("com.new", 0),
                    PhoneEvent.AppRemoved("com.old", 0), PhoneEvent.SwitchedOff(0)
                ),
                told.map {
                    when (it) {
                        is PhoneEvent.Charger -> it.copy(time = 0)
                        is PhoneEvent.AppInstalled -> it.copy(time = 0)
                        is PhoneEvent.AppRemoved -> it.copy(time = 0)
                        is PhoneEvent.SwitchedOff -> it.copy(time = 0)
                        else -> it
                    }
                }
            )
        } finally {
            service.destroy()
            scope.cancel()
        }
    }

    @Test
    fun `the Google page beside the home screen is not the Google app`() {
        val service = Robolectric.buildService(WcmpAccessibilityService::class.java).create().get()
        fun open(packageName: String, className: String) = service.onAccessibilityEvent(
            AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply {
                this.packageName = packageName
                this.className = className
            }
        )
        val google = "com.google.android.googlequicksearchbox"
        AccessibilityForegroundMonitor.start()
        AccessibilityForegroundMonitor.onServiceConnected()
        try {
            open("com.home", "com.home.Main")
            open(application.packageName, LockCover.CLASS_NAME)
            assertEquals("com.home", AccessibilityForegroundMonitor.foregroundApp.value?.packageName)
            open(google, "android.widget.FrameLayout")
            assertEquals("com.home", AccessibilityForegroundMonitor.foregroundApp.value?.packageName)
            open(google, "$google.SearchActivity")
            assertEquals(google, AccessibilityForegroundMonitor.foregroundApp.value?.packageName)
        } finally {
            AccessibilityForegroundMonitor.onServiceDisconnected()
            AccessibilityForegroundMonitor.stop()
        }
    }

    /** Android 11 and later hide every app that the manifest does not ask for. */
    @Test
    fun `the home screen can be told from other apps`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val queries = manifest.substringAfter("<queries>").substringBefore("</queries>")
        assertTrue("android.intent.category.HOME" in queries)
    }

    /** Above 0, Android keeps only the last of the apps that open within that time. */
    @Test
    fun `every app that opens is reported, however quickly the next one follows`() {
        val config = application.resources.getXml(R.xml.accessibility_service_config)
        while (config.eventType != XmlPullParser.START_TAG) config.next()
        val timeout = config.getAttributeIntValue(
            "http://schemas.android.com/apk/res/android", "notificationTimeout", 0
        )
        assertEquals(0, timeout)
    }
}
