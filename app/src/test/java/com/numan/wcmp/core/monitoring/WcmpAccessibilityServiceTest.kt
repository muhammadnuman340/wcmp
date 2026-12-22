package com.numan.wcmp.core.monitoring

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.numan.wcmp.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.xmlpull.v1.XmlPullParser

/** What Android is asked to report. Both faults were found on virtual phones. */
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
