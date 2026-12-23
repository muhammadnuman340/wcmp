package com.numan.wcmp.feature.search

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.numan.wcmp.R
import com.numan.wcmp.feature.activity.AttemptRow
import com.numan.wcmp.feature.activity.dayName
import com.numan.wcmp.feature.activity.dayOf
import com.numan.wcmp.feature.watch.MomentRow
import com.numan.wcmp.ui.components.CardEdge
import com.numan.wcmp.ui.components.CardGroup
import com.numan.wcmp.ui.components.LineButton
import com.numan.wcmp.ui.components.LinkChoice
import com.numan.wcmp.ui.components.ListChoice
import com.numan.wcmp.ui.components.OnOffChoice
import com.numan.wcmp.ui.components.ScreenEdge
import com.numan.wcmp.ui.components.SearchField
import com.numan.wcmp.ui.components.SectionTitle
import com.numan.wcmp.ui.theme.balanced
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Finds tries, reports and gaps by word, app, day, hour or photo, and says what stands out in them. */
@Composable
fun SearchScreen(
    search: ActivitySearch,
    state: SearchUiState,
    saved: List<SavedSearchState>,
    onChange: (ActivitySearch) -> Unit,
    onOpenSaved: (ActivitySearch) -> Unit,
    onSave: (ActivitySearch) -> Unit,
    onForget: (ActivitySearch) -> Unit,
    onOpen: (Found) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState()
) {
    val byDay = remember(state.found) { state.found.orEmpty().groupBy { dayOf(it.time) } }

    LazyColumn(modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 32.dp)) {
        stickyHeader(key = "search") {
            Row(
                Modifier
                    .background(MaterialTheme.colorScheme.background)
                    .padding(start = 8.dp, end = ScreenEdge, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.ic_arrow_left), stringResource(R.string.back))
                }
                SearchField(
                    search.words, stringResource(R.string.search_hint), { onChange(search.copy(words = it)) },
                    Modifier.weight(1f)
                )
            }
        }
        item(key = "choices") { Choices(search, state.apps, onChange) }
        if (search.isEmpty && saved.isNotEmpty()) {
            item(key = "saved-title") { SectionTitle(stringResource(R.string.search_saved)) }
            item(key = "saved") { SavedSearchChoices(saved, onOpenSaved) }
        }
        if (state.found == null) return@LazyColumn
        val isSaved = saved.any { it.search == search.tidy }
        if (state.found.isEmpty()) {
            item(key = "nothing") {
                Nothing(
                    hasSearched = !search.isEmpty,
                    onClear = { onChange(ActivitySearch()) },
                    onForget = if (isSaved) ({ onForget(search) }) else null
                )
            }
            return@LazyColumn
        }
        item(key = "facts") {
            Facts(state.facts, Modifier.padding(top = 18.dp)) {
                when {
                    search.isEmpty -> Unit
                    isSaved -> LineButton(
                        stringResource(R.string.search_forget), { onForget(search) }, Modifier.fillMaxWidth()
                    )
                    else -> LineButton(
                        stringResource(R.string.search_save), { onSave(search) }, Modifier.fillMaxWidth()
                    )
                }
            }
        }
        byDay.forEach { (day, list) ->
            item(key = day.toString()) { SectionTitle(dayName(day)) }
            items(list, key = { it.id }) { found ->
                CardGroup(Modifier.padding(bottom = 10.dp)) {
                    when (found) {
                        is Found.Entry -> AttemptRow(found.attempt, onClick = { onOpen(found) })
                        is Found.Moment -> MomentRow(found.moment, onClick = { onOpen(found) })
                    }
                }
            }
        }
    }
}

/** Opens a search that was kept. Also shown at the top of Activity. */
@Composable
fun SavedSearchChoices(
    saved: List<SavedSearchState>,
    onOpen: (ActivitySearch) -> Unit,
    modifier: Modifier = Modifier
) = FlowRow(
    modifier.padding(horizontal = ScreenEdge),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp)
) {
    saved.forEach { (search, newCount) ->
        LinkChoice(
            search.name(), R.drawable.ic_bookmark,
            mark = if (newCount > 0) stringResource(R.string.search_new, newCount) else null
        ) { onOpen(search) }
    }
}

/** What a saved search is called: everything that was filled in. */
@Composable
fun ActivitySearch.name(): String = listOfNotNull(
    appName ?: packageName,
    what?.let { stringResource(it.label) },
    since?.let { stringResource(it.label) },
    hours?.let { stringResource(it.label) },
    if (hasPhoto) stringResource(R.string.search_photo) else null,
    words.trim().ifEmpty { null }?.let { stringResource(R.string.search_quoted, it) }
).joinToString(", ")

@Composable
private fun Choices(search: ActivitySearch, apps: List<AppCount>, onChange: (ActivitySearch) -> Unit) {
    val any = stringResource(R.string.search_any)
    FlowRow(
        Modifier.padding(horizontal = ScreenEdge),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        ListChoice(
            stringResource(R.string.search_what), search.what, ActivitySearch.What.entries,
            { stringResource(it.label) }, any, { onChange(search.copy(what = it)) }
        )
        ListChoice(
            stringResource(R.string.search_when), search.since, ActivitySearch.Since.entries,
            { stringResource(it.label) }, any, { onChange(search.copy(since = it)) }
        )
        ListChoice(
            stringResource(R.string.search_hours), search.hours, ActivitySearch.Hours.entries,
            { stringResource(it.label) }, any, { onChange(search.copy(hours = it)) },
            longNameOf = {
                stringResource(R.string.search_hours_from_to, stringResource(it.label), clockAt(it.from), clockAt(it.until))
            }
        )
        val app = search.packageName?.let { AppCount(it, search.appName ?: it, 0) }
        if (apps.isNotEmpty() || app != null) {
            ListChoice(
                stringResource(R.string.search_app),
                app?.let { picked -> apps.find { it.packageName == picked.packageName } ?: picked },
                apps, { it.name }, any,
                { onChange(search.copy(packageName = it?.packageName, appName = it?.name)) },
                longNameOf = { stringResource(R.string.search_app_count, it.name, it.count) }
            )
        }
        OnOffChoice(stringResource(R.string.search_photo), search.hasPhoto) { onChange(search.copy(hasPhoto = it)) }
    }
}

@Composable
private fun Facts(facts: SearchFacts, modifier: Modifier = Modifier, action: @Composable () -> Unit) {
    CardGroup(modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = CardEdge, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                pluralStringResource(R.plurals.search_found, facts.count, facts.count),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() }
            )
            val lines = buildList {
                if (facts.notIn > 0) add(pluralStringResource(R.plurals.search_not_in_count, facts.notIn, facts.notIn))
                if (facts.away > 0) add(pluralStringResource(R.plurals.search_away_count, facts.away, facts.away))
                if (facts.photos > 0) add(pluralStringResource(R.plurals.search_photo_count, facts.photos, facts.photos))
                if (facts.apps.size > 1) add(stringResource(R.string.search_most_often, facts.apps.take(3).names()))
            }
            if (lines.isNotEmpty()) {
                Text(
                    lines.joinToString(" "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (facts.byHour.sum() > 0) HourStrip(facts, Modifier.padding(top = 12.dp))
            Box(Modifier.padding(top = 10.dp)) { action() }
        }
    }
}

@Composable
private fun List<AppCount>.names(): String =
    map { stringResource(R.string.search_app_count, it.name, it.count) }.joinToString(", ")

@Composable
private fun Nothing(hasSearched: Boolean, onClear: () -> Unit, onForget: (() -> Unit)?) = Column(
    Modifier
        .fillMaxWidth()
        .padding(horizontal = ScreenEdge + 10.dp, vertical = 32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(8.dp)
) {
    Text(
        stringResource(if (hasSearched) R.string.search_nothing_title else R.string.activity_empty_title),
        style = MaterialTheme.typography.headlineSmall.balanced,
        textAlign = TextAlign.Center
    )
    Text(
        stringResource(if (hasSearched) R.string.search_nothing_body else R.string.activity_empty_body),
        style = MaterialTheme.typography.bodyLarge.balanced,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center
    )
    if (hasSearched) LineButton(stringResource(R.string.search_clear), onClear, Modifier.padding(top = 12.dp))
    if (onForget != null) LineButton(stringResource(R.string.search_forget), onForget)
}

/** A full hour as this phone writes it: "22:00" or "10 PM". */
@Composable
internal fun clockAt(hour: Int): String {
    val time = LocalTime.of(hour % SearchFacts.HOURS_IN_DAY, 0)
    val locale = Locale.getDefault()
    val pattern = if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "ha"
    return time.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, pattern), locale))
        // "PM" stays on the same line as its hour
        .replace(' ', '\u00A0')
}
