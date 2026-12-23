package com.numan.wcmp.core.monitoring

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.TelephonyManager
import com.numan.wcmp.core.problems.Problems

/** Notices a SIM card being taken out or put in. Whose card it is stays unknown. */
class SimCards(
    /** For each slot whether it has a card, or null while Android doesn't know. */
    private val readSlots: () -> List<Boolean?>
) {
    private val known = mutableMapOf<Int, Boolean>()

    /** @return true for each card put in and false for each one taken out since the last call. */
    fun changes(): List<Boolean> = readSlots().mapIndexedNotNull { slot, hasCard ->
        if (hasCard == null) return@mapIndexedNotNull null
        val before = known.put(slot, hasCard)
        hasCard.takeIf { before != null && before != hasCard }
    }

    companion object {
        /** Sent to everyone when a card changes. Android has no public name for it. */
        const val ACTION_CHANGED = "android.intent.action.SIM_STATE_CHANGED"

        /** Needs no permission. */
        fun readSlots(context: Context): List<Boolean?> {
            if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) return emptyList()
            return try {
                val phone = context.getSystemService(TelephonyManager::class.java)
                @Suppress("DEPRECATION")
                val slots =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) phone.activeModemCount else phone.phoneCount
                List(slots) { slot ->
                    when (phone.getSimState(slot)) {
                        TelephonyManager.SIM_STATE_ABSENT -> false
                        // Also while airplane mode is on
                        TelephonyManager.SIM_STATE_UNKNOWN, TelephonyManager.SIM_STATE_NOT_READY -> null
                        else -> true
                    }
                }
            } catch (e: RuntimeException) {
                Problems.note("Reading the SIM card slots", e)
                emptyList()
            }
        }
    }
}
