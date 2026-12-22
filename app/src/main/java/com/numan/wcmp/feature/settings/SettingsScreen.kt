package com.numan.wcmp.feature.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.numan.wcmp.BuildConfig
import com.numan.wcmp.R
import com.numan.wcmp.ui.components.Choice
import com.numan.wcmp.ui.components.ConfirmDialog
import com.numan.wcmp.ui.components.InfoRow
import com.numan.wcmp.ui.components.RowDivider
import com.numan.wcmp.ui.components.ScreenEdge
import com.numan.wcmp.ui.components.ScreenTitle
import com.numan.wcmp.ui.components.SectionTitle
import com.numan.wcmp.ui.components.SwitchRow
import com.numan.wcmp.ui.components.TextDialog
import com.numan.wcmp.ui.theme.ThemeChoice

private enum class OpenDialog { DELETE_ALL, PRIVACY, LICENCES }

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onSetTakesPhotos: (Boolean) -> Unit,
    onAllowCamera: () -> Unit,
    onTakeTestPhoto: () -> Unit,
    onSetTheme: (ThemeChoice) -> Unit,
    onOpenAccessibility: () -> Unit,
    onDeleteAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    var dialog by rememberSaveable { mutableStateOf<OpenDialog?>(null) }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 32.dp)
    ) {
        ScreenTitle(stringResource(R.string.tab_settings))

        SectionTitle(stringResource(R.string.settings_photos), isFirst = true)
        if (state.canUseCamera) {
            SwitchRow(
                title = stringResource(R.string.settings_take_photos),
                subtitle = stringResource(R.string.settings_take_photos_body),
                checked = state.takesPhotos,
                onCheckedChange = onSetTakesPhotos
            )
            RowDivider()
            InfoRow(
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
                title = stringResource(R.string.settings_camera_off),
                subtitle = stringResource(R.string.settings_camera_off_body),
                onClick = onAllowCamera
            )
        }

        SectionTitle(stringResource(R.string.settings_look))
        Row(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = ScreenEdge, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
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
        InfoRow(
            title = stringResource(R.string.settings_delete_all),
            subtitle = stringResource(R.string.settings_delete_all_body),
            titleColor = MaterialTheme.colorScheme.error,
            onClick = { dialog = OpenDialog.DELETE_ALL }
        )
        RowDivider()
        InfoRow(
            title = stringResource(R.string.privacy_policy_title),
            onClick = { dialog = OpenDialog.PRIVACY }
        )
        RowDivider()
        InfoRow(
            title = stringResource(R.string.settings_accessibility),
            subtitle = stringResource(R.string.settings_accessibility_body),
            onClick = onOpenAccessibility
        )

        SectionTitle(stringResource(R.string.settings_about))
        InfoRow(
            title = stringResource(R.string.settings_version),
            subtitle = BuildConfig.VERSION_NAME
        )
        RowDivider()
        InfoRow(
            title = stringResource(R.string.settings_licences),
            onClick = { dialog = OpenDialog.LICENCES }
        )
    }

    when (dialog) {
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
        null -> Unit
    }
}
