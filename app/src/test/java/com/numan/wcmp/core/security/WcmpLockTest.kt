package com.numan.wcmp.core.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WcmpLockTest {

    private var clock = 0L
    private val lock = WcmpLock(graceMillis = 30_000, now = { clock })

    @Test
    fun `starts locked`() = assertFalse(lock.isUnlocked.value)

    @Test
    fun `stays unlocked after a short trip away`() {
        lock.unlock()
        lock.onLeave()
        clock = 30_000
        lock.onReturn()
        assertTrue(lock.isUnlocked.value)
    }

    @Test
    fun `locks after a longer time away`() {
        lock.unlock()
        lock.onLeave()
        clock = 30_001
        lock.onReturn()
        assertFalse(lock.isUnlocked.value)
    }

    @Test
    fun `leaving while locked does not unlock on return`() {
        lock.onLeave()
        lock.onReturn()
        assertFalse(lock.isUnlocked.value)
    }

    @Test
    fun `locks at once when told to`() {
        lock.unlock()
        lock.lock()
        assertFalse(lock.isUnlocked.value)
    }
}
