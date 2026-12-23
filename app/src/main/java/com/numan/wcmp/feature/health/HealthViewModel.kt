package com.numan.wcmp.feature.health

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.numan.wcmp.core.health.PhoneReader
import com.numan.wcmp.core.health.PhoneReadings
import com.numan.wcmp.core.health.PhotoCheck
import com.numan.wcmp.core.health.PhotoFault
import com.numan.wcmp.core.monitoring.AccessibilityForegroundMonitor
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.data.repository.ProtectedAppsRepository
import com.numan.wcmp.data.repository.SecurityRepository
import com.numan.wcmp.feature.activity.Attempt
import com.numan.wcmp.feature.activity.observeAttempts
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HealthViewModel(
    security: SecurityRepository,
    apps: ProtectedAppsRepository,
    isAccessRunning: Flow<Boolean>,
    isPaused: Flow<Boolean>,
    private val readPhone: () -> PhoneReadings,
    private val checkPhoto: suspend (photoId: String) -> PhotoFault?,
    private val background: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis
) : ViewModel() {

    private val phone = MutableStateFlow<PhoneReadings?>(null)
    private val photoCheck = MutableStateFlow<PhotoCheck>(PhotoCheck.NotDone)
    private var checkJob: Job? = null

    /** Null for the moment it takes to read the phone. */
    val uiState: StateFlow<HealthState?> = combine(
        phone.filterNotNull(),
        combine(isAccessRunning, combine(security.autoProtectionEnabled, isPaused, ::Pair), security.cameraEvidenceEnabled, ::Triple),
        apps.observeProtectedAppsOnly().map { list -> list.mapTo(HashSet()) { it.packageName } },
        combine(
            security.notifiesTries, security.notifiesProtection, security.notifiesNewApps, security.keepActivityDays
        ) { tries, protection, newApps, keepDays -> (tries || protection || newApps) to keepDays },
        combine(observeAttempts(security, apps), photoCheck, ::Pair)
    ) { phone, (isRunning, lock, takesPhotos), locked, (wantsNotifications, keepDays), (attempts, check) ->
        val (isLockOn, isPaused) = lock
        // Older gaps were deleted, so nothing can be said about them
        val gapDays = if (keepDays == 0) HealthState.GAP_DAYS else minOf(keepDays, HealthState.GAP_DAYS)
        val since = now() - gapDays * DAY_MILLIS
        HealthState(
            phone = phone,
            isAccessRunning = isRunning,
            isAppLockOn = isLockOn,
            isPaused = isLockOn && isPaused,
            lockedApps = locked,
            takesPhotos = takesPhotos,
            wantsNotifications = wantsNotifications,
            gaps = attempts.filter { it.kind == Attempt.Kind.NOT_PROTECTED && (it.gap?.endedAt ?: now()) >= since },
            gapDays = gapDays,
            photos = attempts.filter { it.photoId != null },
            photoCheck = check
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Call each time the screen comes back, since the owner may have changed something in Android settings. */
    fun refresh() {
        viewModelScope.launch { phone.value = withContext(background) { readPhone() } }
    }

    fun checkPhotos() {
        if (checkJob?.isActive == true) return
        checkJob = viewModelScope.launch {
            val ids = uiState.filterNotNull().first().photos.mapNotNull { it.photoId }
            val faults = LinkedHashMap<String, PhotoFault>()
            ids.forEachIndexed { index, id ->
                photoCheck.value = PhotoCheck.Running(index, ids.size)
                checkPhoto(id)?.let { faults[id] = it }
            }
            photoCheck.value = PhotoCheck.Done(ids.toSet(), faults)
        }
    }

    /** Call when the health check is closed. By the next time, the answer may not be true any more. */
    fun forgetPhotoCheck() {
        checkJob?.cancel()
        photoCheck.value = PhotoCheck.NotDone
    }

    companion object {
        private const val DAY_MILLIS = 24 * 60 * 60 * 1000L

        fun factory(context: Context) = viewModelFactory {
            val app = context.applicationContext
            initializer {
                HealthViewModel(
                    WcmpRepositoryProvider.getSecurityRepository(app),
                    WcmpRepositoryProvider.getProtectedAppsRepository(app),
                    AccessibilityForegroundMonitor.isConnected,
                    WcmpRepositoryProvider.lockPause.current.map { it != null },
                    readPhone = PhoneReader(app)::read,
                    checkPhoto = WcmpRepositoryProvider.getPhotoStore(app)::check
                )
            }
        }
    }
}
