package com.numan.wcmp.core.evidence

import androidx.activity.ComponentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** The WCMP screen that is showing. Android only lets an app use the camera while one is. */
object CameraScreen {
    private val showing = MutableStateFlow<LifecycleOwner?>(null)

    private val _isTakingPhoto = MutableStateFlow(false)

    /** Screens say so while this is true, so the camera is never used without a word. */
    val isTakingPhoto: StateFlow<Boolean> = _isTakingPhoto.asStateFlow()

    /** Lets photos be taken while [activity] is showing. Call once, when it is created. */
    fun add(activity: ComponentActivity) = activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            showing.value = owner
        }

        override fun onStop(owner: LifecycleOwner) {
            // The next screen may have started before this one stopped
            showing.compareAndSet(owner, null)
        }
    })

    fun isShowing(screen: LifecycleOwner) = showing.value === screen

    /** Waits a moment, because Android 10 checks the PIN on a screen of its own that covers ours. */
    suspend fun await(maxMillis: Long): LifecycleOwner? =
        withTimeoutOrNull(maxMillis) { showing.filterNotNull().first() }

    suspend fun <T> whileTakingPhoto(take: suspend () -> T): T {
        _isTakingPhoto.value = true
        try {
            return take()
        } finally {
            _isTakingPhoto.value = false
        }
    }
}
