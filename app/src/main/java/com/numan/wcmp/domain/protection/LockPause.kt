package com.numan.wcmp.domain.protection

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * A time in which locked apps open without asking, because the owner wants that for a while. It always ends
 * by itself. It isn't saved, so it also ends when WCMP is stopped.
 */
class LockPause(
    private val scope: CoroutineScope,
    /** A clock that goes on while the phone sleeps, and that nobody can turn back. */
    private val elapsed: () -> Long,
    private val now: () -> Long = System::currentTimeMillis,
    /** Locking has started again while the phone is in use, so the app that is open has to be checked. */
    private val onOver: () -> Unit = {}
) {
    enum class Length(val millis: Long?) {
        UNTIL_SCREEN_OFF(null),
        QUARTER_HOUR(15 * 60_000L),
        HOUR(60 * 60_000L)
    }

    /** @param until the time on the wall when it ends, or null when it ends with the screen turning off. */
    data class Pause(val until: Long?)

    private val _current = MutableStateFlow<Pause?>(null)
    val current: StateFlow<Pause?> = _current.asStateFlow()

    @Volatile
    private var endsAt = 0L
    private var timer: Job? = null

    /** Also right in the first moment after the phone slept, when the timer is late. */
    fun isOn(): Boolean {
        val pause = _current.value ?: return false
        if (pause.until == null || elapsed() < endsAt) return true
        stop()
        return false
    }

    fun start(length: Length) {
        timer?.cancel()
        endsAt = elapsed() + (length.millis ?: 0)
        _current.value = Pause(length.millis?.let { now() + it })
        if (length.millis == null) return
        timer = scope.launch {
            // Waiting stands still while the phone sleeps, so look again every now and then
            while (isOn()) delay((endsAt - elapsed()).coerceIn(1, LOOK_AGAIN_MILLIS))
            onOver()
        }
    }

    /** The owner wants their apps locked again. */
    fun end() {
        timer?.cancel()
        if (stop()) onOver()
    }

    fun onScreenOff() {
        if (_current.value?.until == null) stop()
    }

    private fun stop(): Boolean {
        val wasOn = _current.value != null
        _current.value = null
        return wasOn
    }

    private companion object {
        const val LOOK_AGAIN_MILLIS = 30_000L
    }
}
