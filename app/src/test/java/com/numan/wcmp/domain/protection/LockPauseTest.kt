package com.numan.wcmp.domain.protection

import com.numan.wcmp.domain.protection.LockPause.Length
import com.numan.wcmp.domain.protection.LockPause.Pause
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LockPauseTest {

    /** How long the phone slept. Waiting stands still in that time, and the clock doesn't. */
    private var slept = 0L
    private var timesOver = 0

    private fun TestScope.newPause() = LockPause(
        backgroundScope, elapsed = { testScheduler.currentTime + slept },
        now = { START + testScheduler.currentTime + slept }, onOver = { timesOver++ }
    )

    private fun TestScope.passMinutes(minutes: Int) {
        advanceTimeBy(minutes * 60_000L)
        runCurrent()
    }

    @Test
    fun `a pause ends by itself, and what is open is checked then`() = runTest {
        val pause = newPause()
        assertFalse(pause.isOn())
        pause.start(Length.QUARTER_HOUR)
        assertEquals(Pause(START + 15 * 60_000L), pause.current.value)
        passMinutes(14)
        pause.onScreenOff()
        assertTrue("The screen turning off doesn't end this one", pause.isOn())
        assertEquals(0, timesOver)
        passMinutes(1)
        assertFalse(pause.isOn())
        assertNull(pause.current.value)
        assertEquals(1, timesOver)
        passMinutes(60)
        assertEquals("Only once", 1, timesOver)
    }

    @Test
    fun `it doesn't get longer because the phone sleeps`() = runTest {
        val pause = newPause()
        pause.start(Length.HOUR)
        passMinutes(5)
        slept = 55 * 60_000L
        assertFalse("Right away, before the timer has noticed", pause.isOn())
        passMinutes(1)
        assertEquals("And the timer notices soon after", 1, timesOver)
    }

    @Test
    fun `until the screen turns off means exactly that`() = runTest {
        val pause = newPause()
        pause.start(Length.UNTIL_SCREEN_OFF)
        assertEquals(Pause(null), pause.current.value)
        passMinutes(300)
        assertTrue(pause.isOn())
        pause.onScreenOff()
        assertFalse(pause.isOn())
        assertEquals("Nobody is looking at the phone", 0, timesOver)
    }

    @Test
    fun `the owner can end it early, or start another one`() = runTest {
        val pause = newPause()
        pause.start(Length.QUARTER_HOUR)
        passMinutes(10)
        pause.start(Length.QUARTER_HOUR)
        passMinutes(10)
        assertTrue("The second one counts from its own start", pause.isOn())
        pause.end()
        assertFalse(pause.isOn())
        assertEquals(1, timesOver)
        pause.end()
        passMinutes(30)
        assertEquals("There was nothing left to end", 1, timesOver)
    }

    private companion object {
        const val START = 1_700_000_000_000L
    }
}
