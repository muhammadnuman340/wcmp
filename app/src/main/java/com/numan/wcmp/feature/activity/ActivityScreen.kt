package com.numan.wcmp.feature.activity

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.numan.wcmp.R
import com.numan.wcmp.ui.components.AppIcon
import com.numan.wcmp.ui.components.Choice
import com.numan.wcmp.ui.components.IconTile
import com.numan.wcmp.ui.components.InfoRow
import com.numan.wcmp.ui.components.PhotoThumbnail
import com.numan.wcmp.ui.components.RowDivider
import com.numan.wcmp.ui.components.ScreenEdge
import com.numan.wcmp.ui.components.ScreenTitle
import com.numan.wcmp.ui.components.SectionTitle
import com.numan.wcmp.ui.theme.wcmpColors

@Composable
fun ActivityScreen(
    attempts: List<Attempt>?,
    onOpen: (Attempt) -> Unit,
    modifier: Modifier = Modifier,
    newSince: Long = Long.MAX_VALUE,
    listState: LazyListState = rememberLazyListState()
) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val shown = remember(attempts, showAll) {
        attempts.orEmpty().filter { showAll || it.isSuspicious || it.kind == Attempt.Kind.TEST_PHOTO }
    }
    val byDay = remember(shown) { shown.groupBy { it.day() } }

    LazyColumn(modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            ScreenTitle(stringResource(R.string.tab_activity))
            FlowRow(
                Modifier.padding(horizontal = ScreenEdge),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Choice(stringResource(R.string.activity_not_unlocked), !showAll) { showAll = false }
                Choice(stringResource(R.string.activity_everything), showAll) { showAll = true }
            }
        }
        if (attempts != null && shown.isEmpty()) {
            item {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ScreenEdge, vertical = 40.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        stringResource(R.string.activity_empty_title),
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        stringResource(R.string.activity_empty_body),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        byDay.forEach { (day, list) ->
            item(key = day.toString()) { SectionTitle(dayName(day)) }
            items(list, key = { it.id }) { attempt ->
                AttemptRow(
                    attempt,
                    onClick = { onOpen(attempt) },
                    modifier = Modifier.animateItem(),
                    isNew = attempt.isSuspicious && attempt.time > newSince
                )
                if (attempt != list.last()) RowDivider()
            }
        }
    }
}

@Composable
fun AttemptRow(
    attempt: Attempt,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showDay: Boolean = false,
    isNew: Boolean = false
) {
    val time = attempt.clock()
    InfoRow(
        title = attempt.title(),
        subtitle = if (showDay) stringResource(R.string.day_and_time, dayName(attempt.day()), time) else time,
        onClick = onClick,
        modifier = modifier,
        mark = if (isNew) ({ NewMark() }) else null,
        leading = {
            when {
                attempt.photoId != null -> PhotoThumbnail(attempt.photoId)
                attempt.packageName != null -> AppIcon(attempt.packageName, size = 56.dp)
                else -> IconTile(R.drawable.ic_image_off, size = 56.dp)
            }
        }
    )
}

@Composable
private fun NewMark() {
    Text(
        stringResource(R.string.activity_new),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.wcmpColors.onSign,
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.wcmpColors.sign)
            .padding(horizontal = 8.dp, vertical = 1.dp)
    )
}
