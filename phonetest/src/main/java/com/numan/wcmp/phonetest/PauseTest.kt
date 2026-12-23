package com.numan.wcmp.phonetest

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.numan.wcmp.phonetest.Phone.assertCovered
import com.numan.wcmp.phonetest.Phone.find
import com.numan.wcmp.phonetest.Phone.home
import com.numan.wcmp.phonetest.Phone.openNotes
import com.numan.wcmp.phonetest.Phone.openTab
import com.numan.wcmp.phonetest.Phone.screenOff
import com.numan.wcmp.phonetest.Phone.scrollTo
import com.numan.wcmp.phonetest.Phone.sees
import com.numan.wcmp.phonetest.Phone.seesSecret
import com.numan.wcmp.phonetest.Phone.setUpWcmp
import com.numan.wcmp.phonetest.Phone.tap
import com.numan.wcmp.phonetest.Phone.text
import com.numan.wcmp.phonetest.Phone.waitUntil
import com.numan.wcmp.phonetest.Phone.wakeAndUnlock
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A time in which locked apps open without asking. It must do that, and it must end. */
@RunWith(AndroidJUnit4::class)
class PauseTest {

    @get:Rule
    val phone = PhoneRule()

    @Before
    fun setUp() = setUpWcmp()

    /** Whatever happened, the tests after this need the lock. */
    @After
    fun lockAgain() {
        openTab("Home")
        if (sees(text("Lock now"), 2)) tap(text("Lock now"))
        home()
    }

    private fun pause(length: String) {
        openTab("Home")
        scrollTo(text("Pause")).click()
        tap(text(length))
        find(text("Locking is paused"))
        home()
    }

    private fun assertOpensFreely(what: String) {
        openNotes()
        waitUntil("the notes opening without the PIN $what") { seesSecret }
        SystemClock.sleep(1500)
        assertTrue("The notes were covered after all, $what", seesSecret)
        home()
    }

    @Test
    fun aPauseForAWhileGoesOnUntilTheOwnerEndsIt() {
        pause("For 15 minutes")
        assertOpensFreely("during a pause")
        screenOff()
        wakeAndUnlock()
        assertOpensFreely("after the screen was off, because that pause has a time")

        openTab("Home")
        tap(text("Lock now"))
        find(text("Your apps are locked"))
        openNotes()
        assertCovered("the owner ended the pause")

        // It is written down, so nobody can pause it in secret
        Phone.openActivityTab()
        tap(text("Your apps weren't locked"))
        find(text("Locking was paused in WCMP."))
    }

    @Test
    fun aPauseUntilTheScreenTurnsOffEndsThere() {
        pause("Until the screen turns off")
        openNotes()
        waitUntil("the notes opening without the PIN") { seesSecret }
        // With the notes still open
        screenOff()
        wakeAndUnlock()
        assertCovered("the screen turned off, which ends the pause")
        openTab("Home")
        find(text("Your apps are locked"))
    }
}
