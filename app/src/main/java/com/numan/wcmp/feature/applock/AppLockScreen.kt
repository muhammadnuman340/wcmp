package com.numan.wcmp.feature.applock

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.numan.wcmp.R
import com.numan.wcmp.ui.components.AppIcon
import com.numan.wcmp.ui.components.FilledButton
import com.numan.wcmp.ui.components.LineButton
import com.numan.wcmp.ui.components.MaxContentWidth
import com.numan.wcmp.ui.theme.SignInk
import com.numan.wcmp.ui.theme.wcmpColors

enum class LockPrompt {
    /** Waiting for the owner. */
    WAITING,

    /** The last try did not match. */
    NO_MATCH,

    /** The phone could not run the check. */
    PROBLEM,

    /** The phone has no PIN, pattern, fingerprint or face to check against. */
    NO_SCREEN_LOCK
}

/** The full-screen signboard shown over a locked app, and over WCMP itself. */
@Composable
fun AppLockScreen(
    appName: String,
    prompt: LockPrompt,
    onUnlock: () -> Unit,
    onLeave: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    /** The app behind this screen. Null when WCMP itself is locked. */
    packageName: String? = null
) {
    val colors = MaterialTheme.wcmpColors
    Box(
        modifier
            .fillMaxSize()
            .background(colors.lockGround)
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .widthIn(max = MaxContentWidth)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painterResource(R.drawable.ic_lock),
                    contentDescription = null,
                    tint = colors.lockTitle,
                    modifier = Modifier.size(44.dp)
                )
                if (packageName != null) AppIcon(packageName, size = 52.dp, showStandIn = false)
            }
            Column(
                Modifier.padding(vertical = 40.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    stringResource(R.string.lock_title, appName),
                    style = MaterialTheme.typography.displayLarge,
                    color = colors.lockTitle,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    stringResource(
                        when (prompt) {
                            LockPrompt.WAITING -> R.string.lock_waiting
                            LockPrompt.NO_MATCH -> R.string.lock_no_match
                            LockPrompt.PROBLEM -> R.string.lock_problem
                            LockPrompt.NO_SCREEN_LOCK -> R.string.lock_no_screen_lock
                        }
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onLockGround,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val needsScreenLock = prompt == LockPrompt.NO_SCREEN_LOCK
                FilledButton(
                    text = stringResource(if (needsScreenLock) R.string.set_screen_lock else R.string.unlock),
                    onClick = if (needsScreenLock) onOpenSettings else onUnlock,
                    // Ink on the yellow board by day, yellow on navy by night
                    container = if (colors.lockGround == colors.sign) SignInk else colors.sign,
                    content = if (colors.lockGround == colors.sign) colors.sign else SignInk,
                    modifier = Modifier.fillMaxWidth()
                )
                LineButton(
                    text = stringResource(R.string.go_back),
                    onClick = onLeave,
                    color = colors.onLockGround,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
