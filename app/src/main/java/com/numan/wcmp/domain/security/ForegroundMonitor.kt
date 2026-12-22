package com.numan.wcmp.domain.security

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

interface ForegroundMonitor {
    val status: Flow<ForegroundMonitorStatus>
    val foregroundApp: Flow<ForegroundApp?>

    /** Emits each time the screen turns off. */
    val screenOff: Flow<Unit> get() = emptyFlow()

    fun start()
    fun stop()
}
