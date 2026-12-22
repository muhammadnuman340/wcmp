package com.numan.wcmp.feature.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.numan.wcmp.R
import com.numan.wcmp.feature.activity.Attempt
import com.numan.wcmp.feature.activity.AttemptRow
import com.numan.wcmp.ui.components.AppIcon
import com.numan.wcmp.ui.components.ConfirmDialog
import com.numan.wcmp.ui.components.FilledButton
import com.numan.wcmp.ui.components.InfoRow
import com.numan.wcmp.ui.components.LineButton
import com.numan.wcmp.ui.components.RowDivider
import com.numan.wcmp.ui.components.RowIcon
import com.numan.wcmp.ui.components.ScreenEdge
import com.numan.wcmp.ui.components.SectionTitle
import com.numan.wcmp.ui.theme.wcmpColors

@Composable
fun HomeScreen(
    state: HomeUiState?,
    onTurnOn: () -> Unit,
    onTurnOff: () -> Unit,
    onAllowAccess: () -> Unit,
    onSetScreenLock: () -> Unit,
    onAllowCamera: () -> Unit,
    onChooseApps: () -> Unit,
    onOpenAttempt: (Attempt) -> Unit,
    onOpenActivity: () -> Unit,
    onAccessHelp: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    var askToTurnOff by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 32.dp)
    ) {
        Row(
            Modifier.padding(horizontal = ScreenEdge, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                painterResource(R.drawable.ic_wcmp),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier
                    .size(32.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.wcmpColors.sign)
                    .padding(4.dp)
            )
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
        }

        if (state == null) {
            Box(Modifier.height(260.dp))
            return@Column
        }

        StatusBoard(
            state = state,
            onChooseApps = onChooseApps,
            onAccessHelp = onAccessHelp.takeIf { state.status == LockStatus.NEEDS_ACCESS },
            onAction = when (state.status) {
                LockStatus.ON -> ({ askToTurnOff = true })
                LockStatus.TURNED_OFF -> onTurnOn
                LockStatus.NO_SCREEN_LOCK -> onSetScreenLock
                LockStatus.NEEDS_ACCESS -> onAllowAccess
                LockStatus.NO_APPS -> onChooseApps
            }
        )

        if (state.latest != null) {
            SectionTitle(
                if (state.newCount > 0) pluralStringResource(R.plurals.home_new, state.newCount, state.newCount)
                else stringResource(R.string.home_latest)
            )
            AttemptRow(state.latest, onClick = { onOpenAttempt(state.latest) }, showDay = true)
        }

        if (state.status == LockStatus.ON || state.latest != null) {
            WeekStrip(state.week, onOpenActivity)
        }

        Setup(state, onSetScreenLock, onAllowAccess, onChooseApps, onAllowCamera)
    }

    if (askToTurnOff) {
        ConfirmDialog(
            title = stringResource(R.string.turn_off_title),
            body = stringResource(R.string.turn_off_body),
            confirm = stringResource(R.string.turn_off),
            dismiss = stringResource(R.string.keep_on),
            onConfirm = {
                askToTurnOff = false
                onTurnOff()
            },
            onDismiss = { askToTurnOff = false }
        )
    }
}

/** The signboard. It is only ever yellow while apps are really being locked. */
@Composable
private fun StatusBoard(
    state: HomeUiState,
    onAction: () -> Unit,
    onChooseApps: () -> Unit,
    onAccessHelp: (() -> Unit)?
) {
    val isOn = state.status == LockStatus.ON
    val ground by animateColorAsState(
        if (isOn) MaterialTheme.wcmpColors.sign else MaterialTheme.colorScheme.surface,
        tween(350),
        label = "board"
    )
    val ink = if (isOn) MaterialTheme.wcmpColors.onSign else MaterialTheme.colorScheme.onSurface

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenEdge)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(ground)
            .then(
                if (isOn) Modifier
                else Modifier.border(
                    BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface),
                    MaterialTheme.shapes.extraLarge
                )
            )
            .padding(24.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Crossfade(isOn, animationSpec = tween(350), label = "lock") { locked ->
                Icon(
                    painterResource(if (locked) R.drawable.ic_lock else R.drawable.ic_lock_open),
                    contentDescription = null,
                    tint = if (locked) MaterialTheme.wcmpColors.onSign else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(36.dp)
                )
            }
            if (isOn) LineButton(stringResource(R.string.turn_off), onAction, color = ink)
        }
        Column(
            Modifier
                .padding(top = 20.dp, bottom = if (isOn) 14.dp else 24.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                stringResource(if (isOn) R.string.home_on_title else R.string.home_off_title),
                style = MaterialTheme.typography.displayMedium,
                color = ink,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                when (state.status) {
                    LockStatus.ON -> pluralStringResource(
                        R.plurals.home_on_body, state.lockedCount, state.lockedCount
                    )
                    LockStatus.TURNED_OFF -> stringResource(R.string.home_turned_off)
                    LockStatus.NO_SCREEN_LOCK -> stringResource(R.string.home_no_screen_lock)
                    LockStatus.NEEDS_ACCESS -> stringResource(R.string.home_needs_access)
                    LockStatus.NO_APPS -> stringResource(R.string.home_no_apps)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = ink
            )
        }
        if (isOn) {
            LockedApps(state.lockedApps, ink, onChooseApps)
        } else {
            FilledButton(
                stringResource(
                    when (state.status) {
                        LockStatus.TURNED_OFF -> R.string.turn_on
                        LockStatus.NO_SCREEN_LOCK -> R.string.set_screen_lock
                        LockStatus.NEEDS_ACCESS -> R.string.allow_access
                        else -> R.string.choose_apps
                    }
                ),
                onAction,
                Modifier.fillMaxWidth()
            )
            if (onAccessHelp != null) {
                LineButton(
                    stringResource(R.string.access_help),
                    onAccessHelp,
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    color = ink
                )
            }
        }
    }
}

/** The locked apps at a glance, as many as fit on one line. Opens the list to change them. */
@Composable
private fun LockedApps(packageNames: List<String>, ink: Color, onClick: () -> Unit) {
    val label = stringResource(R.string.home_change_apps)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .heightIn(min = 48.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        // Room for the arrow and a "+12" is always kept free
        val fits = ((maxWidth - 80.dp) / 46.dp).toInt().coerceAtLeast(1)
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            packageNames.take(fits).forEach { AppIcon(it, size = 38.dp) }
            if (packageNames.size > fits) {
                Text(
                    stringResource(R.string.home_more_apps, packageNames.size - fits),
                    style = MaterialTheme.typography.titleMedium,
                    color = ink,
                    modifier = Modifier.clearAndSetSemantics {}
                )
            }
            Spacer(Modifier.weight(1f))
            RowIcon(R.drawable.ic_chevron_right, tint = ink)
        }
    }
}

/** What is left to set up. Disappears once everything is done. */
@Composable
private fun Setup(
    state: HomeUiState,
    onSetScreenLock: () -> Unit,
    onAllowAccess: () -> Unit,
    onChooseApps: () -> Unit,
    onAllowCamera: () -> Unit
) {
    // While App Lock is off there is no telling whether access is allowed
    if (state.status == LockStatus.TURNED_OFF) return
    val hasAccess = state.status == LockStatus.ON || state.status == LockStatus.NO_APPS
    val isDone = state.status == LockStatus.ON && state.setup.canUseCamera
    if (isDone) return

    SectionTitle(stringResource(R.string.setup_title))
    SetupStep(stringResource(R.string.setup_screen_lock), null, state.setup.hasScreenLock, onSetScreenLock)
    RowDivider()
    if (state.setup.hasScreenLock) {
        SetupStep(stringResource(R.string.setup_access), null, hasAccess, onAllowAccess)
        RowDivider()
    }
    SetupStep(stringResource(R.string.setup_apps), null, state.lockedCount > 0, onChooseApps)
    RowDivider()
    SetupStep(
        stringResource(R.string.setup_camera),
        stringResource(R.string.setup_camera_body),
        state.setup.canUseCamera,
        onAllowCamera
    )
}

@Composable
private fun SetupStep(title: String, subtitle: String?, done: Boolean, onClick: () -> Unit) {
    val description = stringResource(if (done) R.string.done else R.string.not_done)
    InfoRow(
        title = title,
        subtitle = subtitle,
        onClick = onClick.takeUnless { done },
        titleColor = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.semantics { stateDescription = description },
        leading = {
            Box(
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .then(
                        if (done) Modifier.background(MaterialTheme.wcmpColors.sign)
                        else Modifier.border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (done) {
                    Icon(
                        painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        tint = MaterialTheme.wcmpColors.onSign,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    )
}
