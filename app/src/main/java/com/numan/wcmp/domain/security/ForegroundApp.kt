package com.numan.wcmp.domain.security

data class ForegroundApp(
    val packageName: String,
    val applicationName: String? = null,
    val observedAt: Long = System.currentTimeMillis(),
    /** The same moment on the clock of Android's own events, which nobody can turn back. */
    val seenAt: Long = now()
) {
    companion object {
        /** The clock of [seenAt]. */
        fun now(): Long = System.nanoTime() / 1_000_000
    }
}
