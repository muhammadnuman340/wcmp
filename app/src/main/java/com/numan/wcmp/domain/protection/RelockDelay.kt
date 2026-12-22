package com.numan.wcmp.domain.protection

/** How long an unlocked app may be left before it asks again. The screen turning off always locks. */
enum class RelockDelay(val millis: Long) {
    RIGHT_AWAY(0),
    ONE_MINUTE(60_000),
    FIVE_MINUTES(300_000);

    companion object {
        fun fromKey(key: String?): RelockDelay = entries.firstOrNull { it.name == key } ?: RIGHT_AWAY
    }
}
