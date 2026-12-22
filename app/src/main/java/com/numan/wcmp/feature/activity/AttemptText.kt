package com.numan.wcmp.feature.activity

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.numan.wcmp.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

@Composable
fun Attempt.title(): String {
    val app = appName ?: packageName ?: stringResource(R.string.a_locked_app)
    return when (kind) {
        Attempt.Kind.FAILED -> stringResource(R.string.attempt_failed, app)
        Attempt.Kind.LEFT -> stringResource(R.string.attempt_left, app)
        Attempt.Kind.UNLOCKED -> stringResource(R.string.attempt_unlocked, app)
        Attempt.Kind.NOT_CHECKED -> stringResource(R.string.attempt_not_checked, app)
        Attempt.Kind.TEST_PHOTO -> stringResource(R.string.attempt_test_photo)
    }
}

fun Attempt.day(): LocalDate = dayOf(time)

fun dayOf(time: Long): LocalDate = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()

@Composable
fun dayName(day: LocalDate, today: LocalDate = LocalDate.now()): String = when (day) {
    today -> stringResource(R.string.today)
    today.minusDays(1) -> stringResource(R.string.yesterday)
    else -> {
        val pattern = if (day.year == today.year) "EEEdMMMM" else "EEEdMMMMyyyy"
        val locale = Locale.getDefault()
        day.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, pattern), locale))
    }
}

/** Follows the phone's 12 or 24 hour setting. */
@Composable
fun clock(time: Long): String =
    // "PM" stays on the same line as its time
    DateFormat.getTimeFormat(LocalContext.current).format(Date(time)).replace(' ', '\u00A0')

@Composable
fun Attempt.clock(): String = clock(time)
