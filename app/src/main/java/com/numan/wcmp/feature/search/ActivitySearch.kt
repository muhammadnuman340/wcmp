package com.numan.wcmp.feature.search

import androidx.annotation.StringRes
import com.numan.wcmp.R
import com.numan.wcmp.domain.watch.WatchMoment
import com.numan.wcmp.domain.watch.WatchReport
import com.numan.wcmp.feature.activity.Attempt
import com.numan.wcmp.feature.activity.dayOf
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** Something that a search can find. */
sealed interface Found {
    val id: String
    val time: Long
    val packageName: String?
    val appName: String?
    val photoId: String?

    /** An entry in Activity. */
    data class Entry(val attempt: Attempt) : Found {
        override val id: String get() = attempt.id
        override val time: Long get() = attempt.time
        override val packageName: String? get() = attempt.packageName
        override val appName: String? get() = attempt.appName
        override val photoId: String? get() = attempt.photoId
    }

    /** Something that was noted by Watch my phone. */
    data class Moment(val reportId: Long, val moment: WatchMoment) : Found {
        override val id: String get() = "moment-${moment.id}"
        override val time: Long get() = moment.time
        override val packageName: String? get() = moment.packageName
        override val appName: String? get() = moment.appName
        override val photoId: String? get() = null
    }
}

/** Everything there is to find, newest first. */
fun everything(attempts: List<Attempt>, reports: List<WatchReport>): List<Found> {
    val moments = reports.flatMap { report ->
        report.moments
            // Each of these has an entry of its own, often with a photo
            .filter { it.kind != WatchMoment.Kind.STAYED_LOCKED }
            .map { Found.Moment(report.id, it) }
    }
    return (attempts.map { Found.Entry(it) } + moments).sortedByDescending { it.time }
}

/** What the owner is looking for. Everything that is filled in has to match. */
data class ActivitySearch(
    val words: String = "",
    val what: What? = null,
    val since: Since? = null,
    val hours: Hours? = null,
    val packageName: String? = null,
    /** Goes with [packageName], because the app can be gone when a saved search is opened again. */
    val appName: String? = null,
    val hasPhoto: Boolean = false
) {
    enum class What(@StringRes val label: Int) {
        NOT_IN(R.string.search_not_in),
        GOT_IN(R.string.search_got_in),
        AWAY(R.string.search_away),
        NOT_LOCKED(R.string.search_not_locked);

        operator fun contains(found: Found): Boolean {
            val kind = (found as? Found.Entry)?.attempt?.kind
            return when (this) {
                NOT_IN -> found is Found.Entry && found.attempt.isSuspicious
                GOT_IN -> kind == Attempt.Kind.UNLOCKED
                AWAY -> found is Found.Moment
                NOT_LOCKED -> kind == Attempt.Kind.NOT_PROTECTED || kind == Attempt.Kind.NOT_CHECKED
            }
        }
    }

    enum class Since(@StringRes val label: Int, val days: Long) {
        TODAY(R.string.today, 1),
        WEEK(R.string.search_week, 7),
        MONTH(R.string.search_month, 30)
    }

    /** Parts of the day, up to but not including [until]. The night goes on past midnight. */
    enum class Hours(@StringRes val label: Int, val from: Int, val until: Int) {
        MORNING(R.string.search_morning, 6, 12),
        AFTERNOON(R.string.search_afternoon, 12, 18),
        EVENING(R.string.search_evening, 18, 22),
        NIGHT(R.string.search_night, 22, 6);

        operator fun contains(hour: Int) =
            if (from < until) hour in from until until else hour >= from || hour < until

        companion object {
            fun of(hour: Int) = entries.first { hour in it }
        }
    }

    /** The same search without spaces around the words, so that it is recognised as the saved one. */
    val tidy: ActivitySearch get() = copy(words = words.trim().replace(Regex("\\s+"), " "))
    val isEmpty: Boolean get() = tidy == ActivitySearch()
}

/** Something to find, with every word that finds it. */
class SearchEntry(val found: Found, text: String) {
    private val words = wordsOf(text)

    fun has(word: String) = words.any { it.startsWith(word) || (word.length >= LONG_ENOUGH && word in it) }

    private companion object {
        /** Shorter ones would be inside almost everything. */
        const val LONG_ENOUGH = 3
    }
}

/** Small letters without accents, so nobody has to type them exactly. */
internal fun wordsOf(text: String): List<String> =
    Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .lowercase(Locale.getDefault())
        .split(Regex("[^\\p{L}\\p{N}:]+"))
        .filter { it.isNotEmpty() }

internal fun Found.hour(): Int = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).hour

fun List<SearchEntry>.find(search: ActivitySearch, today: LocalDate = LocalDate.now()): List<Found> {
    val words = wordsOf(search.words)
    val firstDay = search.since?.let { today.minusDays(it.days - 1) }
    return filter { entry ->
        val found = entry.found
        (search.what == null || found in search.what) &&
            (firstDay == null || dayOf(found.time) >= firstDay) &&
            (search.hours == null || found.hour() in search.hours) &&
            (search.packageName == null || found.packageName == search.packageName) &&
            (!search.hasPhoto || found.photoId != null) &&
            words.all { entry.has(it) }
    }.map { it.found }
}

data class AppCount(val packageName: String, val name: String, val count: Int)

/** The apps in these, the most frequent first. */
fun List<Found>.countApps(): List<AppCount> = filter { it.packageName != null }
    .groupBy { it.packageName!! }
    .map { (id, list) -> AppCount(id, list.firstNotNullOfOrNull { it.appName } ?: id, list.size) }
    .sortedWith(compareByDescending<AppCount> { it.count }.thenBy { it.name })

/** What stands out in what was found. Only counts, no guesses about who it was. */
data class SearchFacts(
    val count: Int = 0,
    val notIn: Int = 0,
    val photos: Int = 0,
    /** Noted by Watch my phone. */
    val away: Int = 0,
    val apps: List<AppCount> = emptyList(),
    /** How often someone did something, for each hour of the day. */
    val byHour: List<Int> = List(HOURS_IN_DAY) { 0 }
) {
    /** The hour from which three hours in a row hold most of the entries. Null when there are too few to say. */
    val busiestFrom: Int? get() {
        val total = byHour.sum()
        val counts = byHour.indices.map { start -> (0 until BUSY_HOURS).sumOf { byHour[(start + it) % HOURS_IN_DAY] } }
        val most = counts.max()
        if (total < ENOUGH_TO_SAY || most * 3 < total * 2) return null
        // Of the three hours that hold as many, the one that starts with an entry
        return counts.indices.first { counts[it] == most && byHour[it] > 0 }
    }

    companion object {
        const val HOURS_IN_DAY = 24
        const val BUSY_HOURS = 3
        private const val ENOUGH_TO_SAY = 4
    }
}

fun factsOf(found: List<Found>): SearchFacts {
    val countByHour = found.filter { it.isSomeoneAtThePhone }.groupingBy { it.hour() }.eachCount()
    return SearchFacts(
        count = found.size,
        notIn = found.count { it in ActivitySearch.What.NOT_IN },
        photos = found.count { it.photoId != null },
        away = found.count { it is Found.Moment },
        apps = found.countApps(),
        byHour = List(SearchFacts.HOURS_IN_DAY) { countByHour[it] ?: 0 }
    )
}

private val Found.isSomeoneAtThePhone: Boolean get() = when (this) {
    // A gap lasts for hours, and the owner takes test photos
    is Found.Entry -> attempt.kind != Attempt.Kind.NOT_PROTECTED && attempt.kind != Attempt.Kind.TEST_PHOTO
    is Found.Moment -> moment.kind == WatchMoment.Kind.UNLOCK || moment.kind.isUse
}
