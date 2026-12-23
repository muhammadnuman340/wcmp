package com.numan.wcmp.core.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether WCMP itself is unlocked. Without this, anyone holding the phone could open WCMP,
 * turn protection off and delete the photos taken of them.
 */
class WcmpLock(
    private val graceMillis: Long = 30_000,
    private val now: () -> Long
) {
    private val _isUnlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    private var leftAt: Long? = null

    fun unlock() {
        leftAt = null
        _isUnlocked.value = true
    }

    /** Also called whenever the screen turns off, wherever WCMP is by then. */
    fun lock() {
        leftAt = null
        _isUnlocked.value = false
    }

    fun onLeave() {
        if (_isUnlocked.value) leftAt = now()
    }

    /**
     * A short trip away, such as allowing camera access in Android settings, does not lock WCMP again.
     * Turning the screen off in the meantime does, see [lock].
     */
    fun onReturn() {
        val left = leftAt ?: return
        leftAt = null
        if (now() - left > graceMillis) _isUnlocked.value = false
    }
}
