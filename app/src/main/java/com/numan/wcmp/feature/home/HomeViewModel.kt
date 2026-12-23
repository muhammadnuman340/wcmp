package com.numan.wcmp.feature.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.numan.wcmp.core.access.PhoneAccess
import com.numan.wcmp.core.monitoring.AccessibilityForegroundMonitor
import com.numan.wcmp.core.security.DeviceAuth
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.data.repository.ProtectedAppsRepository
import com.numan.wcmp.data.repository.SecurityRepository
import com.numan.wcmp.domain.protection.LockPause
import com.numan.wcmp.domain.security.SecurityEngine
import com.numan.wcmp.domain.security.SecurityEngineState
import com.numan.wcmp.domain.watch.PhoneWatcher
import com.numan.wcmp.domain.watch.WatchReport
import com.numan.wcmp.feature.activity.Attempt
import com.numan.wcmp.feature.activity.DayTries
import com.numan.wcmp.feature.activity.countNew
import com.numan.wcmp.feature.activity.lastSevenDays
import com.numan.wcmp.feature.activity.observeAttempts
import com.numan.wcmp.feature.activity.usualWhenUnusual
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Whether apps are really being locked right now, and if not, what is in the way. */
enum class LockStatus {
    ON, PAUSED, TURNED_OFF, NO_SCREEN_LOCK, NEEDS_ACCESS, NO_APPS;

    /** Everything is set up, even if the owner wants a pause right now. */
    val isSetUp: Boolean get() = this == ON || this == PAUSED
}

data class PhoneSetup(
    val hasScreenLock: Boolean,
    val canUseCamera: Boolean,
    /** Android 13 and later grey WCMP out in Accessibility settings when it was installed from a file. */
    val accessMayBeBlocked: Boolean = false
)

data class HomeUiState(
    val status: LockStatus,
    /** Package names, in the order of their app names. */
    val lockedApps: List<String> = emptyList(),
    val setup: PhoneSetup = PhoneSetup(hasScreenLock = true, canUseCamera = true),
    val latest: Attempt? = null,
    val newCount: Int = 0,
    val week: List<DayTries> = emptyList(),
    /** How many tries earlier weeks had. Only when this one stands out. */
    val usualTries: Int? = null,
    val photoCount: Int = 0,
    val takesPhotos: Boolean = true,
    /** The watch that is running, if any. */
    val watch: WatchReport? = null,
    /** Whether Android tells WCMP which app is open. */
    val canWatch: Boolean = false,
    /** Only while [status] is PAUSED. */
    val pause: LockPause.Pause? = null
) {
    val lockedCount: Int get() = lockedApps.size

    /** A pause means nothing while apps aren't locked for another reason. */
    fun with(pause: LockPause.Pause?): HomeUiState =
        if (pause == null || status != LockStatus.ON) this else copy(status = LockStatus.PAUSED, pause = pause)
}

internal fun lockStatus(
    isTurnedOn: Boolean,
    engine: SecurityEngineState,
    lockedCount: Int,
    hasScreenLock: Boolean
): LockStatus = when {
    !hasScreenLock -> LockStatus.NO_SCREEN_LOCK
    !isTurnedOn -> LockStatus.TURNED_OFF
    engine != SecurityEngineState.RUNNING -> LockStatus.NEEDS_ACCESS
    lockedCount == 0 -> LockStatus.NO_APPS
    else -> LockStatus.ON
}

class HomeViewModel(
    private val security: SecurityRepository,
    apps: ProtectedAppsRepository,
    private val engine: SecurityEngine,
    private val watcher: PhoneWatcher,
    private val lockPause: LockPause,
    canSeeApps: Flow<Boolean>,
    private val readSetup: () -> PhoneSetup
) : ViewModel() {

    private val setup = MutableStateFlow(readSetup())

    /** Null for the moment it takes to read the current state, so Home never flashes a wrong one. */
    val uiState: StateFlow<HomeUiState?> = combine(
        security.autoProtectionEnabled,
        engine.state,
        apps.observeProtectedAppsOnly().map { list ->
            list.sortedBy { it.name.lowercase() }.map { it.packageName }
        },
        combine(
            observeAttempts(security, apps), security.activitySeenAt, security.cameraEvidenceEnabled, ::Triple
        ),
        setup
    ) { isTurnedOn, engineState, lockedApps, (attempts, seenAt, takesPhotos), setup ->
        if (isTurnedOn && engineState == SecurityEngineState.STARTING) return@combine null
        HomeUiState(
            status = lockStatus(isTurnedOn, engineState, lockedApps.size, setup.hasScreenLock),
            lockedApps = lockedApps,
            setup = setup,
            latest = attempts.firstOrNull { it.isSuspicious },
            newCount = attempts.countNew(seenAt),
            week = attempts.lastSevenDays(),
            usualTries = attempts.usualWhenUnusual(),
            photoCount = attempts.count { it.photoId != null },
            takesPhotos = takesPhotos
        )
    }.combine(combine(watcher.running, canSeeApps, ::Pair)) { state, (watch, canSee) ->
        state?.copy(watch = watch, canWatch = canSee)
    }.combine(lockPause.current) { state, pause ->
        state?.with(pause)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Call when the user comes back, since they may have changed something in Android settings. */
    fun refresh() {
        setup.value = readSetup()
    }

    fun turnOn() {
        viewModelScope.launch { security.setAutoProtection(true) }
        engine.start()
    }

    fun pause(length: LockPause.Length) = lockPause.start(length)

    fun endPause() = lockPause.end()

    fun turnOff() {
        lockPause.end()
        viewModelScope.launch { security.setAutoProtection(false) }
        engine.stop()
    }

    fun startWatching() {
        viewModelScope.launch { watcher.start() }
    }

    fun stopWatching(onStopped: (reportId: Long) -> Unit) {
        viewModelScope.launch { watcher.stop()?.let(onStopped) }
    }

    companion object {
        fun factory(context: Context) = viewModelFactory {
            val app = context.applicationContext
            initializer {
                HomeViewModel(
                    WcmpRepositoryProvider.getSecurityRepository(app),
                    WcmpRepositoryProvider.getProtectedAppsRepository(app),
                    WcmpRepositoryProvider.getSecurityEngine(app),
                    WcmpRepositoryProvider.getPhoneWatcher(app),
                    WcmpRepositoryProvider.lockPause,
                    AccessibilityForegroundMonitor.isConnected
                ) {
                    PhoneSetup(
                        hasScreenLock = DeviceAuth.hasScreenLock(app),
                        canUseCamera = PhoneAccess.canUseCamera(app),
                        accessMayBeBlocked = PhoneAccess.mayBlockAccessibility(app)
                    )
                }
            }
        }
    }
}
