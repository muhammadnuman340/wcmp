package com.numan.wcmp.domain.watch

/** What happens on the phone, with the time it happened rather than the time it is written down. */
sealed interface PhoneEvent {
    val time: Long

    data class AppShown(val packageName: String, override val time: Long) : PhoneEvent
    data class ScreenOff(override val time: Long) : PhoneEvent
    data class PhoneUnlocked(override val time: Long) : PhoneEvent
    data class Charger(val isConnected: Boolean, override val time: Long) : PhoneEvent
    /** Taken out or put in. An eSIM that is switched off or on looks the same. */
    data class SimCard(val isIn: Boolean, override val time: Long) : PhoneEvent
    data class SwitchedOff(override val time: Long) : PhoneEvent
    /** The phone was started again. */
    data class SwitchedOn(override val time: Long) : PhoneEvent
    data class AppInstalled(val packageName: String, override val time: Long) : PhoneEvent
    data class AppRemoved(val packageName: String, override val time: Long) : PhoneEvent
}
