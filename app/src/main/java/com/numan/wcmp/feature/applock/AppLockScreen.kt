package com.numan.wcmp.feature.applock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.numan.wcmp.R
import com.numan.wcmp.ui.art.Backdrop
import com.numan.wcmp.ui.art.Shield
import com.numan.wcmp.ui.art.Wordmark
import com.numan.wcmp.ui.components.AppIcon
import com.numan.wcmp.ui.components.FilledButton
import com.numan.wcmp.ui.components.LineButton
import com.numan.wcmp.ui.components.RowIcon
import com.numan.wcmp.ui.theme.Ground
import com.numan.wcmp.ui.theme.balanced

enum class LockPrompt {
    /** Waiting for the owner. */
    WAITING,

    /** The last try did not match. */
    NO_MATCH,

    /** The phone could not run the check. */
    PROBLEM,

    /** The phone has no PIN, pattern, fingerprint or face to check against. */
    NO_SCREEN_LOCK,

    /** Someone gave up. The screen stays a moment longer for the camera, and then goes away by itself. */
    LEAVING
}

/** Covers a locked app, and WCMP itself, until the owner has unlocked it. */
@Composable
fun AppLockScreen(
    appName: String,
    prompt: LockPrompt,
    onUnlock: () -> Unit,
    onLeave: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    /** The app behind this screen. Null when WCMP itself is locked. */
    packageName: String? = null,
    isTakingPhoto: Boolean = false
) {
    val isWcmp = packageName == null
    Backdrop(modifier, showHorizon = isWcmp) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
            contentAlignment = Alignment.Center
        ) {
            val isLow = maxHeight < 480.dp && maxWidth > maxHeight
            // Large text needs the room more than the shield does
            val shieldWidth = when {
                isLow -> 190.dp
                LocalDensity.current.fontScale > 1.3f || maxHeight < 640.dp -> 150.dp
                else -> 252.dp
            }
            if (isLow) {
                Row(
                    Modifier
                        .widthIn(max = 760.dp)
                        .padding(horizontal = 28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp)
                ) {
                    Picture(packageName, shieldWidth)
                    Column(
                        Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        Words(appName, prompt, isTakingPhoto)
                        Actions(prompt, onUnlock, onLeave, onOpenSettings)
                    }
                }
            } else {
                Column(
                    Modifier
                        .widthIn(max = 480.dp)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 28.dp)
                        .padding(top = if (maxHeight < 640.dp) 20.dp else 56.dp, bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(22.dp)
                    ) {
                        Picture(packageName, shieldWidth)
                        if (isWcmp) Name()
                        Words(appName, prompt, isTakingPhoto)
                    }
                    Box(Modifier.padding(top = 28.dp)) { Actions(prompt, onUnlock, onLeave, onOpenSettings) }
                }
            }
        }
    }
}

/** The shield, holding the icon of the app it is guarding. */
@Composable
private fun Picture(packageName: String?, width: Dp) {
    Box {
        Shield(Modifier.width(width), drawsIn = packageName == null, showsLock = packageName == null)
        if (packageName != null) {
            AppIcon(
                packageName,
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = width * 0.29f),
                size = width * 0.24f,
                showStandIn = false
            )
        }
    }
}

@Composable
private fun Name() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Wordmark(46.dp)
        Text(
            stringResource(R.string.full_name),
            style = MaterialTheme.typography.titleLarge.balanced,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Text(
            stringResource(R.string.slogan),
            style = MaterialTheme.typography.titleMedium.balanced,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun Words(appName: String, prompt: LockPrompt, isTakingPhoto: Boolean) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            stringResource(R.string.lock_title, appName),
            style = MaterialTheme.typography.headlineMedium.balanced,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            stringResource(
                when (prompt) {
                    LockPrompt.WAITING -> R.string.lock_waiting
                    LockPrompt.NO_MATCH -> R.string.lock_no_match
                    LockPrompt.PROBLEM -> R.string.lock_problem
                    LockPrompt.NO_SCREEN_LOCK -> R.string.lock_no_screen_lock
                    LockPrompt.LEAVING -> R.string.lock_leaving
                }
            ),
            style = MaterialTheme.typography.bodyLarge.balanced,
            color = if (prompt == LockPrompt.NO_MATCH) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
        )
        if (isTakingPhoto) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RowIcon(R.drawable.ic_camera, tint = MaterialTheme.colorScheme.primary)
                Text(
                    stringResource(R.string.lock_taking_photo),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun Actions(prompt: LockPrompt, onUnlock: () -> Unit, onLeave: () -> Unit, onOpenSettings: () -> Unit) {
    if (prompt == LockPrompt.LEAVING) return
    val needsScreenLock = prompt == LockPrompt.NO_SCREEN_LOCK
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FilledButton(
            text = stringResource(if (needsScreenLock) R.string.set_screen_lock else R.string.unlock),
            onClick = if (needsScreenLock) onOpenSettings else onUnlock,
            modifier = Modifier.fillMaxWidth()
        )
        LineButton(
            text = stringResource(R.string.go_back),
            onClick = onLeave,
            line = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .fillMaxWidth()
                // Keeps the words readable where the horizon runs behind them
                .background(Ground.copy(alpha = 0.72f), CircleShape)
        )
    }
}
