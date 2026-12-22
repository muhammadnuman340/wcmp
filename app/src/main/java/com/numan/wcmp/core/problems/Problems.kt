package com.numan.wcmp.core.problems

import kotlinx.coroutines.CancellationException

/**
 * Where errors go that nobody is on the screen to see. They are kept on the phone and shown in
 * Settings, so the owner can find out what went wrong and pass it on if they want to.
 */
object Problems {
    @Volatile
    private var keep: ((place: String, detail: String) -> Unit)? = null

    /** Called once, when WCMP starts. */
    fun keepWith(keep: (place: String, detail: String) -> Unit) {
        this.keep = keep
    }

    /** @param place what WCMP was doing, in a few words. */
    fun note(place: String, error: Throwable) {
        // Work that was called off is not a problem
        if (error !is CancellationException) note(place, describe(error))
    }

    fun note(place: String, detail: String) {
        keep?.invoke(place, detail.take(MAX_LENGTH))
    }

    internal fun describe(error: Throwable): String = generateSequence(error) { it.cause }
        .take(MAX_CAUSES)
        .joinToString("\nbecause of ") { "${it.javaClass.simpleName}: ${it.message ?: "no message"}" }

    private const val MAX_CAUSES = 4
    private const val MAX_LENGTH = 600
}
