package com.numan.wcmp.feature.settings

import android.os.Build
import com.numan.wcmp.BuildConfig
import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * The errors WCMP ran into, as text the owner can read and copy. In English, because it is meant
 * for whoever fixes them.
 */
fun problemReport(
    problems: List<SecurityEventEntity>,
    phone: String = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}",
    zone: ZoneId = ZoneId.systemDefault()
): String {
    val format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(zone)
    return buildString {
        append("WCMP ${BuildConfig.VERSION_NAME}, $phone")
        problems.forEach { problem ->
            append("\n\n${format.format(Instant.ofEpochMilli(problem.timestamp))}  ${problem.title}\n")
            append(problem.description)
        }
    }
}
