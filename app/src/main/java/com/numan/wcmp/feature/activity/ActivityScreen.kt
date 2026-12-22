package com.numan.wcmp.feature.activity

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.numan.wcmp.R
import com.numan.wcmp.ui.art.Shield
import com.numan.wcmp.ui.components.AppIcon
import com.numan.wcmp.ui.components.CardGroup
import com.numan.wcmp.ui.components.Choice
import com.numan.wcmp.ui.components.IconTile
import com.numan.wcmp.ui.components.InfoRow
import com.numan.wcmp.ui.components.NeonFill
import com.numan.wcmp.ui.components.PhotoThumbnail
import com.numan.wcmp.ui.components.ScreenEdge
import com.numan.wcmp.ui.components.ScreenTitle
import com.numan.wcmp.ui.components.SectionTitle
import com.numan.wcmp.ui.theme.NeonInk
import com.numan.wcmp.ui.theme.balanced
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
                        .padding(horizontal = ScreenEdge + 10.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Shield(Modifier.width(150.dp))
                    Text(
                        stringResource(R.string.activity_empty_title),
                        style = MaterialTheme.typography.headlineSmall.balanced,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        stringResource(R.string.activity_empty_body),
                        style = MaterialTheme.typography.bodyLarge.balanced,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        byDay.forEach { (day, list) ->
            item(key = day.toString()) { SectionTitle(dayName(day)) }
            items(list, key = { it.id }) { attempt ->
                CardGroup(Modifier.animateItem().padding(bottom = 10.dp)) {
                    AttemptRow(
                        attempt,
                        onClick = { onOpen(attempt) },
                        isNew = attempt.isSuspicious && attempt.time > newSince
                    )
                }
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
            Box {
                when {
                    attempt.photoId != null -> PhotoThumbnail(attempt.photoId, size = 52.dp)
                    attempt.packageName != null -> AppIcon(attempt.packageName, size = 52.dp)
                    else -> IconTile(R.drawable.ic_image_off, size = 52.dp)
                }
                KindSign(attempt.kind, Modifier.align(Alignment.BottomEnd).offset(6.dp, 6.dp))
            }
        }
    )
}

/** Got in, did not get in, or left. The line beside it says the same in words. */
@Composable
private fun KindSign(kind: Attempt.Kind, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.wcmpColors
    val (icon, color) = when (kind) {
        Attempt.Kind.FAILED -> R.drawable.ic_close to colors.bad
        Attempt.Kind.LEFT -> R.drawable.ic_leave to colors.warning
        Attempt.Kind.UNLOCKED -> R.drawable.ic_check to colors.good
        Attempt.Kind.NOT_CHECKED -> R.drawable.ic_info to colors.info
        Attempt.Kind.TEST_PHOTO -> R.drawable.ic_camera to colors.other
    }
    Box(
        modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(2.dp)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.size(13.dp)
        )
    }
}

@Composable
private fun NewMark() {
    Text(
        stringResource(R.string.activity_new),
        style = MaterialTheme.typography.labelMedium,
        color = NeonInk,
        modifier = Modifier
            .clip(CircleShape)
            .background(NeonFill)
            .padding(horizontal = 8.dp, vertical = 1.dp)
    )
}
