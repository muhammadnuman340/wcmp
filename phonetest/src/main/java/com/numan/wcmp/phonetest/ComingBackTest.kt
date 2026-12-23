package com.numan.wcmp.phonetest

import android.os.Build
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
import com.numan.wcmp.phonetest.Phone.wakeAndUnlock
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The owner goes away, or the screen turns off, around the moment that the phone asks for the PIN.
 * They must always get another chance to enter it, and nothing may open without it.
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

    /** Found here: for half a minute after leaving it, WCMP opened without asking. */
    @Test
    fun turningTheScreenOffLocksWcmpWhereverItIs() {
        Phone.openWcmp()
        home()
        screenOffAndOn()
        openWcmp()
        answer("leaving WCMP and turning the screen off") { sees(text("Activity")) }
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
        answer("$what, $wait ms after opening the notes") { seesSecret }
    }

    private fun wcmp(what: String, goAwayAndBack: () -> Unit) = moments.forEach { wait ->
        home()
        // Locks WCMP at once
        screenOffAndOn()
        openWcmp()
        SystemClock.sleep(wait)
        goAwayAndBack()
        answer("$what, $wait ms after opening WCMP") { sees(text("Activity")) }
    }

    /** Enters the PIN, which is asked by itself or after tapping the button that is there for it. */
    private fun answer(what: String, isOpen: () -> Boolean) {
        if (!asksForPin(8)) {
            if (isOpen()) fail("It opened without asking after $what")
            if (!sees(text("Unlock"))) fail("Neither the PIN nor the lock is there after $what")
            tap(text("Unlock"))
            if (!asksForPin(5)) fail("Locked out after $what")
            fact("Unlock had to be tapped after $what")
        }
        enterPin()
        var pins = 1
        while (!opens(isOpen)) {
            // Android can leave a question on the screen that no longer listens. WCMP can't close that one, and
            // has to ask again. Android 10 does so after its PIN screen was out of sight, and Android 14 when
            // Home is pressed in the instant that the question opens
            if (pins == MOST_PINS || !asksForPin(8)) fail("Locked out after $pins right PINs: $what")
            pins++
            enterPin()
        }
        if (pins > 1) fact("It took $pins PINs after $what")
    }

    private fun opens(isOpen: () -> Boolean): Boolean {
        repeat(15) {
            if (isOpen()) return true
            SystemClock.sleep(150)
        }
        return false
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

        /** Android 10 loses one, and on a phone as slow as this one sometimes the next as well. */
        val MOST_PINS = if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) 3 else 2
    }
}
