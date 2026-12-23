package com.numan.wcmp.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.numan.wcmp.BuildConfig
import com.numan.wcmp.R
import com.numan.wcmp.domain.protection.RelockDelay
import com.numan.wcmp.feature.health.HealthRow
import com.numan.wcmp.ui.art.Shield
import com.numan.wcmp.ui.art.Wordmark
import com.numan.wcmp.ui.components.CardEdge
import com.numan.wcmp.ui.components.CardGroup
import com.numan.wcmp.ui.components.Choice
import com.numan.wcmp.ui.components.ChoiceDialog
import com.numan.wcmp.ui.components.ConfirmDialog
import com.numan.wcmp.ui.components.IconTile
import com.numan.wcmp.ui.components.InfoRow
import com.numan.wcmp.ui.components.RowDivider
import com.numan.wcmp.ui.components.ScreenEdge
import com.numan.wcmp.ui.components.ScreenTitle
import com.numan.wcmp.ui.components.SectionTitle
import com.numan.wcmp.ui.components.SwitchRow
import com.numan.wcmp.ui.components.TextDialog
import com.numan.wcmp.ui.theme.ThemeChoice
import com.numan.wcmp.ui.theme.balanced
import com.numan.wcmp.ui.theme.wcmpColors

private enum class OpenDialog { RELOCK, PHOTO_AFTER, KEEP, DELETE_ALL, PRIVACY, LICENCES, PROBLEMS }

private val PhotoAfterOptions = listOf(1, 2, 3, 5)

/** 0 is for ever. */
private val KeepOptions = listOf(0, 90, 30)

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onOpenHealth: () -> Unit,
    onSetTakesPhotos: (Boolean) -> Unit,
    onSetPhotoAfter: (Int) -> Unit,
    onAllowCamera: () -> Unit,
    onTakeTestPhoto: () -> Unit,
    onSetTheme: (ThemeChoice) -> Unit,
    onSetRelockDelay: (RelockDelay) -> Unit,
    onSetKeepDays: (Int) -> Unit,
    /** Null on phones where an app cannot offer its quick settings button. */
    onAddTile: (() -> Unit)?,
    onSetNotifiesTries: (Boolean) -> Unit,
    onSetNotifiesProtection: (Boolean) -> Unit,
    onSetNotifiesNewApps: (Boolean) -> Unit,
    onSetHearsPhoneLock: (Boolean) -> Unit,
    onAllowNotifications: () -> Unit,
    onCopyProblems: (String) -> Unit,
    onOpenAccessibility: () -> Unit,
    onDeleteAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.wcmpColors
    var dialog by rememberSaveable { mutableStateOf<OpenDialog?>(null) }
    var shorterKeepDays by rememberSaveable { mutableStateOf<Int?>(null) }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 32.dp)
    ) {
        ScreenTitle(stringResource(R.string.tab_settings))
        CardGroup { HealthRow(onOpenHealth) }

        SectionTitle(stringResource(R.string.settings_lock))
        CardGroup {
            InfoRow(
                leading = { IconTile(R.drawable.ic_lock, size = 40.dp, tint = colors.good) },
                title = stringResource(R.string.settings_relock),
                subtitle = stringResource(state.relockDelay.label()),
                onClick = { dialog = OpenDialog.RELOCK }
            )
            if (onAddTile != null) {
                RowDivider()
                InfoRow(
                    leading = { IconTile(R.drawable.ic_eye, size = 40.dp, tint = colors.info) },
                    title = stringResource(R.string.settings_tile),
                    subtitle = stringResource(R.string.settings_tile_body),
                    onClick = onAddTile
                )
            }
        }

        if (state.hearsPhoneLock != null) {
            SectionTitle(stringResource(R.string.settings_phone_lock))
            CardGroup {
                SwitchRow(
                    leading = { IconTile(R.drawable.ic_smartphone, size = 40.dp, tint = colors.bad) },
                    title = stringResource(R.string.settings_wrong_tries),
                    subtitle = stringResource(R.string.settings_wrong_tries_body),
                    checked = state.hearsPhoneLock,
                    onCheckedChange = onSetHearsPhoneLock
                )
            }
        }

        SectionTitle(stringResource(R.string.settings_photos))
        CardGroup {
            if (state.canUseCamera) {
                SwitchRow(
                    leading = { IconTile(R.drawable.ic_camera, size = 40.dp, tint = colors.good) },
                    title = stringResource(R.string.settings_take_photos),
                    subtitle = stringResource(R.string.settings_take_photos_body),
                    checked = state.takesPhotos,
                    onCheckedChange = onSetTakesPhotos
                )
                RowDivider()
                if (state.takesPhotos) {
                    InfoRow(
                        leading = { IconTile(R.drawable.ic_user_x, size = 40.dp, tint = colors.warning) },
                        title = stringResource(R.string.settings_photo_after),
                        subtitle = wrongTries(state.photoAfter),
                        onClick = { dialog = OpenDialog.PHOTO_AFTER }
                    )
                    RowDivider()
                }
                InfoRow(
                    leading = { IconTile(R.drawable.ic_person, size = 40.dp, tint = colors.info) },
                    title = stringResource(R.string.settings_test_photo),
                    subtitle = stringResource(
                        when (state.testPhoto) {
                            TestPhoto.NONE -> R.string.settings_test_photo_body
                            TestPhoto.TAKING -> R.string.settings_test_photo_taking
                            TestPhoto.SAVED -> R.string.settings_test_photo_saved
                            TestPhoto.FAILED -> R.string.settings_test_photo_failed
                        }
                    ),
                    onClick = onTakeTestPhoto,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            } else {
                InfoRow(
                    leading = { IconTile(R.drawable.ic_camera, size = 40.dp, tint = colors.warning) },
                    title = stringResource(R.string.settings_camera_off),
                    subtitle = stringResource(R.string.settings_camera_off_body),
                    onClick = onAllowCamera
                )
            }
        }

        SectionTitle(stringResource(R.string.settings_notifications))
        CardGroup {
            SwitchRow(
                leading = { IconTile(R.drawable.ic_person, size = 40.dp, tint = colors.info) },
                title = stringResource(R.string.notify_tries),
                subtitle = stringResource(R.string.notify_tries_body),
                checked = state.notifiesTries,
                onCheckedChange = onSetNotifiesTries
            )
            RowDivider()
            SwitchRow(
                leading = { IconTile(R.drawable.ic_lock_open, size = 40.dp, tint = colors.warning) },
                title = stringResource(R.string.notify_protection),
                subtitle = stringResource(R.string.notify_protection_body),
                checked = state.notifiesProtection,
                onCheckedChange = onSetNotifiesProtection
            )
            RowDivider()
            SwitchRow(
                leading = { IconTile(R.drawable.ic_app_new, size = 40.dp, tint = colors.good) },
                title = stringResource(R.string.notify_new_apps),
                subtitle = stringResource(R.string.notify_new_apps_body),
                checked = state.notifiesNewApps,
                onCheckedChange = onSetNotifiesNewApps
            )
            if (state.isNotifyingBlocked) {
                RowDivider()
                InfoRow(
                    leading = { IconTile(R.drawable.ic_info, size = 40.dp, tint = colors.bad) },
                    title = stringResource(R.string.notify_blocked),
                    subtitle = stringResource(R.string.notify_blocked_body),
                    onClick = onAllowNotifications,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }

        SectionTitle(stringResource(R.string.settings_look))
        FlowRow(
            Modifier.padding(horizontal = ScreenEdge, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ThemeChoice.entries.forEach { choice ->
                Choice(
                    text = stringResource(
                        when (choice) {
                            ThemeChoice.SYSTEM -> R.string.theme_system
                            ThemeChoice.LIGHT -> R.string.theme_light
                            ThemeChoice.DARK -> R.string.theme_dark
                        }
                    ),
                    selected = state.theme == choice,
                    onClick = { onSetTheme(choice) }
                )
            }
        }

        SectionTitle(stringResource(R.string.settings_your_data))
        CardGroup {
            InfoRow(
                leading = { IconTile(R.drawable.ic_clock, size = 40.dp, tint = colors.warning) },
                title = stringResource(R.string.settings_keep),
                subtitle = keepText(state.keepDays),
                onClick = { dialog = OpenDialog.KEEP }
            )
            RowDivider()
            InfoRow(
                leading = { IconTile(R.drawable.ic_trash, size = 40.dp, tint = colors.bad) },
                    title = stringResource(R.string.settings_delete_all),
                subtitle = stringResource(R.string.settings_delete_all_body),
                titleColor = MaterialTheme.colorScheme.error,
                onClick = { dialog = OpenDialog.DELETE_ALL }
            )
            RowDivider()
            InfoRow(
                leading = { IconTile(R.drawable.ic_file_text, size = 40.dp, tint = colors.info) },
                    title = stringResource(R.string.privacy_policy_title),
                onClick = { dialog = OpenDialog.PRIVACY }
            )
            RowDivider()
            InfoRow(
                leading = { IconTile(R.drawable.ic_accessibility, size = 40.dp, tint = colors.other) },
                    title = stringResource(R.string.settings_accessibility),
                subtitle = stringResource(R.string.settings_accessibility_body),
                onClick = onOpenAccessibility
            )
        }

        SectionTitle(stringResource(R.string.settings_about))
        CardGroup {
            About()
            RowDivider()
            InfoRow(
                leading = { IconTile(R.drawable.ic_info, size = 40.dp, tint = colors.info) },
                    title = stringResource(R.string.settings_version),
                subtitle = BuildConfig.VERSION_NAME
            )
            RowDivider()
            InfoRow(
                leading = { IconTile(R.drawable.ic_licence, size = 40.dp, tint = colors.other) },
                    title = stringResource(R.string.settings_licences),
                onClick = { dialog = OpenDialog.LICENCES }
            )
            if (state.problems.isNotEmpty()) {
                RowDivider()
                InfoRow(
                    leading = { IconTile(R.drawable.ic_info, size = 40.dp, tint = colors.warning) },
                    title = stringResource(R.string.settings_problems),
                    subtitle = pluralStringResource(
                        R.plurals.settings_problems_body, state.problems.size, state.problems.size
                    ),
                    onClick = { dialog = OpenDialog.PROBLEMS }
                )
            }
        }
    }

    shorterKeepDays?.let { days ->
        ConfirmDialog(
            title = stringResource(R.string.keep_confirm_title),
            body = stringResource(R.string.keep_confirm_body, days),
            confirm = stringResource(R.string.keep_confirm),
            onConfirm = {
                shorterKeepDays = null
                onSetKeepDays(days)
            },
            onDismiss = { shorterKeepDays = null }
        )
    }
    when (dialog) {
        OpenDialog.RELOCK -> ChoiceDialog(
            title = stringResource(R.string.settings_relock),
            body = stringResource(R.string.relock_body),
            options = RelockDelay.entries.map { it to stringResource(it.label()) },
            selected = state.relockDelay,
            onChoose = {
                dialog = null
                onSetRelockDelay(it)
            },
            onDismiss = { dialog = null }
        )
        OpenDialog.PHOTO_AFTER -> ChoiceDialog(
            title = stringResource(R.string.photo_after_title),
            body = stringResource(R.string.photo_after_body),
            options = PhotoAfterOptions.map { it to wrongTries(it) },
            selected = state.photoAfter,
            onChoose = {
                dialog = null
                onSetPhotoAfter(it)
            },
            onDismiss = { dialog = null }
        )
        OpenDialog.KEEP -> ChoiceDialog(
            title = stringResource(R.string.settings_keep),
            body = stringResource(R.string.keep_body),
            options = KeepOptions.map { it to keepText(it) },
            selected = state.keepDays,
            onChoose = { days ->
                dialog = null
                // Keeping less deletes something, so that is asked about first
                val deletesMore = days != 0 && (state.keepDays == 0 || days < state.keepDays)
                if (deletesMore) shorterKeepDays = days else onSetKeepDays(days)
            },
            onDismiss = { dialog = null }
        )
        OpenDialog.DELETE_ALL -> ConfirmDialog(
            title = stringResource(R.string.delete_all_title),
            body = stringResource(R.string.delete_all_body),
            confirm = stringResource(R.string.delete_all_confirm),
            onConfirm = {
                dialog = null
                onDeleteAll()
            },
            onDismiss = { dialog = null }
        )
        OpenDialog.PRIVACY -> TextDialog(
            title = stringResource(R.string.privacy_policy_title),
            body = stringResource(R.string.privacy_policy_body),
            onDismiss = { dialog = null }
        )
        OpenDialog.LICENCES -> {
            val resources = LocalContext.current.resources
            val text = remember {
                resources.openRawResource(R.raw.licences).bufferedReader().use { it.readText() }
            }
            TextDialog(stringResource(R.string.settings_licences), text, onDismiss = { dialog = null })
        }
        OpenDialog.PROBLEMS -> {
            val report = remember(state.problems) { problemReport(state.problems) }
            ConfirmDialog(
                title = stringResource(R.string.settings_problems),
                body = stringResource(R.string.problems_body) + "\n\n" + report,
                confirm = stringResource(R.string.copy),
                dismiss = stringResource(R.string.close),
                confirmColor = MaterialTheme.colorScheme.primary,
                onConfirm = {
                    dialog = null
                    onCopyProblems(report)
                },
                onDismiss = { dialog = null }
            )
        }
        null -> Unit
    }
}

private fun RelockDelay.label(): Int = when (this) {
    RelockDelay.RIGHT_AWAY -> R.string.relock_right_away
    RelockDelay.ONE_MINUTE -> R.string.relock_one_minute
    RelockDelay.FIVE_MINUTES -> R.string.relock_five_minutes
}

@Composable
private fun wrongTries(count: Int): String = pluralStringResource(R.plurals.wrong_tries, count, count)

@Composable
private fun keepText(days: Int): String =
    if (days == 0) stringResource(R.string.keep_forever) else stringResource(R.string.keep_days, days)

@Composable
private fun About() {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = CardEdge, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Shield(Modifier.width(120.dp))
        Wordmark(28.dp, onDark = MaterialTheme.colorScheme.background.luminance() < 0.5f)
        Text(stringResource(R.string.full_name), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.about_private),
            style = MaterialTheme.typography.bodyMedium.balanced,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Text(
            stringResource(R.string.about_maker),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
