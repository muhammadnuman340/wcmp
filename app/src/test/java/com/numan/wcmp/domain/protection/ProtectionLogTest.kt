package com.numan.wcmp.domain.protection

import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.data.repository.SecurityRepository
import com.numan.wcmp.domain.protection.GapCause.ACCESS_OFF
import com.numan.wcmp.domain.protection.GapCause.FOUND_OFF
import com.numan.wcmp.domain.protection.GapCause.LOCK_OFF
import com.numan.wcmp.domain.protection.GapCause.NOT_RUNNING
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.mock

@OptIn(ExperimentalCoroutinesApi::class)
class ProtectionLogTest {

    /** What survives WCMP being stopped. */
    private class Saved : SecurityRepository by mock() {
        override val autoProtectionEnabled = MutableStateFlow(true)
        override val protectedAt = MutableStateFlow(0L)
        val gaps = mutableListOf<SecurityEventEntity>()

        override suspend fun setProtectedAt(time: Long) { protectedAt.value = time }
        override suspend fun insertSecurityEvent(event: SecurityEventEntity) { gaps += event }
        override suspend fun openProtectionGap() = gaps.lastOrNull { it.status == ProtectionLog.STATUS_OPEN }
        override suspend fun endProtectionGap(id: String, duration: Long) {
            gaps.replaceAll { if (it.id == id) it.copy(status = ProtectionLog.STATUS_ENDED, duration = duration) else it }
        }
    }

    private val saved = Saved()
    private val told = mutableListOf<String>()

    /** The phone. */
    private var isAllowed = false
    private lateinit var isConnected: MutableStateFlow<Boolean>
    private val hasApps = MutableStateFlow(true)
    private val isPaused = MutableStateFlow(false)
    private lateinit var screenOff: MutableSharedFlow<Unit>

    private fun TestScope.startWcmp(): Job {
        isConnected = MutableStateFlow(false)
        screenOff = MutableSharedFlow()
        val log = ProtectionLog(
            saved, isConnected, hasApps, screenOff, { isAllowed }, isPaused,
            onStopped = { told += it.name }, onBack = { told += "BACK" },
            now = { START + testScheduler.currentTime }
        )
        return backgroundScope.launch { log.run() }.also { runCurrent() }
    }

    private fun TestScope.setAccess(on: Boolean) {
        isAllowed = on
        isConnected.value = on
        runCurrent()
    }

    private fun TestScope.passMinutes(minutes: Int) {
        advanceTimeBy(minutes * MINUTE)
        runCurrent()
    }

    /** Cause, start and end of every gap, in minutes since the test began. */
    private fun gaps() = saved.gaps.map { gap ->
        val start = (gap.timestamp - START) / MINUTE
        val end = if (gap.status == ProtectionLog.STATUS_OPEN) null else start + gap.duration / MINUTE
        Triple(GapCause.valueOf(gap.trigger), start, end)
    }

    @Test
    fun `turning the access off and on again leaves a record`() = runTest {
        startWcmp()
        setAccess(true)
        passMinutes(10)
        setAccess(false)
        assertEquals(listOf(Triple(ACCESS_OFF, 10L, null)), gaps())
        passMinutes(5)
        setAccess(true)
        assertEquals(listOf(Triple(ACCESS_OFF, 10L, 15L)), gaps())
        assertEquals(listOf("ACCESS_OFF", "BACK"), told)
    }

    @Test
    fun `the access stopping just before its setting changes is the same thing`() = runTest {
        startWcmp()
        setAccess(true)
        passMinutes(10)
        isConnected.value = false
        runCurrent()
        assertEquals(emptyList<Any>(), gaps())
        isAllowed = false
        advanceTimeBy(3_000)
        runCurrent()
        assertEquals(listOf(Triple(ACCESS_OFF, 10L, null)), gaps())
    }

    @Test
    fun `turning App Lock off in WCMP is recorded too`() = runTest {
        startWcmp()
        setAccess(true)
        passMinutes(1)
        saved.autoProtectionEnabled.value = false
        passMinutes(3)
        saved.autoProtectionEnabled.value = true
        runCurrent()
        assertEquals(listOf(Triple(LOCK_OFF, 1L, 4L)), gaps())
    }

    @Test
    fun `a pause is recorded from when until when`() = runTest {
        startWcmp()
        setAccess(true)
        passMinutes(2)
        isPaused.value = true
        passMinutes(15)
        isPaused.value = false
        runCurrent()
        assertEquals(listOf(Triple(GapCause.PAUSED, 2L, 17L)), gaps())
    }

    @Test
    fun `after a force stop the gap starts when apps were last known to be locked`() = runTest {
        val process = startWcmp()
        setAccess(true)
        passMinutes(20)
        screenOff.emit(Unit)
        runCurrent()
        passMinutes(7)
        // Android stops WCMP and takes its access away. Nothing of WCMP runs until someone opens it
        process.cancel()
        isAllowed = false
        passMinutes(30)

        startWcmp()
        assertEquals(listOf(Triple(FOUND_OFF, 20L, null)), gaps())
        passMinutes(1)
        setAccess(true)
        assertEquals(listOf(Triple(FOUND_OFF, 20L, 58L)), gaps())
    }

    @Test
    fun `the phone being off for a night is not a gap`() = runTest {
        val process = startWcmp()
        setAccess(true)
        passMinutes(10)
        process.cancel()
        passMinutes(8 * 60)

        startWcmp()
        advanceTimeBy(20_000)
        isConnected.value = true
        runCurrent()
        passMinutes(10)
        assertEquals(emptyList<Any>(), gaps())
        assertEquals(emptyList<String>(), told)
    }

    @Test
    fun `Android starting the access again after an update is not a gap`() = runTest {
        startWcmp()
        setAccess(true)
        passMinutes(10)
        isConnected.value = false
        advanceTimeBy(20_000)
        isConnected.value = true
        runCurrent()
        passMinutes(10)
        assertEquals(emptyList<Any>(), gaps())
    }

    @Test
    fun `an access that is on but never runs again is a gap from when it stopped`() = runTest {
        startWcmp()
        setAccess(true)
        passMinutes(10)
        isConnected.value = false
        passMinutes(5)
        assertEquals(listOf(Triple(NOT_RUNNING, 10L, null)), gaps())
        isConnected.value = true
        runCurrent()
        assertEquals(listOf(Triple(NOT_RUNNING, 10L, 15L)), gaps())
    }

    @Test
    fun `a gap that was open when WCMP was stopped goes on, and is only one`() = runTest {
        val process = startWcmp()
        setAccess(true)
        passMinutes(10)
        setAccess(false)
        process.cancel()
        passMinutes(10)
        startWcmp()
        passMinutes(10)
        assertEquals(listOf(Triple(ACCESS_OFF, 10L, null)), gaps())
        setAccess(true)
        assertEquals(listOf(Triple(ACCESS_OFF, 10L, 30L)), gaps())
    }

    @Test
    fun `nothing is recorded before apps have ever been locked`() = runTest {
        startWcmp()
        passMinutes(60)
        saved.autoProtectionEnabled.value = false
        passMinutes(1)
        assertEquals(emptyList<Any>(), gaps())
    }

    @Test
    fun `with no locked apps there is nothing to miss`() = runTest {
        startWcmp()
        setAccess(true)
        passMinutes(1)
        hasApps.value = false
        runCurrent()
        setAccess(false)
        passMinutes(10)
        assertEquals(emptyList<Any>(), gaps())
    }

    private companion object {
        const val MINUTE = 60_000L
        const val START = 1_800_000_000_000L
    }
}
