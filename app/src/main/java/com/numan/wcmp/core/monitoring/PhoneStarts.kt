package com.numan.wcmp.core.monitoring

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.numan.wcmp.data.local.preferences.WcmpPreferences

/** Notices that the phone was started again. Android counts the starts, so this needs no permission. */
class PhoneStarts(
    private val preferences: WcmpPreferences,
    /** How often the phone has been started, or 0 when it doesn't say. */
    private val readCount: () -> Int,
    private val now: () -> Long = System::currentTimeMillis,
    private val sinceStart: () -> Long = SystemClock::elapsedRealtime
) {
    constructor(context: Context) : this(
        WcmpPreferences(context),
        { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0) }
    )

    /** @return when the phone was started, if WCMP runs for the first time since then. Otherwise null. */
    suspend fun newStart(): Long? {
        val count = readCount()
        val before = preferences.replaceStartCount(count)
        // 0 is the first time that WCMP looks at all
        return if (before == 0 || before == count) null else now() - sinceStart()
    }
}
