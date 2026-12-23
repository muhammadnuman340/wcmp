package com.numan.wcmp.core.monitoring

import com.numan.wcmp.domain.security.ForegroundApp
import com.numan.wcmp.domain.security.ForegroundMonitor
import com.numan.wcmp.domain.security.ForegroundMonitorStatus
import com.numan.wcmp.domain.watch.PhoneEvent
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object AccessibilityForegroundMonitor : ForegroundMonitor {
    private val lock = Any()

    private val _status = MutableStateFlow(ForegroundMonitorStatus.STOPPED)
    override val status: StateFlow<ForegroundMonitorStatus> = _status.asStateFlow()

    private val _foregroundApp = MutableStateFlow<ForegroundApp?>(null)
    override val foregroundApp: StateFlow<ForegroundApp?> = _foregroundApp.asStateFlow()

    private val _screenOff = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val screenOff: Flow<Unit> = _screenOff

    // Nothing here is kept. The watcher only writes it down while the owner has asked for that.
    private val _events = MutableSharedFlow<PhoneEvent>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val events: Flow<PhoneEvent> = _events

    private val _isConnected = MutableStateFlow(false)

    /** Whether the owner has allowed Accessibility access and Android is running the service. */
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private var lastShown: String? = null
    private var isRequestedToRun = false
    private var isServiceBound = false

    override fun start() {
        synchronized(lock) {
            isRequestedToRun = true
            updateStatusLocked()
        }
    }

    override fun stop() {
        synchronized(lock) {
            isRequestedToRun = false
            _foregroundApp.value = null
            updateStatusLocked()
        }
    }

    fun onServiceConnected() {
        synchronized(lock) {
            isServiceBound = true
            _isConnected.value = true
            updateStatusLocked()
        }
    }

    fun onServiceDisconnected() {
        synchronized(lock) {
            isServiceBound = false
            _isConnected.value = false
            lastShown = null
            _foregroundApp.value = null
            updateStatusLocked()
        }
    }

    fun onForegroundPackageChanged(packageName: CharSequence?, className: String? = null) {
        val pkg = packageName?.toString()?.takeIf { it.isNotBlank() } ?: return
        synchronized(lock) {
            lastShown = pkg
            _events.tryEmit(PhoneEvent.AppShown(pkg, System.currentTimeMillis()))
            if (!isRequestedToRun || _status.value != ForegroundMonitorStatus.RUNNING) return
            _foregroundApp.value = ForegroundApp(
                packageName = pkg,
                observedAt = System.currentTimeMillis()
            )
        }
    }

    fun onScreenOff() {
        _screenOff.tryEmit(Unit)
        _events.tryEmit(PhoneEvent.ScreenOff(System.currentTimeMillis()))
    }

    /**
     * The app under the keyguard comes back without a new window event, so report it again
     * to have it checked and locked.
     */
    fun onPhoneUnlocked() {
        synchronized(lock) {
            val time = System.currentTimeMillis()
            _events.tryEmit(PhoneEvent.PhoneUnlocked(time))
            lastShown?.let { _events.tryEmit(PhoneEvent.AppShown(it, time)) }
            val last = _foregroundApp.value ?: return
            _foregroundApp.value = last.copy(observedAt = System.currentTimeMillis())
        }
    }

    /** Apps are locked again after a pause, and one of them may be open. */
    fun checkAgain() = synchronized(lock) {
        val last = _foregroundApp.value ?: return
        // Always another time, or nobody would notice
        _foregroundApp.value = last.copy(observedAt = maxOf(System.currentTimeMillis(), last.observedAt + 1))
    }

    /** Something that has nothing to do with locking apps. Only Watch my phone and the offer to lock new apps listen. */
    fun onPhoneEvent(event: PhoneEvent) {
        _events.tryEmit(event)
    }

    /** The lock screen has just let someone into this app. */
    fun onLockedAppOpened(packageName: String) {
        _events.tryEmit(PhoneEvent.AppShown(packageName, System.currentTimeMillis()))
    }

    private fun updateStatusLocked() {
        _status.value = when {
            !isRequestedToRun -> ForegroundMonitorStatus.STOPPED
            !isServiceBound -> ForegroundMonitorStatus.REQUIRES_ACCESS
            else -> ForegroundMonitorStatus.RUNNING
        }
    }
}
