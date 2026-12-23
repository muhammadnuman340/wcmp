package com.numan.wcmp.domain.protection

import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.data.repository.SecurityRepository
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Why apps were not being locked. Saved by name, so don't rename these. */
enum class GapCause {
    /** WCMP's access was turned off while it was running. */
    ACCESS_OFF,

    /** App Lock was turned off in WCMP. */
    LOCK_OFF,

    /** WCMP was stopped altogether, and found its access gone when it next started. */
    FOUND_OFF,

    /** The access is on, but Android does not run it. */
    NOT_RUNNING,
    /** Locking was paused in WCMP. */
    PAUSED
}

/**
 * Writes down each time that locked apps stopped being locked, from when until when. Without it,
 * someone could turn WCMP off, look around, turn it on again, and leave no trace.
 *
 * Only what is certain is written down. The phone being switched off is not a gap, and neither is
 * Android starting WCMP again after an update.
 */
class ProtectionLog(
    private val repository: SecurityRepository,
    /** Whether Android is running WCMP's access. */
    private val isConnected: Flow<Boolean>,
    private val hasLockedApps: Flow<Boolean>,
    /** Something that only happens while the access works, such as the screen turning off. */
    private val signsOfLife: Flow<Unit>,
    /** Whether the access is switched on in Android settings. */
    private val isAccessAllowed: () -> Boolean,
    private val isPaused: Flow<Boolean> = flowOf(false),
    private val onStopped: suspend (GapCause) -> Unit = {},
    private val onBack: suspend () -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis
) {
    private sealed interface State {
        data object Protecting : State
        data object NothingToProtect : State

        /** Android is still starting the access, or has just stopped it and may start it again. */
        data object Unclear : State
        data class Off(val cause: GapCause) : State
    }

    private enum class Connection { ON, JUST_OFF, OFF }

    private val mutex = Mutex()

    /** Whether apps were being locked at some point since WCMP started. */
    private var hasProtected = false
    private var isProtecting = false
    private var disconnectedAt = 0L

    /** Runs until it is cancelled. */
    suspend fun run() = coroutineScope {
        disconnectedAt = now()
        launch {
            signsOfLife.collect {
                mutex.withLock { if (isProtecting) repository.setProtectedAt(now()) }
            }
        }
        combine(
            repository.autoProtectionEnabled, isPaused, hasLockedApps, connection()
        ) { isLockOn, isPaused, hasApps, connection ->
            when {
                !hasApps -> State.NothingToProtect
                !isLockOn -> State.Off(GapCause.LOCK_OFF)
                isPaused -> State.Off(GapCause.PAUSED)
                connection == Connection.ON -> State.Protecting
                !isAccessAllowed() -> State.Off(GapCause.ACCESS_OFF)
                connection == Connection.OFF -> State.Off(GapCause.NOT_RUNNING)
                else -> State.Unclear
            }
        }.collect { state -> mutex.withLock { handle(state) } }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun connection(): Flow<Connection> = isConnected.distinctUntilChanged().transformLatest { isOn ->
        if (isOn) {
            emit(Connection.ON)
            return@transformLatest
        }
        disconnectedAt = now()
        emit(Connection.JUST_OFF)
        // The setting can change a moment after the access stops
        delay(2_000)
        emit(Connection.JUST_OFF)
        delay(RESTART_MILLIS)
        emit(Connection.OFF)
    }

    private suspend fun handle(state: State) {
        isProtecting = state == State.Protecting
        when (state) {
            State.Protecting -> {
                hasProtected = true
                repository.setProtectedAt(now())
                endGap()
            }
            State.NothingToProtect -> {
                hasProtected = false
                repository.setProtectedAt(0)
                endGap()
            }
            is State.Off -> startGap(state.cause)
            State.Unclear -> Unit
        }
    }

    private suspend fun startGap(cause: GapCause) {
        if (repository.openProtectionGap() != null) return
        val lastProtected = repository.protectedAt.first()
        // Apps that were never locked have not stopped being locked
        if (!hasProtected && lastProtected == 0L) return

        val isFound = cause == GapCause.ACCESS_OFF && !hasProtected
        val start = when {
            isFound -> lastProtected
            cause == GapCause.LOCK_OFF || cause == GapCause.PAUSED -> now()
            else -> disconnectedAt
        }
        repository.insertSecurityEvent(
            SecurityEventEntity(
                id = UUID.randomUUID().toString(),
                type = EVENT_TYPE,
                severity = "HIGH",
                title = "Protection stopped",
                description = "",
                trigger = (if (isFound) GapCause.FOUND_OFF else cause).name,
                timestamp = start,
                evidenceCount = 0,
                duration = 0,
                status = STATUS_OPEN
            )
        )
        hasProtected = false
        repository.setProtectedAt(0)
        onStopped(cause)
    }

    private suspend fun endGap() {
        val gap = repository.openProtectionGap() ?: return
        repository.endProtectionGap(gap.id, (now() - gap.timestamp).coerceAtLeast(0))
        onBack()
    }

    companion object {
        const val EVENT_TYPE = "PROTECTION_OFF"
        const val STATUS_OPEN = "OPEN"
        const val STATUS_ENDED = "ENDED"

        /** Android starts the access again within seconds after an update or a restart. */
        private const val RESTART_MILLIS = 90_000L
    }
}
