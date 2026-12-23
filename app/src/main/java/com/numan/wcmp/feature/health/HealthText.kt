package com.numan.wcmp.feature.health

import android.os.Build
import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.numan.wcmp.R
import com.numan.wcmp.core.health.PhotoCheck
import com.numan.wcmp.core.health.SpecialApp
import com.numan.wcmp.feature.activity.day
import com.numan.wcmp.feature.activity.dayName
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** @param action what tapping the line does, or null when there is nothing to do. */
class HealthText(val title: String, val body: String? = null, val action: String? = null)

@DrawableRes
fun HealthTopic.icon(): Int = when (this) {
    HealthTopic.SCREEN_LOCK -> R.drawable.ic_fingerprint
    HealthTopic.ACCESS, HealthTopic.SCREEN_READERS -> R.drawable.ic_accessibility
    HealthTopic.APP_LOCK -> R.drawable.ic_lock
    HealthTopic.LOCKED_APPS -> R.drawable.ic_apps
    HealthTopic.SETTINGS_APP -> R.drawable.ic_settings
    HealthTopic.BACKGROUND -> R.drawable.ic_battery
    HealthTopic.GAPS -> R.drawable.ic_clock
    HealthTopic.CAMERA -> R.drawable.ic_camera
    HealthTopic.SAVED_PHOTOS -> R.drawable.ic_images
    HealthTopic.NOTIFICATIONS, HealthTopic.NOTIFICATION_READERS -> R.drawable.ic_bell
    HealthTopic.USB_DEBUGGING -> R.drawable.ic_usb
    HealthTopic.SECURITY_UPDATE -> R.drawable.ic_smartphone
    HealthTopic.ADMINS -> R.drawable.ic_shield_check
    HealthTopic.ADVANCED_PROTECTION -> R.drawable.ic_shield_alert
}

@Composable
fun HealthState.textOf(topic: HealthTopic): HealthText {
    val isGood = levelOf(topic) == HealthLevel.GOOD
    return when (topic) {
        HealthTopic.ADVANCED_PROTECTION -> HealthText(
            stringResource(R.string.health_advanced_protection),
            stringResource(
                if (levelOf(topic) == HealthLevel.LOOK) R.string.health_advanced_protection_blocks
                else R.string.health_advanced_protection_will_block
            ),
            stringResource(R.string.health_open_security)
        )
        HealthTopic.SCREEN_LOCK ->
            if (isGood) HealthText(stringResource(R.string.health_screen_lock))
            else HealthText(
                stringResource(R.string.health_no_screen_lock),
                stringResource(R.string.health_no_screen_lock_body),
                stringResource(R.string.set_screen_lock)
            )
        HealthTopic.ACCESS -> when {
            isGood -> HealthText(stringResource(R.string.health_access), stringResource(R.string.health_access_body))
            phone.isAccessAllowed -> HealthText(
                stringResource(R.string.health_access_stopped),
                stringResource(R.string.health_access_stopped_body),
                stringResource(R.string.health_open_accessibility)
            )
            else -> HealthText(
                stringResource(R.string.health_access_off),
                stringResource(R.string.health_access_off_body),
                stringResource(R.string.allow_access)
            )
        }
        HealthTopic.APP_LOCK ->
            if (isGood) HealthText(stringResource(R.string.health_app_lock))
            else HealthText(
                stringResource(if (isPaused) R.string.home_paused_title else R.string.health_app_lock_off),
                stringResource(R.string.health_app_lock_off_body),
                stringResource(if (isPaused) R.string.lock_now else R.string.turn_on)
            )
        HealthTopic.LOCKED_APPS ->
            if (isGood) HealthText(
                pluralStringResource(R.plurals.health_locked_apps, lockedApps.size, lockedApps.size)
            )
            else HealthText(
                stringResource(R.string.health_no_locked_apps),
                stringResource(R.string.health_no_locked_apps_body),
                stringResource(R.string.choose_apps)
            )
        HealthTopic.SETTINGS_APP ->
            if (isGood) HealthText(
                stringResource(R.string.health_settings_locked),
                stringResource(R.string.health_settings_locked_body)
            )
            else HealthText(
                stringResource(R.string.health_settings_open),
                stringResource(R.string.health_settings_open_body),
                stringResource(R.string.health_settings_open_action)
            )
        HealthTopic.BACKGROUND ->
            if (isGood) HealthText(
                stringResource(R.string.health_background),
                stringResource(R.string.health_background_body)
            )
            else HealthText(
                stringResource(R.string.health_background_restricted),
                stringResource(R.string.health_background_restricted_body),
                stringResource(R.string.open_app_info)
            )
        HealthTopic.GAPS -> gapText()
        HealthTopic.CAMERA -> when {
            isGood -> HealthText(stringResource(R.string.health_camera))
            takesPhotos -> HealthText(
                stringResource(R.string.health_camera_blocked),
                stringResource(R.string.health_camera_blocked_body),
                stringResource(R.string.settings_camera_off)
            )
            else -> HealthText(
                stringResource(R.string.health_camera_off),
                stringResource(R.string.health_camera_off_body),
                stringResource(R.string.health_in_settings)
            )
        }
        HealthTopic.SAVED_PHOTOS -> photoText()
        HealthTopic.NOTIFICATIONS -> when {
            isGood -> HealthText(stringResource(R.string.health_notifications))
            wantsNotifications -> HealthText(
                stringResource(R.string.health_notifications_blocked),
                stringResource(R.string.health_notifications_blocked_body),
                stringResource(R.string.health_notifications_allow)
            )
            else -> HealthText(
                stringResource(R.string.health_notifications_off),
                stringResource(R.string.health_notifications_off_body),
                stringResource(R.string.health_in_settings)
            )
        }
        HealthTopic.USB_DEBUGGING -> when {
            isGood -> HealthText(stringResource(R.string.health_usb))
            phone.showsDeveloperOptions -> HealthText(
                stringResource(R.string.health_usb_on),
                stringResource(R.string.health_usb_on_body),
                stringResource(R.string.health_usb_action)
            )
            else -> HealthText(
                stringResource(R.string.health_usb_on),
                stringResource(R.string.health_usb_hidden_body),
                stringResource(R.string.health_open_about_phone)
            )
        }
        HealthTopic.SECURITY_UPDATE -> updateText(isGood)
        HealthTopic.SCREEN_READERS ->
            if (isGood) HealthText(
                stringResource(R.string.health_no_screen_readers),
                stringResource(R.string.health_no_screen_readers_body)
            )
            else HealthText(
                stringResource(R.string.health_screen_readers),
                phone.screenReaders?.let { names(it) } ?: stringResource(R.string.health_not_told),
                stringResource(R.string.health_open_accessibility)
            )
        HealthTopic.NOTIFICATION_READERS ->
            if (isGood) HealthText(stringResource(R.string.health_no_notification_readers))
            else HealthText(
                stringResource(R.string.health_notification_readers),
                phone.notificationReaders?.let { names(it) } ?: stringResource(R.string.health_not_told),
                stringResource(R.string.health_open_notification_access)
            )
        HealthTopic.ADMINS ->
            if (isGood) HealthText(stringResource(R.string.health_no_admins))
            else HealthText(
                stringResource(R.string.health_admins),
                phone.admins?.let { stringResource(R.string.health_admins_body, names(it)) }
                    ?: stringResource(R.string.health_not_told),
                stringResource(R.string.health_open_security)
            )
    }
}

@Composable
private fun HealthState.gapText(): HealthText {
    val latest = gaps.firstOrNull() ?: return HealthText(
        pluralStringResource(R.plurals.health_no_gaps, gapDays, gapDays),
        stringResource(R.string.health_no_gaps_body)
    )
    return HealthText(
        pluralStringResource(R.plurals.health_gaps, gaps.size, gaps.size, gapDays),
        if (latest.gap?.endedAt == null) stringResource(R.string.health_gap_open)
        else stringResource(R.string.health_gap_latest, dayName(latest.day())),
        stringResource(R.string.health_gaps_action)
    )
}

@Composable
private fun HealthState.photoText(): HealthText {
    val saved = pluralStringResource(R.plurals.health_photos, photos.size, photos.size)
    val check = photoCheck
    return when {
        check is PhotoCheck.Running ->
            HealthText(saved, stringResource(R.string.health_photos_checking, check.done + 1, check.total))
        check is PhotoCheck.Done && brokenPhotos.isNotEmpty() -> HealthText(
            pluralStringResource(R.plurals.health_photos_broken, brokenPhotos.size, brokenPhotos.size),
            pluralStringResource(R.plurals.health_photos_broken_body, check.checked.size, check.checked.size),
            stringResource(R.string.health_photos_check_again)
        )
        hasCheckedAllPhotos -> HealthText(
            pluralStringResource(R.plurals.health_photos_open, photos.size, photos.size),
            stringResource(R.string.health_photos_open_body),
            stringResource(R.string.health_photos_check_again)
        )
        else ->
            HealthText(saved, stringResource(R.string.health_photos_body), stringResource(R.string.health_photos_check))
    }
}

@Composable
private fun HealthState.updateText(isGood: Boolean): HealthText {
    // Without a date the line isn't shown at all
    val date = phone.securityUpdate ?: return HealthText("")
    val title = stringResource(R.string.health_update, wholeDate(date))
    val android = stringResource(R.string.health_android, Build.VERSION.RELEASE)
    if (isGood) return HealthText(title, android)
    val months = ChronoUnit.MONTHS.between(date, today).toInt()
    return HealthText(
        title,
        android + " " + pluralStringResource(R.plurals.health_update_old, months, months),
        stringResource(R.string.health_open_about_phone)
    )
}

private fun wholeDate(date: LocalDate): String {
    val locale = Locale.getDefault()
    return date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "dMMMMyyyy"), locale))
}

@Composable
private fun names(apps: List<SpecialApp>): String {
    val (builtIn, added) = apps.partition { it.isBuiltIn }
    val addedNames = added.joinToString { it.name }
    val builtInNames = builtIn.joinToString { it.name }
    return when {
        builtIn.isEmpty() -> addedNames
        added.isEmpty() -> stringResource(R.string.health_only_built_in, builtInNames)
        else -> stringResource(R.string.health_also_built_in, addedNames, builtInNames)
    }
}
