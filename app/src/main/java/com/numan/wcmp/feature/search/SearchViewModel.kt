package com.numan.wcmp.feature.search

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.numan.wcmp.R
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.data.local.preferences.WcmpPreferences
import com.numan.wcmp.feature.activity.clock
import com.numan.wcmp.feature.activity.dayName
import com.numan.wcmp.feature.activity.dayOf
import com.numan.wcmp.feature.activity.observeAttempts
import com.numan.wcmp.feature.activity.title
import com.numan.wcmp.feature.watch.title
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SearchUiState(
    /** Null while the log is still loading. */
    val found: List<Found>? = null,
    val facts: SearchFacts = SearchFacts(),
    /** Every app that something was noted about, to choose from. */
    val apps: List<AppCount> = emptyList()
)

/** @param newCount how much it finds that wasn't there when the owner last opened it. */
data class SavedSearchState(val search: ActivitySearch, val newCount: Int = 0)

class SearchViewModel(
    everything: Flow<List<Found>>,
    private val searches: SavedSearches,
    /** Every word that someone could type to find it. */
    textOf: (Found) -> String
) : ViewModel() {
    private val search = MutableStateFlow(ActivitySearch())

    private class Log(val entries: List<SearchEntry>, val apps: List<AppCount>)

    private val log = everything
        .map { list -> Log(list.map { SearchEntry(it, textOf(it)) }, list.countApps()) }
        .flowOn(Dispatchers.Default)
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    val uiState: StateFlow<SearchUiState> = combine(log, search) { log, search ->
        val found = log.entries.find(search)
        SearchUiState(found, factsOf(found), log.apps)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    val saved: StateFlow<List<SavedSearchState>> = combine(searches.all, log) { saved, log ->
        saved.map { kept ->
            SavedSearchState(kept.search, log.entries.find(kept.search).count { it.time > kept.seenAt })
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun lookFor(search: ActivitySearch) {
        this.search.value = search
    }

    fun save(search: ActivitySearch) {
        viewModelScope.launch { searches.save(search) }
    }

    /** The owner opened it, so nothing in it is new any more. */
    fun setSeen(search: ActivitySearch) {
        viewModelScope.launch { searches.setSeen(search) }
    }

    fun forget(search: ActivitySearch) {
        viewModelScope.launch { searches.forget(search) }
    }

    companion object {
        fun factory(context: Context) = viewModelFactory {
            val app = context.applicationContext
            initializer {
                SearchViewModel(
                    combine(
                        observeAttempts(
                            WcmpRepositoryProvider.getSecurityRepository(app),
                            WcmpRepositoryProvider.getProtectedAppsRepository(app)
                        ),
                        WcmpRepositoryProvider.getPhoneWatcher(app).reports,
                        ::everything
                    ),
                    SavedSearches(WcmpPreferences(app)),
                    textOf = { it.searchText(app) }
                )
            }
        }
    }
}

/** What happened, the app, the day in several ways, the time, the part of the day, and whether there is a photo. */
internal fun Found.searchText(context: Context): String {
    val locale = Locale.getDefault()
    val at = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
    return listOfNotNull(
        when (this) {
            is Found.Entry -> attempt.title(context.resources)
            is Found.Moment -> moment.title(context.resources)
        },
        if ((this as? Found.Entry)?.attempt?.phoneLock != null) context.getString(R.string.phone_lock_tries) else null,
        appName,
        dayName(context.resources, dayOf(time)),
        at.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)),
        clock(context, time),
        at.format(DateTimeFormatter.ofPattern("HH:mm", locale)),
        context.getString(ActivitySearch.Hours.of(at.hour).label),
        if (photoId != null) context.getString(R.string.search_photo) else null,
        ActivitySearch.What.entries.find { this in it }?.let { context.getString(it.label) }
    ).joinToString(" ")
}
