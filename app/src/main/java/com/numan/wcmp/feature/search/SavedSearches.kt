package com.numan.wcmp.feature.search

import androidx.compose.runtime.saveable.Saver
import com.numan.wcmp.core.problems.Problems
import com.numan.wcmp.data.local.preferences.WcmpPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** @param seenAt when the owner last opened it. What it finds after that is new to them. */
data class SavedSearch(val search: ActivitySearch, val seenAt: Long)

/** The searches that the owner keeps, newest first. */
class SavedSearches(
    private val preferences: WcmpPreferences,
    private val now: () -> Long = System::currentTimeMillis
) {
    val all: Flow<List<SavedSearch>> = preferences.savedSearches.map(::searchesFrom)

    suspend fun save(search: ActivitySearch) = change { saved ->
        (listOf(SavedSearch(search.tidy, now())) + saved.without(search)).take(MOST)
    }

    suspend fun setSeen(search: ActivitySearch) = change { saved ->
        saved.map { if (it.search == search.tidy) it.copy(seenAt = now()) else it }
    }

    suspend fun forget(search: ActivitySearch) = change { it.without(search) }

    private fun List<SavedSearch>.without(search: ActivitySearch) = filter { it.search != search.tidy }

    private suspend fun change(edit: (List<SavedSearch>) -> List<SavedSearch>) =
        preferences.changeSavedSearches { textOf(edit(searchesFrom(it))) }

    companion object {
        const val MOST = 20
    }
}

/** Keeps a search while the phone is turned sideways, or while Android has put WCMP away. */
val ActivitySearchSaver = Saver<ActivitySearch, String>(
    save = { it.toJson().toString() },
    restore = { searchFrom(JSONObject(it)) }
)

internal fun textOf(searches: List<SavedSearch>): String =
    JSONArray(searches.map { it.search.toJson().put("seen", it.seenAt) }).toString()

internal fun searchesFrom(text: String?): List<SavedSearch> {
    if (text.isNullOrEmpty()) return emptyList()
    return try {
        val list = JSONArray(text)
        List(list.length()) {
            val json = list.getJSONObject(it)
            SavedSearch(searchFrom(json), json.optLong("seen"))
        }
    } catch (e: JSONException) {
        Problems.note("Reading your saved searches", e)
        emptyList()
    }
}

private fun ActivitySearch.toJson() = JSONObject()
    .put("words", words)
    .putOpt("what", what?.name)
    .putOpt("since", since?.name)
    .putOpt("hours", hours?.name)
    .putOpt("package", packageName)
    .putOpt("app", appName)
    .put("photo", hasPhoto)

/** A choice that only a newer version of WCMP knows is left out. */
private fun searchFrom(json: JSONObject) = ActivitySearch(
    words = json.optString("words"),
    what = ActivitySearch.What.entries.find { it.name == json.optString("what") },
    since = ActivitySearch.Since.entries.find { it.name == json.optString("since") },
    hours = ActivitySearch.Hours.entries.find { it.name == json.optString("hours") },
    packageName = json.optString("package").ifEmpty { null },
    appName = json.optString("app").ifEmpty { null },
    hasPhoto = json.optBoolean("photo")
)
