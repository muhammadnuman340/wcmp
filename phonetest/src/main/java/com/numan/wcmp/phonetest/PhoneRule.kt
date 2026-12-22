package com.numan.wcmp.phonetest

import android.util.Log
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/** Says in the log what is being tested, and leaves the phone at its home screen. */
class PhoneRule : TestWatcher() {
    override fun starting(description: Description) {
        Log.i("PhoneTest", "START ${description.methodName}")
        Phone.device.wakeUp()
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
