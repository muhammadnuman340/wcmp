package com.numan.wcmp.phonetest

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.numan.wcmp.phonetest.Phone.fact
import com.numan.wcmp.phonetest.Phone.home
import com.numan.wcmp.phonetest.Phone.setUpWcmp
import com.numan.wcmp.phonetest.Phone.shell
import com.numan.wcmp.phonetest.Phone.wakeAndUnlock
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Somebody restarts the phone while it is being watched. The script does that between these two. */
@RunWith(AndroidJUnit4::class)
class RestartTest {

    @get:Rule
    val phone = PhoneRule()

    @Test
    fun before() {
        setUpWcmp()
        Phone.startWatching()
        home()
    }

    @Test
    fun after() {
        wakeAndUnlock()
        val report = Phone.stopWatching()
        fact("The report after a restart:\n$report")
        assertTrue("The restart is missing\n$report", "Phone switched on" in report)
        // The script had to pull the plug. Then no app hears of it
        if ("adb" in shell("getprop sys.boot.reason")) fact("This phone did not switch itself off")
        else assertTrue("Switching off is missing\n$report", "Phone switched off" in report)
    }
}
