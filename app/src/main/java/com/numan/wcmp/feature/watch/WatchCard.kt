package com.numan.wcmp.feature.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.numan.wcmp.R
import com.numan.wcmp.domain.watch.WatchReport
import com.numan.wcmp.feature.activity.clock
import com.numan.wcmp.ui.components.FilledButton
import com.numan.wcmp.ui.components.IconTile
import com.numan.wcmp.ui.components.LineButton
import com.numan.wcmp.ui.components.ScreenEdge
import com.numan.wcmp.ui.theme.wcmpColors

/** Turns "Watch my phone" on, and shows how it is going. */
@Composable
fun WatchCard(
    /** The one that is running, if any. */
    report: WatchReport?,
    /** Off when Android no longer tells WCMP which app is open. */
    canSee: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpenReport: () -> Unit,
    /** Null when the button is already on the screen. */
    onAllowAccess: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val shape = MaterialTheme.shapes.large
    val isWatching = report != null && canSee
    Column(
        modifier
            .fillMaxWidth()
            .padding(start = ScreenEdge, end = ScreenEdge, top = 12.dp)
            .clip(shape)
            .background(
                if (isWatching) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                else MaterialTheme.colorScheme.surfaceContainer
            )
            .border(
                1.dp,
                if (isWatching) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                else MaterialTheme.colorScheme.outlineVariant,
                shape
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(
                R.drawable.ic_eye,
                tint = if (report != null && !canSee) MaterialTheme.wcmpColors.warning else MaterialTheme.wcmpColors.good
            )
            Column(
                Modifier
                    .weight(1f)
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    when {
                        report == null -> stringResource(R.string.watch_off_title)
                        canSee -> stringResource(R.string.watch_on_title, clock(report.startedAt))
                        else -> stringResource(R.string.watch_blind_title)
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    when {
                        report == null -> stringResource(R.string.watch_off_body)
                        canSee -> report.summary()
                        else -> stringResource(R.string.watch_blind_body)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (report == null) {
            FilledButton(stringResource(R.string.watch_start), onStart, Modifier.fillMaxWidth())
        } else {
            val main: (@Composable (Modifier) -> Unit)? = when {
                canSee -> ({ FilledButton(stringResource(R.string.watch_open), onOpenReport, it) })
                onAllowAccess != null -> ({ FilledButton(stringResource(R.string.allow_access), onAllowAccess, it) })
                else -> null
            }
            val stop: @Composable (Modifier) -> Unit = {
                LineButton(stringResource(R.string.watch_stop_short), onStop, it, line = MaterialTheme.colorScheme.outline)
            }
            // Side by side, unless the text is too large for that
            if (LocalDensity.current.fontScale > 1.3f) {
                main?.invoke(Modifier.fillMaxWidth())
                stop(Modifier.fillMaxWidth())
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    main?.invoke(Modifier.weight(1.4f))
                    stop(Modifier.weight(1f))
                }
            }
        }
    }
}
