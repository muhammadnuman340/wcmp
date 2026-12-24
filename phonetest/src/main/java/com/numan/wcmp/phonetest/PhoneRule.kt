package com.numan.wcmp.phonetest

import android.app.UiAutomation
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/** Says in the log what is being tested, and leaves the phone at its home screen. */
class PhoneRule : TestWatcher() {
    override fun starting(description: Description) {
        Log.i("PhoneTest", "START ${description.methodName}")
        Phone.device.wakeUp()
        // What Android tells accessibility services, to compare with what WCMP made of it
        InstrumentationRegistry.getInstrumentation()
            .getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
            .setOnAccessibilityEventListener {
                if (it.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                    Log.i("PhoneTest", "EVENT ${it.eventTime} ${it.packageName} ${it.className}")
                    Phone.windows += it.className?.toString().orEmpty()
                }
            }
        Phone.home()
    }

    override fun succeeded(description: Description) {
        Log.i("PhoneTest", "PASS ${description.methodName}")
    }

    override fun failed(e: Throwable, description: Description) {
        Log.i("PhoneTest", "FAIL ${description.methodName}")
        e.message.orEmpty().lines().take(70).forEach { Log.i("PhoneTest", "  | $it") }
    }
}
