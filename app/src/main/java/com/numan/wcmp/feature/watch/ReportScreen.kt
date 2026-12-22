package com.numan.wcmp.feature.watch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.numan.wcmp.R
import com.numan.wcmp.domain.watch.WatchMoment
import com.numan.wcmp.domain.watch.WatchReport
import com.numan.wcmp.feature.activity.clock
import com.numan.wcmp.ui.components.AppIcon
import com.numan.wcmp.ui.components.CardEdge
import com.numan.wcmp.ui.components.CardGroup
import com.numan.wcmp.ui.components.ConfirmDialog
import com.numan.wcmp.ui.components.FilledButton
import com.numan.wcmp.ui.components.IconTile
import com.numan.wcmp.ui.components.InfoRow
import com.numan.wcmp.ui.components.LineButton
import com.numan.wcmp.ui.components.RowIcon
import com.numan.wcmp.ui.components.ScreenEdge
import com.numan.wcmp.ui.components.SectionTitle
import com.numan.wcmp.ui.theme.wcmpColors

/** Everything that was noted during one watch, in the order it happened. */
@Composable
fun ReportScreen(
    report: WatchReport,
    onBack: () -> Unit,
    onStop: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var askToDelete by rememberSaveable { mutableStateOf(false) }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp, top = 8.dp)) {
                Icon(painterResource(R.drawable.ic_arrow_left), stringResource(R.string.back))
            }
            Text(
                stringResource(if (report.isRunning) R.string.report_running else R.string.report_title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier
                    .padding(horizontal = ScreenEdge)
                    .padding(top = 8.dp)
                    .semantics { heading() }
            )
            Text(
                report.period(),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = ScreenEdge)
                    .padding(top = 4.dp, bottom = 16.dp)
            )
            CardGroup { Counts(report) }
        }
        if (report.moments.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.report_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = ScreenEdge, vertical = 24.dp)
                )
            }
        } else {
            item { SectionTitle(stringResource(R.string.report_order)) }
            items(report.moments, key = { it.id }) { moment ->
                CardGroup(Modifier.padding(bottom = 8.dp)) { MomentRow(moment) }
            }
            item {
                Text(
                    stringResource(R.string.report_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = ScreenEdge, vertical = 8.dp)
                )
            }
        }
        item {
            val buttons = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScreenEdge)
                .padding(top = 12.dp)
            if (report.isRunning) {
                FilledButton(stringResource(R.string.watch_stop), onStop, buttons)
            } else {
                LineButton(
                    stringResource(R.string.report_delete),
                    onClick = { askToDelete = true },
                    color = MaterialTheme.colorScheme.error,
                    modifier = buttons
                )
            }
        }
    }

    if (askToDelete) {
        ConfirmDialog(
            title = stringResource(R.string.report_delete_title),
            body = stringResource(R.string.report_delete_body),
            confirm = stringResource(R.string.delete),
            onConfirm = {
                askToDelete = false
                onDelete()
            },
            onDismiss = { askToDelete = false }
        )
    }
}

@Composable
private fun Counts(report: WatchReport) {
    val counts = listOf(
        report.unlocks to R.string.report_unlocks,
        report.appsOpened to R.string.report_apps,
        report.stayedLocked to R.string.report_locked
    )
    // Three side by side, unless the text is too large for that
    if (LocalDensity.current.fontScale > 1.4f) {
        Column(Modifier.padding(CardEdge), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            counts.forEach { (count, label) -> Count(count, stringResource(label), Alignment.Start) }
        }
    } else {
        Row(Modifier.padding(vertical = 16.dp, horizontal = 8.dp)) {
            counts.forEach { (count, label) ->
                Count(count, stringResource(label), Alignment.CenterHorizontally, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Count(count: Int, label: String, alignment: Alignment.Horizontal, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = alignment) {
        Text(
            count.toString(),
            style = MaterialTheme.typography.headlineMedium,
            color = if (count > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MomentRow(moment: WatchMoment) {
    val time = clock(moment.time)
    val name = moment.appName ?: moment.packageName.orEmpty()
    when (moment.kind) {
        WatchMoment.Kind.UNLOCK -> InfoRow(
            title = stringResource(R.string.moment_unlocked),
            subtitle = time,
            leading = { IconTile(R.drawable.ic_lock_open, tint = MaterialTheme.wcmpColors.warning) }
        )
        WatchMoment.Kind.APP -> InfoRow(
            title = stringResource(R.string.moment_opened, name),
            subtitle = moment.lasted
                ?.let { stringResource(R.string.moment_time_and_length, time, durationText(it)) } ?: time,
            leading = { AppIcon(moment.packageName.orEmpty()) }
        )
        WatchMoment.Kind.STAYED_LOCKED -> InfoRow(
            title = stringResource(R.string.moment_locked, name),
            subtitle = time,
            leading = { AppIcon(moment.packageName.orEmpty()) },
            trailing = { RowIcon(R.drawable.ic_lock, tint = MaterialTheme.wcmpColors.good) }
        )
    }
}

/** One earlier report in a list. */
@Composable
fun ReportRow(report: WatchReport, onClick: () -> Unit) {
    InfoRow(
        title = report.period(),
        subtitle = report.summary(),
        onClick = onClick,
        leading = { IconTile(R.drawable.ic_eye, tint = MaterialTheme.wcmpColors.good) }
    )
}
