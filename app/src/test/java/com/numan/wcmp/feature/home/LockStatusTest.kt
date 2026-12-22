package com.numan.wcmp.feature.home

import com.numan.wcmp.domain.security.SecurityEngineState
import org.junit.Assert.assertEquals
import org.junit.Test

class LockStatusTest {

    private fun status(
        on: Boolean = true,
        engine: SecurityEngineState = SecurityEngineState.RUNNING,
        locked: Int = 1,
        screenLock: Boolean = true
    ) = lockStatus(on, engine, locked, screenLock)

    @Test
    fun `says on only when apps are really being locked`() {
        assertEquals(LockStatus.ON, status())
        assertEquals(LockStatus.NO_APPS, status(locked = 0))
        assertEquals(LockStatus.NEEDS_ACCESS, status(engine = SecurityEngineState.WAITING_FOR_ACCESS))
        assertEquals(LockStatus.NEEDS_ACCESS, status(engine = SecurityEngineState.ERROR))
        assertEquals(LockStatus.TURNED_OFF, status(on = false, engine = SecurityEngineState.DISABLED))
        assertEquals(LockStatus.NO_SCREEN_LOCK, status(screenLock = false))
    }
}
