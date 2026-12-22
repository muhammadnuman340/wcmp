package com.numan.wcmp.feature.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.numan.wcmp.core.access.PhoneAccess
import com.numan.wcmp.core.security.DeviceAuth
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.data.repository.ProtectedAppsRepository
import com.numan.wcmp.data.repository.SecurityRepository
import com.numan.wcmp.domain.security.SecurityEngine
import com.numan.wcmp.domain.security.SecurityEngineState
import com.numan.wcmp.feature.activity.Attempt
import com.numan.wcmp.feature.activity.observeAttempts
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Whether apps are really being locked right now, and if not, what is in the way. */
enum class LockStatus { ON, TURNED_OFF, NO_SCREEN_LOCK, NEEDS_ACCESS, NO_APPS }

data class PhoneSetup(val hasScreenLock: Boolean, val canUseCamera: Boolean)

data class HomeUiState(
    val status: LockStatus,
    val lockedCount: Int = 0,
    val setup: PhoneSetup = PhoneSetup(hasScreenLock = true, canUseCamera = true),
    val latest: Attempt? = null
)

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
    private val readSetup: () -> PhoneSetup
) : ViewModel() {

    private val setup = MutableStateFlow(readSetup())

    /** Null for the moment it takes to read the current state, so Home never flashes a wrong one. */
    val uiState: StateFlow<HomeUiState?> = combine(
        security.autoProtectionEnabled,
        engine.state,
        apps.observeProtectedAppsOnly().map { it.size },
        observeAttempts(security, apps).map { list -> list.firstOrNull { it.isSuspicious } },
        setup
    ) { isTurnedOn, engineState, lockedCount, latest, setup ->
        if (isTurnedOn && engineState == SecurityEngineState.STARTING) return@combine null
        HomeUiState(
            status = lockStatus(isTurnedOn, engineState, lockedCount, setup.hasScreenLock),
            lockedCount = lockedCount,
            setup = setup,
            latest = latest
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Call when the user comes back, since they may have changed something in Android settings. */
    fun refresh() {
        setup.value = readSetup()
    }

    fun turnOn() {
        viewModelScope.launch { security.setAutoProtection(true) }
        engine.start()
    }

    fun turnOff() {
        viewModelScope.launch { security.setAutoProtection(false) }
        engine.stop()
    }

    companion object {
        fun factory(context: Context) = viewModelFactory {
            val app = context.applicationContext
            initializer {
                HomeViewModel(
                    WcmpRepositoryProvider.getSecurityRepository(app),
                    WcmpRepositoryProvider.getProtectedAppsRepository(app),
                    WcmpRepositoryProvider.getSecurityEngine(app)
                ) {
                    PhoneSetup(DeviceAuth.hasScreenLock(app), PhoneAccess.canUseCamera(app))
                }
            }
        }
    }
}
