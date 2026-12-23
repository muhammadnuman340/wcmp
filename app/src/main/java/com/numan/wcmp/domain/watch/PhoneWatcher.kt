package com.numan.wcmp.domain.watch

import com.numan.wcmp.data.local.database.dao.WatchDao
import com.numan.wcmp.data.local.database.entity.WatchEntity
import com.numan.wcmp.data.local.database.entity.WatchMomentEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * "Watch my phone": from the moment the owner turns it on until they turn it off, notes when the
 * phone is unlocked and which apps are opened. Notes nothing at any other time.
 *
 * Whether it is on is kept in the database, so it carries on after the phone restarts.
 */
class PhoneWatcher(
    events: Flow<PhoneEvent>,
    private val dao: WatchDao,
    scope: CoroutineScope,
    /** Null for what nobody opens on purpose, like the home screen, and for WCMP itself. */
    private val appName: (packageName: String) -> String?,
    /** Whether the lock screen is covering this app right now. */
    private val isCovered: (packageName: String) -> Boolean,
    /** The name of any app, also of one that was just removed. */
    private val anyName: suspend (packageName: String) -> String? = { appName(it) },
    private val now: () -> Long = System::currentTimeMillis
) {
    private class Open(val momentId: Long, val packageName: String, val kind: WatchMoment.Kind)

    private val mutex = Mutex()
    private var runningId: Long? = null
    private var hasLoaded = false
    private var open: Open? = null

    /** Newest first. */
    val reports: Flow<List<WatchReport>> = dao.observeAll().map { list -> list.map { it.toReport() } }
    val running: Flow<WatchReport?> =
        reports.map { list -> list.firstOrNull { it.isRunning } }.distinctUntilChanged()

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            events.collect(::add)
        }
    }

    suspend fun add(event: PhoneEvent) = alone { note(event) }

    suspend fun start() = alone {
        if (loadRunningId() != null) return@alone
        open = null
        runningId = dao.insert(WatchEntity(startedAt = now()))
    }

    /** Gives back the report that just ended, if there was one. */
    suspend fun stop(): Long? = alone {
        val id = loadRunningId()
        endOpen(now())
        dao.endWatches(now())
        runningId = null
        id
    }

    suspend fun delete(reportId: Long) = alone {
        dao.delete(reportId)
        if (reportId == runningId) forgetRunning()
    }

    suspend fun deleteAll() = alone {
        dao.deleteAll()
        forgetRunning()
    }

    /**
     * One thing at a time, and never on the thread of whoever asked. A busy screen would
     * otherwise hold up what is being written down.
     */
    private suspend fun <T> alone(block: suspend () -> T): T =
        withContext(Dispatchers.Default) { mutex.withLock { block() } }

    private suspend fun note(event: PhoneEvent) {
        val id = loadRunningId() ?: return
        when (event) {
            is PhoneEvent.ScreenOff -> endOpen(event.time)
            is PhoneEvent.PhoneUnlocked -> {
                endOpen(event.time)
                noteMoment(id, WatchMoment.Kind.UNLOCK, event.time)
            }
            is PhoneEvent.AppShown -> noteApp(id, event.packageName, event.time)
            is PhoneEvent.SwitchedOff -> {
                endOpen(event.time)
                noteMoment(id, WatchMoment.Kind.SWITCHED_OFF, event.time)
            }
            is PhoneEvent.SwitchedOn -> noteMoment(id, WatchMoment.Kind.SWITCHED_ON, event.time)
            // These happen around the app that is open, so they don't end it
            is PhoneEvent.Charger -> noteMoment(
                id, if (event.isConnected) WatchMoment.Kind.CHARGER_IN else WatchMoment.Kind.CHARGER_OUT, event.time
            )
            is PhoneEvent.SimCard ->
                noteMoment(id, if (event.isIn) WatchMoment.Kind.SIM_IN else WatchMoment.Kind.SIM_OUT, event.time)
            is PhoneEvent.AppInstalled ->
                noteMoment(id, WatchMoment.Kind.INSTALLED, event.time, event.packageName)
            is PhoneEvent.AppRemoved ->
                noteMoment(id, WatchMoment.Kind.REMOVED, event.time, event.packageName)
        }
    }

    private suspend fun noteMoment(watchId: Long, kind: WatchMoment.Kind, time: Long, packageName: String? = null) {
        dao.insert(
            WatchMomentEntity(
                watchId = watchId,
                kind = kind.name,
                packageName = packageName,
                appName = packageName?.let { anyName(it) ?: it },
                startedAt = time
            )
        )
    }

    private suspend fun noteApp(watchId: Long, packageName: String, time: Long) {
        val name = appName(packageName) ?: return endOpen(time)
        val kind = if (isCovered(packageName)) WatchMoment.Kind.STAYED_LOCKED else WatchMoment.Kind.APP
        // Moving around inside one app is still the same visit
        if (open?.packageName == packageName && open?.kind == kind) return
        endOpen(time)
        val momentId = dao.insert(
            WatchMomentEntity(
                watchId = watchId,
                kind = kind.name,
                packageName = packageName,
                appName = name,
                startedAt = time
            )
        )
        open = Open(momentId, packageName, kind)
    }

    private suspend fun endOpen(time: Long) {
        open?.let { dao.endMoment(it.momentId, time) }
        open = null
    }

    private suspend fun loadRunningId(): Long? {
        if (!hasLoaded) {
            runningId = dao.runningId()
            hasLoaded = true
        }
        return runningId
    }

    private fun forgetRunning() {
        runningId = null
        open = null
    }
}
