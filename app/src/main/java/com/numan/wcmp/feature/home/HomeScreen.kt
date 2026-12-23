package com.numan.wcmp.feature.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.numan.wcmp.R
import com.numan.wcmp.domain.protection.LockPause
import com.numan.wcmp.feature.activity.Attempt
import com.numan.wcmp.feature.activity.AttemptRow
import com.numan.wcmp.feature.activity.clock
import com.numan.wcmp.feature.health.HealthRow
import com.numan.wcmp.feature.watch.WatchCard
import com.numan.wcmp.ui.art.Shield
import com.numan.wcmp.ui.art.Wordmark
import com.numan.wcmp.ui.components.CardGroup
import com.numan.wcmp.ui.components.ChoiceDialog
import com.numan.wcmp.ui.components.ConfirmDialog
import com.numan.wcmp.ui.components.FilledButton
import com.numan.wcmp.ui.components.IconTile
import com.numan.wcmp.ui.components.InfoRow
import com.numan.wcmp.ui.components.LineButton
import com.numan.wcmp.ui.components.NeonFill
import com.numan.wcmp.ui.components.RowDivider
import com.numan.wcmp.ui.components.ScreenEdge
import com.numan.wcmp.ui.components.SectionTitle
import com.numan.wcmp.ui.theme.Neon
import com.numan.wcmp.ui.theme.NeonInk
import com.numan.wcmp.ui.theme.balanced
import com.numan.wcmp.ui.theme.wcmpColors

@Composable
fun HomeScreen(
    state: HomeUiState?,
    onTurnOn: () -> Unit,
    onTurnOff: () -> Unit,
    onPause: (LockPause.Length) -> Unit,
    onEndPause: () -> Unit,
    onAllowAccess: () -> Unit,
    onSetScreenLock: () -> Unit,
    onAllowCamera: () -> Unit,
    onChooseApps: () -> Unit,
    onOpenAttempt: (Attempt) -> Unit,
    onOpenActivity: () -> Unit,
    /** The last seven days as a report. */
    onOpenWeek: () -> Unit,
    onOpenPhotos: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHealth: () -> Unit,
    onSearch: () -> Unit,
    onStartWatching: () -> Unit,
    onStopWatching: () -> Unit,
    onOpenReport: () -> Unit,
    onAccessHelp: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    var askToTurnOff by rememberSaveable { mutableStateOf(false) }
    var askToPause by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 32.dp)
    ) {
        Row(
            Modifier.padding(start = ScreenEdge, end = ScreenEdge - 8.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Shield(Modifier.width(44.dp))
            Wordmark(22.dp, onDark = MaterialTheme.colorScheme.background.luminance() < 0.5f)
            Spacer(Modifier.weight(1f))
            // Before anything has happened there is nothing to find
            if (state?.latest != null) {
                IconButton(onClick = onSearch) {
                    Icon(painterResource(R.drawable.ic_search), stringResource(R.string.search_open))
                }
            }
        }

        if (state == null) {
            Box(Modifier.height(260.dp))
            return@Column
        }

        StatusPanel(
            state = state,
            onAccessHelp = onAccessHelp.takeIf { state.status == LockStatus.NEEDS_ACCESS },
            onAction = when (state.status) {
                LockStatus.ON -> ({ askToTurnOff = true })
                LockStatus.PAUSED -> onEndPause
                LockStatus.TURNED_OFF -> onTurnOn
                LockStatus.NO_SCREEN_LOCK -> onSetScreenLock
                LockStatus.NEEDS_ACCESS -> onAllowAccess
                LockStatus.NO_APPS -> onChooseApps
            },
            onPause = { askToPause = true }
        )

        if (state.canWatch || state.watch != null) {
            WatchCard(
                report = state.watch,
                canSee = state.canWatch,
                onStart = onStartWatching,
                onStop = onStopWatching,
                onOpenReport = onOpenReport,
                onAllowAccess = onAllowAccess.takeIf { state.status != LockStatus.NEEDS_ACCESS }
            )
        }

        val hasStarted = state.status.isSetUp || state.latest != null
        if (hasStarted) {
            Tiles(
                state,
                onOpenApps = onChooseApps,
                onOpenActivity = onOpenActivity,
                onOpenPhotos = onOpenPhotos,
                onCamera = if (state.setup.canUseCamera) onOpenSettings else onAllowCamera
            )
        }

        if (state.latest != null) {
            SectionTitle(
                if (state.newCount > 0) pluralStringResource(R.plurals.home_new, state.newCount, state.newCount)
                else stringResource(R.string.home_latest)
            )
            CardGroup { AttemptRow(state.latest, onClick = { onOpenAttempt(state.latest) }, showDay = true) }
        }

        if (hasStarted) {
            val hasTries = state.week.any { it.count > 0 }
            WeekStrip(state.week, state.usualTries, if (hasTries) onOpenWeek else onOpenActivity)
        }

        Setup(state, onSetScreenLock, onAllowAccess, onChooseApps, onAllowCamera)

        // On a new phone, setting up comes first
        if (hasStarted) {
            CardGroup(Modifier.padding(top = 28.dp)) { HealthRow(onOpenHealth) }
        }
    }

    if (askToPause) {
        ChoiceDialog<LockPause.Length?>(
            title = stringResource(R.string.pause_title),
            body = stringResource(R.string.pause_body),
            options = LockPause.Length.entries.map { it to stringResource(it.label()) },
            selected = null,
            onChoose = {
                askToPause = false
                it?.let(onPause)
            },
            onDismiss = { askToPause = false }
        )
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

private fun LockPause.Length.label(): Int = when (this) {
    LockPause.Length.UNTIL_SCREEN_OFF -> R.string.pause_until_screen_off
    LockPause.Length.QUARTER_HOUR -> R.string.pause_quarter_hour
    LockPause.Length.HOUR -> R.string.pause_hour
}

/** Whether apps are being locked right now. The shield only lights up while they really are. */
@Composable
private fun StatusPanel(state: HomeUiState, onAction: () -> Unit, onPause: () -> Unit, onAccessHelp: (() -> Unit)?) {
    val colors = MaterialTheme.wcmpColors
    val isOn = state.status == LockStatus.ON
    val line by animateColorAsState(
        if (isOn) Neon.copy(alpha = 0.7f) else Color(0xFF3A4A40),
        tween(500),
        label = "line"
    )
    val shape = MaterialTheme.shapes.extraLarge

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenEdge)
            .clip(shape)
            .background(colors.panel)
            .border(1.5.dp, line, shape)
            .padding(horizontal = 20.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Shield(Modifier.width(158.dp), isOn = isOn)
        Column(
            Modifier
                .padding(top = 6.dp, bottom = 16.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                stringResource(
                    when {
                        isOn -> R.string.home_on_title
                        state.status == LockStatus.PAUSED -> R.string.home_paused_title
                        else -> R.string.home_off_title
                    }
                ),
                style = MaterialTheme.typography.headlineMedium.balanced,
                color = colors.onPanel,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                when (state.status) {
                    LockStatus.ON -> pluralStringResource(
                        R.plurals.home_on_body, state.lockedCount, state.lockedCount
                    )
                    LockStatus.PAUSED -> state.pause?.until
                        ?.let { stringResource(R.string.home_paused_until, clock(it)) }
                        ?: stringResource(R.string.home_paused_until_screen_off)
                    LockStatus.TURNED_OFF -> stringResource(R.string.home_turned_off)
                    LockStatus.NO_SCREEN_LOCK -> stringResource(R.string.home_no_screen_lock)
                    LockStatus.NEEDS_ACCESS -> stringResource(R.string.home_needs_access)
                    LockStatus.NO_APPS -> stringResource(R.string.home_no_apps)
                },
                style = MaterialTheme.typography.bodyMedium.balanced,
                color = colors.onPanelQuiet,
                textAlign = TextAlign.Center
            )
        }
        if (isOn) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LineButton(
                    stringResource(R.string.pause), onPause, color = colors.onPanel, line = colors.onPanelQuiet
                )
                LineButton(
                    stringResource(R.string.turn_off), onAction, color = colors.onPanel, line = colors.onPanelQuiet
                )
            }
        } else {
            FilledButton(
                stringResource(
                    when (state.status) {
                        LockStatus.PAUSED -> R.string.lock_now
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
                    color = colors.onPanel,
                    line = colors.onPanelQuiet
                )
            }
        }
    }
}

/** Four facts, each opening the place it comes from. */
@Composable
private fun Tiles(
    state: HomeUiState,
    onOpenApps: () -> Unit,
    onOpenActivity: () -> Unit,
    onOpenPhotos: () -> Unit,
    onCamera: () -> Unit
) {
    val colors = MaterialTheme.wcmpColors
    val tiles = listOf<@Composable (Modifier) -> Unit>(
        { Tile(R.drawable.ic_lock, colors.good, state.lockedCount.toString(), stringResource(R.string.tile_apps), onOpenApps, it) },
        { Tile(R.drawable.ic_user_x, colors.warning, state.newCount.toString(), stringResource(R.string.tile_new), onOpenActivity, it) },
        { Tile(R.drawable.ic_images, colors.info, state.photoCount.toString(), stringResource(R.string.tile_photos), onOpenPhotos, it) },
        {
            val takesPhotos = state.takesPhotos && state.setup.canUseCamera
            Tile(
                R.drawable.ic_camera, colors.other,
                stringResource(if (takesPhotos) R.string.on else R.string.off),
                stringResource(R.string.tile_camera), onCamera, it
            )
        }
    )
    // Two side by side, unless the text is too large for that
    val perRow = if (LocalDensity.current.fontScale > 1.4f) 1 else 2
    Column(
        Modifier.padding(start = ScreenEdge, end = ScreenEdge, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        tiles.chunked(perRow).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }
}

@Composable
private fun Tile(icon: Int, tint: Color, value: String, label: String, onClick: () -> Unit, modifier: Modifier) {
    val shape = MaterialTheme.shapes.large
    Row(
        modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        IconTile(icon, size = 36.dp, tint = tint)
        Column {
            Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
    val hasAccess = state.status.isSetUp || state.status == LockStatus.NO_APPS
    val isDone = state.status.isSetUp && state.setup.canUseCamera
    if (isDone) return

    SectionTitle(stringResource(R.string.setup_title))
    CardGroup {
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
                        if (done) Modifier.background(NeonFill)
                        else Modifier.border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (done) {
                    Icon(
                        painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        tint = NeonInk,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    )
}
