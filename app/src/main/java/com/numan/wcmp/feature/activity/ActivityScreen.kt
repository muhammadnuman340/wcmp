package com.numan.wcmp.feature.activity

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.numan.wcmp.R
import com.numan.wcmp.domain.watch.WatchReport
import com.numan.wcmp.feature.search.ActivitySearch
import com.numan.wcmp.feature.search.SavedSearchChoices
import com.numan.wcmp.feature.search.SavedSearchState
import com.numan.wcmp.feature.watch.ReportRow
import com.numan.wcmp.ui.art.Shield
import com.numan.wcmp.ui.components.AppIcon
import com.numan.wcmp.ui.components.CardGroup
import com.numan.wcmp.ui.components.Choice
import com.numan.wcmp.ui.components.GridPhoto
import com.numan.wcmp.ui.components.IconTile
import com.numan.wcmp.ui.components.InfoRow
import com.numan.wcmp.ui.components.LinkChoice
import com.numan.wcmp.ui.components.NeonFill
import com.numan.wcmp.ui.components.PhotoThumbnail
import com.numan.wcmp.ui.components.ScreenEdge
import com.numan.wcmp.ui.components.ScreenTitle
import com.numan.wcmp.ui.components.SectionTitle
import com.numan.wcmp.ui.theme.NeonInk
import com.numan.wcmp.ui.theme.balanced
import com.numan.wcmp.ui.theme.wcmpColors

enum class ActivityFilter(@StringRes val label: Int) {
    NOT_UNLOCKED(R.string.activity_not_unlocked),
    PHOTOS(R.string.activity_photos),
    REPORTS(R.string.activity_reports),
    EVERYTHING(R.string.activity_everything)
}

@Composable
fun ActivityScreen(
    attempts: List<Attempt>?,
    reports: List<WatchReport>,
    filter: ActivityFilter,
    onFilter: (ActivityFilter) -> Unit,
    onOpen: (Attempt) -> Unit,
    onOpenReport: (WatchReport) -> Unit,
    modifier: Modifier = Modifier,
    newSince: Long = Long.MAX_VALUE,
    listState: LazyListState = rememberLazyListState(),
    savedSearches: List<SavedSearchState> = emptyList(),
    /** Opens the search, with a saved one filled in when there is one. */
    onSearch: (ActivitySearch) -> Unit = {}
) {
    val shown = remember(attempts, filter) {
        attempts.orEmpty().filter {
            when (filter) {
                ActivityFilter.NOT_UNLOCKED ->
                    it.isSuspicious || it.kind == Attempt.Kind.TEST_PHOTO || it.kind == Attempt.Kind.NOT_PROTECTED
                ActivityFilter.PHOTOS -> it.photoId != null
                ActivityFilter.REPORTS -> false
                ActivityFilter.EVERYTHING -> true
            }
        }
    }
    val byDay = remember(shown) { shown.groupBy { it.day() } }

    LazyColumn(modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            Row(Modifier.padding(end = ScreenEdge - 8.dp), verticalAlignment = Alignment.CenterVertically) {
                ScreenTitle(stringResource(R.string.tab_activity), Modifier.weight(1f))
                IconButton(onClick = { onSearch(ActivitySearch()) }) {
                    Icon(painterResource(R.drawable.ic_search), stringResource(R.string.search_open))
                }
            }
            FlowRow(
                Modifier.padding(horizontal = ScreenEdge),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ActivityFilter.entries.forEach { choice ->
                    Choice(stringResource(choice.label), choice == filter) { onFilter(choice) }
                }
            }
            if (savedSearches.isNotEmpty()) SavedSearchChoices(savedSearches, onSearch, Modifier.padding(top = 4.dp))
        }
        if (filter == ActivityFilter.REPORTS) {
            if (!attempts.isNullOrEmpty() || reports.isNotEmpty()) item { Summaries(onSearch) }
            if (reports.isEmpty()) {
                item { Empty(stringResource(R.string.reports_empty_title), stringResource(R.string.reports_empty_body)) }
            } else {
                item { SectionTitle(stringResource(R.string.report_title)) }
            }
            items(reports, key = { "report-${it.id}" }) { report ->
                CardGroup(Modifier.animateItem().padding(bottom = 10.dp)) {
                    ReportRow(report, onClick = { onOpenReport(report) })
                }
            }
            return@LazyColumn
        }
        if (attempts != null && shown.isEmpty()) {
            item {
                if (filter == ActivityFilter.PHOTOS) {
                    Empty(stringResource(R.string.photos_empty_title), stringResource(R.string.photos_empty_body))
                } else {
                    Empty(stringResource(R.string.activity_empty_title), stringResource(R.string.activity_empty_body))
                }
            }
        }
        if (filter == ActivityFilter.PHOTOS) {
            byDay.forEach { (day, list) ->
                item(key = day.toString()) { SectionTitle(dayName(day)) }
                items(list.chunked(PHOTOS_PER_ROW), key = { row -> "photos-${row.first().id}" }) { row ->
                    PhotoGridRow(row, onOpen)
                }
            }
            return@LazyColumn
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

/** Everything of a week or a month: how often, which apps, at what time. The search works that out. */
@Composable
private fun Summaries(onSearch: (ActivitySearch) -> Unit) {
    SectionTitle(stringResource(R.string.reports_summary))
    FlowRow(
        Modifier.padding(horizontal = ScreenEdge),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        listOf(ActivitySearch.Since.WEEK, ActivitySearch.Since.MONTH).forEach { since ->
            LinkChoice(stringResource(since.label), R.drawable.ic_activity) { onSearch(ActivitySearch(since = since)) }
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
    val time = attempt.whenText()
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
                    attempt.kind == Attempt.Kind.NOT_PROTECTED ->
                        IconTile(R.drawable.ic_lock_open, size = 52.dp, tint = MaterialTheme.wcmpColors.warning)
                    attempt.kind == Attempt.Kind.PHONE_LOCK ->
                        IconTile(R.drawable.ic_smartphone, size = 52.dp, tint = MaterialTheme.wcmpColors.bad)
                    else -> IconTile(R.drawable.ic_image_off, size = 52.dp)
                }
                KindSign(attempt.kind, Modifier.align(Alignment.BottomEnd).offset(6.dp, 6.dp))
            }
        }
    )
}

private const val PHOTOS_PER_ROW = 3

@Composable
private fun PhotoGridRow(row: List<Attempt>, onOpen: (Attempt) -> Unit) {
    Row(
        Modifier
            .padding(horizontal = ScreenEdge)
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        row.forEach { attempt ->
            val description = stringResource(R.string.day_and_time, attempt.title(), attempt.clock())
            GridPhoto(
                attempt.photoId.orEmpty(),
                Modifier
                    .weight(1f)
                    .aspectRatio(1f)
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(role = Role.Button) { onOpen(attempt) }
                    .semantics { contentDescription = description }
            )
        }
        repeat(PHOTOS_PER_ROW - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun Empty(title: String, body: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenEdge + 10.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Shield(Modifier.width(150.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall.balanced, textAlign = TextAlign.Center)
        Text(
            body,
            style = MaterialTheme.typography.bodyLarge.balanced,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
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
        Attempt.Kind.NOT_PROTECTED -> R.drawable.ic_info to colors.warning
        Attempt.Kind.PHONE_LOCK -> R.drawable.ic_close to colors.bad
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
