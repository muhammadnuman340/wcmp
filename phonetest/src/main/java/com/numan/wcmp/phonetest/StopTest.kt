package com.numan.wcmp.phonetest

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.numan.wcmp.phonetest.Phone.fact
import com.numan.wcmp.phonetest.Phone.find
import com.numan.wcmp.phonetest.Phone.openActivityTab
import com.numan.wcmp.phonetest.Phone.sees
import com.numan.wcmp.phonetest.Phone.setUpWcmp
import com.numan.wcmp.phonetest.Phone.shell
import com.numan.wcmp.phonetest.Phone.tap
import com.numan.wcmp.phonetest.Phone.text
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Someone uses Force stop in Android settings. */
@RunWith(AndroidJUnit4::class)
class StopTest {

    @get:Rule
    val phone = PhoneRule()

    @Test
    fun aForceStopIsFoundOut() {
        setUpWcmp()
        SystemClock.sleep(2000)
        shell("am force-stop ${Phone.WCMP}")
        SystemClock.sleep(3000)
        fact("After a force stop the access is still switched on: ${Phone.isAccessOn}, and running: ${Phone.isAccessRunning}")
        val wasTakenAway = !Phone.isAccessOn
        openActivityTab()
        if (wasTakenAway) {
            tap(text("Your apps weren't locked"))
            find(text("Last seen working"))
            Phone.setAccess(true)
            Phone.waitUntil("the gap ending") { !sees(text("Still not locked")) }
        } else {
            fact("Android left the access on, so there is no gap to find")
            if (!Phone.isAccessRunning) Phone.setAccess(true)
        }
    }
}
