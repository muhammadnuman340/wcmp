package com.numan.wcmp.domain.security

import com.numan.wcmp.BuildConfig
import com.numan.wcmp.data.repository.ProtectedAppsRepository
import com.numan.wcmp.domain.protection.AppLockController
import com.numan.wcmp.domain.protection.AppLockState
import com.numan.wcmp.feature.protectedapps.model.ProtectedApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SecurityEngine(
    private val foregroundMonitor: ForegroundMonitor,
    private val protectedAppsRepository: ProtectedAppsRepository,
    private val eventProcessor: SecurityEventProcessor,
    private val appLockController: AppLockController?,
    private val coroutineScope: CoroutineScope,
    private val sessionManager: SecuritySessionManager? = null,
    private val ownPackage: String = BuildConfig.APPLICATION_ID
) {
    private val _state = MutableStateFlow(SecurityEngineState.DISABLED)
    val state: StateFlow<SecurityEngineState> = _state.asStateFlow()

    private val transitionMutex = Mutex()
    private val lifecycleLock = Any()

    private var monitorJob: Job? = null
    private var statusJob: Job? = null
    private var protectedAppsCacheJob: Job? = null
    private var screenOffJob: Job? = null

    /** Null until the list has loaded, so an app opened right after a restart waits to be checked. */
    private val cachedProtectedApps = MutableStateFlow<Map<String, ProtectedApp>?>(null)

    @Volatile
    private var currentProtectedSessionPackage: String? = null

    @Volatile
    var engineArmedAtTimestamp: Long? = null
        private set

    fun start() {
        synchronized(lifecycleLock) {
            if (monitorJob?.isActive == true && statusJob?.isActive == true) {
                foregroundMonitor.start()
                return
            }

            monitorJob?.cancel()
            statusJob?.cancel()
            protectedAppsCacheJob?.cancel()

            _state.update { SecurityEngineState.STARTING }
            if (engineArmedAtTimestamp == null) {
                engineArmedAtTimestamp = System.currentTimeMillis()
            }
            foregroundMonitor.start()

            protectedAppsCacheJob = coroutineScope.launch {
                protectedAppsRepository.observeProtectedAppsOnly().collect { list ->
                    cachedProtectedApps.value = list.associateBy { it.packageName }
                }
            }

            statusJob = coroutineScope.launch {
                foregroundMonitor.status.collect { status ->
                    when (status) {
                        ForegroundMonitorStatus.RUNNING -> _state.update {
                            SecurityEngineState.RUNNING
                        }
                        ForegroundMonitorStatus.REQUIRES_ACCESS -> _state.update {
                            SecurityEngineState.WAITING_FOR_ACCESS
                        }
                        ForegroundMonitorStatus.ERROR -> _state.update {
                            SecurityEngineState.ERROR
                        }
                        ForegroundMonitorStatus.STOPPED,
                        ForegroundMonitorStatus.NOT_AVAILABLE -> {
                            _state.update { SecurityEngineState.DISABLED }
                        }
                        else -> {}
                    }
                }
            }

            screenOffJob?.cancel()
            screenOffJob = coroutineScope.launch {
                foregroundMonitor.screenOff.collect {
                    transitionMutex.withLock {
                        endActiveProtectedSession(inFront = null)
                        appLockController?.lockAll()
                    }
                }
            }

            monitorJob = coroutineScope.launch {
                foregroundMonitor.foregroundApp.collect { app ->
                    transitionMutex.withLock {
                        handleForegroundTransition(app)
                    }
                }
            }
        }
    }

    fun stop() {
        synchronized(lifecycleLock) {
            _state.update { SecurityEngineState.DISABLED }
            engineArmedAtTimestamp = null
            foregroundMonitor.stop()
            monitorJob?.cancel()
            statusJob?.cancel()
            protectedAppsCacheJob?.cancel()
            screenOffJob?.cancel()
            screenOffJob = null
            cachedProtectedApps.value = null
            monitorJob = null
            statusJob = null
            protectedAppsCacheJob = null
            currentProtectedSessionPackage = null
            sessionManager?.endSession(SecuritySessionStatus.CANCELLED)
        }
    }

    /** Whether opening this app right now shows the lock screen. */
    fun isCovered(packageName: String): Boolean =
        state.value == SecurityEngineState.RUNNING &&
            cachedProtectedApps.value?.containsKey(packageName) == true &&
            appLockController?.isOpen(packageName) != true

    private suspend fun handleForegroundTransition(app: ForegroundApp?) {
        if (app == null) {
            endActiveProtectedSession(inFront = null)
            return
        }

        // If WCMP itself is in the foreground, check if AppLockController is actively locking/authenticating.
        // Do NOT tear down the active protected session while AppLockActivity is prompting for biometrics.
        if (app.packageName == ownPackage) {
            val lockState = appLockController?.state?.value
            if (lockState == AppLockState.LOCK_REQUIRED || lockState == AppLockState.AUTHENTICATING) {
                return
            }
            endActiveProtectedSession(app)
            return
        }

        val matchedApp = cachedProtectedApps.filterNotNull().first()[app.packageName]
        if (matchedApp == null) {
            endActiveProtectedSession(app)
            return
        }

        if (currentProtectedSessionPackage == app.packageName) {
            // Someone can switch back to the app without unlocking it, so check again.
            // This does nothing when the app is already unlocked.
            coverIfLocked(app.copy(applicationName = matchedApp.name))
            return
        }

        // If transitioning directly from Protected App A to Protected App B, close Session A first
        if (currentProtectedSessionPackage != null && currentProtectedSessionPackage != app.packageName) {
            endActiveProtectedSession(app)
        }

        currentProtectedSessionPackage = app.packageName
        val enrichedApp = app.copy(applicationName = matchedApp.name)

        sessionManager?.startSession(
            trigger = "Protected App Access",
            protectedPackage = app.packageName
        )
        eventProcessor.processProtectedAppAccess(enrichedApp)
        coverIfLocked(enrichedApp)
    }

    /** Waits until that is done. What comes in front next could undo it halfway. */
    private suspend fun coverIfLocked(app: ForegroundApp) {
        appLockController?.onProtectedAppAccessed(app)?.join()
    }

    private fun endActiveProtectedSession(inFront: ForegroundApp?) {
        appLockController?.onProtectedAppsLeft(inFront)
        if (currentProtectedSessionPackage != null) sessionManager?.endSession()
        currentProtectedSessionPackage = null
    }
}
