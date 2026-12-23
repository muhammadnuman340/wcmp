package com.numan.wcmp.domain.watch

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.numan.wcmp.data.local.database.WcmpDatabase
import com.numan.wcmp.data.local.database.entity.WatchMomentEntity
import com.numan.wcmp.domain.watch.WatchMoment.Kind
import com.numan.wcmp.domain.watch.WatchMoment.Kind.APP
import com.numan.wcmp.domain.watch.WatchMoment.Kind.STAYED_LOCKED
import com.numan.wcmp.domain.watch.WatchMoment.Kind.UNLOCK
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PhoneWatcherTest {

    private lateinit var database: WcmpDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var events: MutableSharedFlow<PhoneEvent>
    private lateinit var watcher: PhoneWatcher
    private val covered = mutableSetOf<String>()
    private val written = Channel<Unit>(Channel.UNLIMITED)
    private var clock = START

    @Before
    fun open() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Application>(), WcmpDatabase::class.java
        ).allowMainThreadQueries().setQueryExecutor(Runnable::run).setTransactionExecutor(Runnable::run).build()
        startProcess()
    }

    /** Everything WCMP holds in memory is new. Only the database is still there. */
    private fun startProcess() {
        scope = CoroutineScope(Dispatchers.Unconfined)
        events = MutableSharedFlow()
        watcher = PhoneWatcher(
            // Passing an event on only returns once the watcher is done with it
            events = flow { events.collect { emit(it); written.send(Unit) } },
            dao = database.watchDao(),
            scope = scope,
            appName = { mapOf("chat" to "Messages", "photos" to "Gallery")[it] },
            isCovered = { it in covered },
            anyName = { mapOf("spy" to "Tracker")[it] },
            now = { clock }
        )
    }

    @After
    fun close() {
        scope.cancel()
        database.close()
    }

    /** Reports something [minute] minutes in, and waits until it has been written down. */
    private suspend fun at(minute: Int, event: (time: Long) -> PhoneEvent) {
        clock = START + minute * 60_000L
        events.emit(event(clock))
        written.receive()
    }

    private fun shown(packageName: String) = { time: Long -> PhoneEvent.AppShown(packageName, time) }
    private val unlocked = { time: Long -> PhoneEvent.PhoneUnlocked(time) }
    private val screenOff = { time: Long -> PhoneEvent.ScreenOff(time) }

    private suspend fun report() = watcher.reports.first().first()
    private fun WatchReport.told() = moments.map { it.kind to it.appName }

    @Test
    fun `nothing is noted while it is off`() = runBlocking {
        at(1, unlocked)
        at(2, shown("chat"))
        assertTrue(watcher.reports.first().isEmpty())

        watcher.start()
        watcher.stop()
        at(3, shown("chat"))
        assertTrue(report().moments.isEmpty())
    }

    @Test
    fun `notes unlocks, opened apps and how long they were open`() = runBlocking {
        watcher.start()
        at(1, unlocked)
        at(2, shown("chat"))
        at(4, shown("chat"))
        at(5, shown("photos"))
        at(9, screenOff)

        val report = report()
        assertEquals(listOf(UNLOCK to null, APP to "Messages", APP to "Gallery"), report.told())
        assertEquals(listOf(null, 180_000L, 240_000L), report.moments.map { it.lasted })
        assertEquals(1, report.unlocks)
        assertEquals(2, report.appsOpened)
    }

    @Test
    fun `the home screen ends a visit but is not noted itself`() = runBlocking {
        watcher.start()
        at(1, shown("chat"))
        at(3, shown("launcher"))
        at(8, shown("chat"))
        at(9, screenOff)

        assertEquals(listOf(APP to "Messages", APP to "Messages"), report().told())
        assertEquals(120_000L, report().moments.first().lasted)
        assertEquals("One app, opened twice", 1, report().appsOpened)
    }

    @Test
    fun `a locked app that was never unlocked does not count as opened`() = runBlocking {
        covered += "chat"
        watcher.start()
        at(1, shown("chat"))
        at(2, shown("launcher"))

        assertEquals(listOf(STAYED_LOCKED to "Messages"), report().told())
        assertEquals(0, report().appsOpened)
        assertEquals(1, report().stayedLocked)
    }

    @Test
    fun `a locked app that was unlocked counts once, as opened`() = runBlocking {
        covered += "chat"
        watcher.start()
        at(1, shown("chat"))
        covered -= "chat"
        at(2, shown("chat"))
        at(3, screenOff)

        assertEquals(listOf(APP to "Messages"), report().told())
        assertEquals(0, report().stayedLocked)
    }

    @Test
    fun `the owner's own last unlock is left out`() = runBlocking {
        watcher.start()
        at(1, unlocked)
        at(2, shown("chat"))
        at(3, screenOff)
        at(9, unlocked)
        at(9, shown("com.numan.wcmp"))
        watcher.stop()

        assertEquals(listOf(UNLOCK to null, APP to "Messages"), report().told())
    }

    @Test
    fun `it carries on after the phone restarts`() = runBlocking {
        watcher.start()
        at(1, shown("chat"))
        scope.cancel()

        startProcess()
        at(60, unlocked)
        at(61, shown("photos"))
        at(62, screenOff)

        val report = report()
        assertTrue(report.isRunning)
        assertEquals(listOf(APP to "Messages", UNLOCK to null, APP to "Gallery"), report.told())
        assertNull("Nobody knows how long this one was open", report.moments.first().lasted)
    }

    @Test
    fun `starting twice keeps one watch, and stopping gives its report`() = runBlocking {
        watcher.start()
        watcher.start()
        val stopped = watcher.stop()
        assertEquals(listOf(stopped), watcher.reports.first().map { it.id })
        assertNull(watcher.running.first())
        assertNull(watcher.stop())
    }

    @Test
    fun `deleting everything also stops it`() = runBlocking {
        watcher.start()
        at(1, shown("chat"))
        watcher.deleteAll()
        at(2, shown("photos"))
        assertTrue(watcher.reports.first().isEmpty())

        watcher.start()
        at(3, shown("photos"))
        assertEquals(listOf(APP to "Gallery"), report().told())
    }

    @Test
    fun `times are when it happened, even if it is written down later`() = runBlocking {
        watcher.start()
        events.emit(PhoneEvent.AppShown("chat", START + 60_000))
        written.receive()
        clock = START + 900_000
        events.emit(PhoneEvent.ScreenOff(START + 120_000))
        written.receive()

        assertEquals(START + 60_000, report().moments.single().time)
        assertEquals(60_000L, report().moments.single().lasted)
    }

    @Test
    fun `what happens to the phone itself is noted too`() = runBlocking {
        watcher.start()
        at(1) { PhoneEvent.PhoneUnlocked(it) }
        at(1) { PhoneEvent.AppShown("chat", it) }
        at(2) { PhoneEvent.Charger(isConnected = false, it) }
        at(3) { PhoneEvent.AppInstalled("spy", it) }
        at(4) { PhoneEvent.AppRemoved("gone", it) }
        at(5) { PhoneEvent.SimCard(isIn = false, it) }
        at(6) { PhoneEvent.SwitchedOff(it) }
        at(8) { PhoneEvent.SwitchedOn(it) }
        at(9) { PhoneEvent.SimCard(isIn = true, it) }
        at(10) { PhoneEvent.Charger(isConnected = true, it) }

        val report = watcher.reports.first().single()
        assertEquals(
            listOf(
                UNLOCK, APP, Kind.CHARGER_OUT, Kind.INSTALLED, Kind.REMOVED, Kind.SIM_OUT,
                Kind.SWITCHED_OFF, Kind.SWITCHED_ON, Kind.SIM_IN, Kind.CHARGER_IN
            ),
            report.moments.map { it.kind }
        )
        assertEquals("Tracker", report.moments[3].appName)
        assertEquals("Without a name there is still its id", "gone", report.moments[4].appName)
        assertEquals("The app stayed open until the phone was switched off", 5 * 60_000L, report.moments[1].lasted)
        assertEquals(1, report.installed)
        assertEquals(1, report.appsOpened)
    }

    @Test
    fun `the owner taking the phone off the charger is still the owner`() = runBlocking {
        watcher.start()
        at(5) { PhoneEvent.PhoneUnlocked(it) }
        at(5) { PhoneEvent.Charger(isConnected = false, it) }
        assertEquals(listOf(Kind.CHARGER_OUT), watcher.reports.first().single().moments.map { it.kind })
        at(6) { PhoneEvent.AppInstalled("spy", it) }
        assertEquals(
            "Someone did something after all", listOf(UNLOCK, Kind.CHARGER_OUT, Kind.INSTALLED),
            watcher.reports.first().single().moments.map { it.kind }
        )
    }

    @Test
    fun `something that only a newer version knows is left out`() = runBlocking {
        watcher.start()
        val dao = database.watchDao()
        dao.insert(WatchMomentEntity(watchId = dao.runningId()!!, kind = "MOVED", startedAt = START))
        at(1) { PhoneEvent.AppShown("chat", it) }
        assertEquals(listOf(APP), watcher.reports.first().single().moments.map { it.kind })
    }

    private companion object {
        const val START = 1_000_000L
    }
}
