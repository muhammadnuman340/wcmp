package com.numan.wcmp.phonetest

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.numan.wcmp.phonetest.Phone.asksForPin
import com.numan.wcmp.phonetest.Phone.enterPin
import com.numan.wcmp.phonetest.Phone.fact
import com.numan.wcmp.phonetest.Phone.fail
import com.numan.wcmp.phonetest.Phone.home
import com.numan.wcmp.phonetest.Phone.openNotes
import com.numan.wcmp.phonetest.Phone.screenOff
import com.numan.wcmp.phonetest.Phone.sees
import com.numan.wcmp.phonetest.Phone.seesSecret
import com.numan.wcmp.phonetest.Phone.setUpWcmp
import com.numan.wcmp.phonetest.Phone.shell
import com.numan.wcmp.phonetest.Phone.tap
import com.numan.wcmp.phonetest.Phone.text
import com.numan.wcmp.phonetest.Phone.waitUntil
import com.numan.wcmp.phonetest.Phone.wakeAndUnlock
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The owner goes away, or the screen turns off, around the moment that the phone asks for the PIN.
 * They must always get another chance to enter it.
 */
@RunWith(AndroidJUnit4::class)
class ComingBackTest {

    @get:Rule
    val phone = PhoneRule()

    @Before
    fun setUp() = setUpWcmp()

    @Test
    fun aLockedAppAsksAgainAfterTheScreenWasOff() = lockedApp("the screen was off", ::screenOffAndOn)

    @Test
    fun aLockedAppAsksAgainAfterGoingHome() = lockedApp("going home") {
        home()
        openNotes()
    }

    @Test
    fun wcmpAsksAgainAfterTheScreenWasOff() = wcmp("the screen was off", ::screenOffAndOn)

    @Test
    fun wcmpAsksAgainAfterGoingHome() = wcmp("going home") {
        home()
        openWcmp()
    }

    private fun lockedApp(what: String, goAwayAndBack: () -> Unit) = moments.forEach { wait ->
        home()
        openNotes()
        SystemClock.sleep(wait)
        goAwayAndBack()
        answer("$what, $wait ms after opening the notes")
        waitUntil("the notes opening after the PIN") { seesSecret }
    }

    private fun wcmp(what: String, goAwayAndBack: () -> Unit) = moments.forEach { wait ->
        home()
        // Locks WCMP at once
        screenOffAndOn()
        openWcmp()
        SystemClock.sleep(wait)
        goAwayAndBack()
        answer("$what, $wait ms after opening WCMP")
        waitUntil("WCMP opening after the PIN") { sees(text("Activity")) }
    }

    /** By itself, or with the button that is there for it. */
    private fun answer(what: String) {
        if (!asksForPin(8)) {
            if (!sees(text("Unlock"))) fail("Neither the PIN nor the lock is there after $what")
            tap(text("Unlock"))
            if (!asksForPin(5)) fail("Locked out after $what")
            fact("Unlock had to be tapped after $what")
        }
        enterPin()
    }

    private fun screenOffAndOn() {
        screenOff()
        wakeAndUnlock()
    }

    private fun openWcmp() {
        shell("am start -n ${Phone.WCMP}/.MainActivity")
    }

    private companion object {
        /** Before the lock is there, while it opens, when it asks, and when the PIN is on the screen. */
        val moments = listOf(100L, 400L, 800L, 1300L, 2000L)
    }
}
