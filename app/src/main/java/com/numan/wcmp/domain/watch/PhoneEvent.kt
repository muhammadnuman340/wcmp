package com.numan.wcmp.domain.watch

/** What happens on the phone, with the time it happened rather than the time it is written down. */
sealed interface PhoneEvent {
    val time: Long

    data class AppShown(val packageName: String, override val time: Long) : PhoneEvent
    data class ScreenOff(override val time: Long) : PhoneEvent
    data class PhoneUnlocked(override val time: Long) : PhoneEvent
}
