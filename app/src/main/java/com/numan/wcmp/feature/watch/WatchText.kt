package com.numan.wcmp.feature.watch

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.numan.wcmp.R
import com.numan.wcmp.domain.watch.WatchReport
import com.numan.wcmp.feature.activity.clock
import com.numan.wcmp.feature.activity.dayName
import com.numan.wcmp.feature.activity.dayOf

/** What happened, in one line. */
@Composable
fun WatchReport.summary(): String {
    val parts = buildList {
        if (unlocks > 0) add(pluralStringResource(R.plurals.watch_unlocks, unlocks, unlocks))
        if (appsOpened > 0) add(pluralStringResource(R.plurals.watch_apps, appsOpened, appsOpened))
        if (stayedLocked > 0) add(pluralStringResource(R.plurals.watch_locked, stayedLocked, stayedLocked))
        if (installed > 0) add(pluralStringResource(R.plurals.watch_installed, installed, installed))
    }
    return if (parts.isEmpty()) stringResource(R.string.watch_nothing) else parts.joinToString(" ")
}

/** From when to when, naming the second day only if it is another one. */
@Composable
fun WatchReport.period(): String {
    val start = stringResource(R.string.day_and_time, dayName(dayOf(startedAt)), clock(startedAt))
    val ended = endedAt ?: return start
    val end = if (dayOf(ended) == dayOf(startedAt)) clock(ended)
    else stringResource(R.string.day_and_time, dayName(dayOf(ended)), clock(ended))
    return stringResource(R.string.watch_period, start, end)
}

@Composable
fun durationText(millis: Long): String {
    val minutes = (millis / 60_000).toInt()
    return when {
        minutes < 1 -> stringResource(R.string.watch_under_minute)
        minutes < 60 -> stringResource(R.string.watch_minutes, minutes)
        else -> stringResource(R.string.watch_hours, minutes / 60, minutes % 60)
    }
}
