package com.numan.wcmp.feature.activity

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.numan.wcmp.R
import com.numan.wcmp.domain.protection.GapCause
import com.numan.wcmp.ui.components.CardGroup
import com.numan.wcmp.ui.components.ConfirmDialog
import com.numan.wcmp.ui.components.IconTile
import com.numan.wcmp.ui.components.LineButton
import com.numan.wcmp.ui.components.RowDivider
import com.numan.wcmp.ui.components.ScreenEdge
import com.numan.wcmp.ui.theme.wcmpColors

/** One time that apps were not being locked: when, why, and what to do about it. */
@Composable
fun GapScreen(
    entry: Attempt,
    gap: ProtectionGap,
    onBack: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var askToDelete by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 32.dp)
    ) {
        IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp, top = 8.dp)) {
            Icon(painterResource(R.drawable.ic_arrow_left), stringResource(R.string.back))
        }
        Text(
            text = entry.title(),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier
                .padding(horizontal = ScreenEdge, vertical = 8.dp)
                .semantics { heading() }
        )
        Text(
            text = when (gap.cause) {
                GapCause.ACCESS_OFF -> stringResource(R.string.gap_access_off)
                GapCause.LOCK_OFF -> stringResource(R.string.gap_lock_off)
                GapCause.FOUND_OFF -> stringResource(R.string.gap_found_off)
                GapCause.NOT_RUNNING -> stringResource(R.string.gap_not_running)
                GapCause.PAUSED -> stringResource(R.string.gap_paused)
                null -> stringResource(R.string.gap_unknown)
            },
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .padding(horizontal = ScreenEdge)
                .padding(top = 12.dp, bottom = 20.dp)
        )
        CardGroup {
            Detail(
                stringResource(if (gap.cause == GapCause.FOUND_OFF) R.string.gap_last_seen else R.string.gap_from),
                fullTime(entry.time)
            ) { IconTile(R.drawable.ic_clock, size = 40.dp, tint = MaterialTheme.wcmpColors.warning) }
            RowDivider()
            Detail(
                stringResource(R.string.gap_until),
                gap.endedAt?.let { fullTime(it) } ?: stringResource(R.string.gap_still)
            ) {
                if (gap.endedAt == null) {
                    IconTile(R.drawable.ic_close, size = 40.dp, tint = MaterialTheme.wcmpColors.bad)
                } else {
                    IconTile(R.drawable.ic_shield_check, size = 40.dp, tint = MaterialTheme.wcmpColors.good)
                }
            }
        }
        LineButton(
            text = stringResource(R.string.delete),
            onClick = { askToDelete = true },
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScreenEdge)
                .padding(top = 12.dp, bottom = 20.dp)
        )
    }
    if (askToDelete) {
        ConfirmDialog(
            title = stringResource(R.string.delete_one_title),
            body = stringResource(R.string.delete_one_body),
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
private fun fullTime(time: Long) = stringResource(R.string.day_and_time, dayName(dayOf(time)), clock(time))
