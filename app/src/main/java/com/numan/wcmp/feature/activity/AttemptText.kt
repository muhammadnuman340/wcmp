package com.numan.wcmp.feature.activity

import android.content.Context
import android.content.res.Resources
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.numan.wcmp.R
import com.numan.wcmp.domain.protection.GapCause
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

@Composable
fun Attempt.title(): String = title(LocalResources.current)

fun Attempt.title(resources: Resources): String {
    val app = appName ?: packageName ?: resources.getString(R.string.a_locked_app)
    return when (kind) {
        Attempt.Kind.FAILED -> resources.getString(R.string.attempt_failed, app)
        Attempt.Kind.LEFT -> resources.getString(R.string.attempt_left, app)
        Attempt.Kind.UNLOCKED -> resources.getString(R.string.attempt_unlocked, app)
        Attempt.Kind.NOT_CHECKED -> resources.getString(R.string.attempt_not_checked, app)
        Attempt.Kind.TEST_PHOTO -> resources.getString(R.string.attempt_test_photo)
        Attempt.Kind.NOT_PROTECTED -> resources.getString(R.string.gap_title)
        Attempt.Kind.PHONE_LOCK -> resources.getString(R.string.attempt_phone_lock)
    }
}

/** When it was: a moment for a try, or from when until when for a gap. */
@Composable
fun Attempt.whenText(): String {
    if (phoneLock != null) return pluralStringResource(R.plurals.tries_at, phoneLock.count, phoneLock.count, clock())
    if (gap == null) return clock()
    val start = clock()
    // The day is already above the entry, so only another day needs saying
    val end = gap.endedAt?.let {
        if (dayOf(it) == day()) clock(it) else stringResource(R.string.day_and_time, dayName(dayOf(it)), clock(it))
    }
    val startIsUnsure = gap.cause == GapCause.FOUND_OFF
    return when {
        end == null && startIsUnsure -> stringResource(R.string.gap_some_time_after, start)
        end == null -> stringResource(R.string.gap_since, start)
        startIsUnsure -> stringResource(R.string.gap_between, start, end)
        else -> stringResource(R.string.gap_from_to, start, end)
    }
}

fun Attempt.day(): LocalDate = dayOf(time)

fun dayOf(time: Long): LocalDate = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()

@Composable
fun dayName(day: LocalDate): String = dayName(LocalResources.current, day)

fun dayName(resources: Resources, day: LocalDate, today: LocalDate = LocalDate.now()): String = when (day) {
    today -> resources.getString(R.string.today)
    today.minusDays(1) -> resources.getString(R.string.yesterday)
    else -> {
        val pattern = if (day.year == today.year) "EEEdMMMM" else "EEEdMMMMyyyy"
        val locale = Locale.getDefault()
        day.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, pattern), locale))
    }
}

@Composable
fun clock(time: Long): String = clock(LocalContext.current, time)

/** Follows the phone's 12 or 24 hour setting. */
fun clock(context: Context, time: Long): String =
    // "PM" stays on the same line as its time
    DateFormat.getTimeFormat(context).format(Date(time)).replace(' ', '\u00A0')

@Composable
fun Attempt.clock(): String = clock(time)
