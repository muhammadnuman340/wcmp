package com.numan.wcmp.feature.search

import android.app.Application
import androidx.compose.runtime.saveable.SaverScope
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.numan.wcmp.data.local.preferences.WcmpPreferences
import com.numan.wcmp.domain.protection.GapCause
import com.numan.wcmp.domain.watch.WatchMoment
import com.numan.wcmp.domain.watch.WatchMoment.Kind
import com.numan.wcmp.domain.watch.WatchReport
import com.numan.wcmp.feature.activity.Attempt
import com.numan.wcmp.feature.activity.PhoneLockTries
import com.numan.wcmp.feature.activity.ProtectionGap
import com.numan.wcmp.feature.search.ActivitySearch.Hours
import com.numan.wcmp.feature.search.ActivitySearch.Since
import com.numan.wcmp.feature.search.ActivitySearch.What
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@OptIn(ExperimentalCoroutinesApi::class)
class ActivitySearchTest {

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val locale = Locale.getDefault()

    /** A Wednesday. */
    private val today = LocalDate.of(2026, 12, 23)

    @Before
    fun speakEnglish() = Locale.setDefault(Locale.US)

    @After
    fun speakAsBefore() = Locale.setDefault(locale)

    private fun at(daysAgo: Long, hour: Int, minute: Int = 0) =
        today.minusDays(daysAgo).atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private val chatAtNight = Attempt("1", Attempt.Kind.FAILED, "chat", "Messages", at(0, 23, 40), "p1")
    private val chatByDay = Attempt("2", Attempt.Kind.LEFT, "chat", "Messages", at(1, 14, 5), null)
    private val gallery = Attempt("3", Attempt.Kind.LEFT, "gallery", "Galería", at(6, 2, 15), "p3")
    private val bank = Attempt("4", Attempt.Kind.UNLOCKED, "bank", "Bank", at(7, 9, 0), null)
    private val gap = Attempt(
        "5", Attempt.Kind.NOT_PROTECTED, null, null, at(29, 12), null, gap = ProtectionGap(GapCause.LOCK_OFF, null)
    )
    private val log: List<Found> = listOf(chatAtNight, chatByDay, gallery, bank, gap).map { Found.Entry(it) }
    private val entries = log.map { SearchEntry(it, it.searchText(context)) }

    private fun moment(id: Long, kind: Kind, app: String?, time: Long) =
        WatchMoment(id, kind, app?.lowercase(), app, time, lasted = null)

    private val report = WatchReport(
        7, at(1, 14), at(1, 15),
        listOf(
            moment(1, Kind.UNLOCK, null, at(1, 14, 1)), moment(2, Kind.STAYED_LOCKED, "Chat", at(1, 14, 5)),
            moment(3, Kind.APP, "Gallery", at(1, 14, 6)), moment(4, Kind.INSTALLED, "Tracker", at(1, 14, 9)),
            moment(5, Kind.CHARGER_OUT, null, at(1, 14, 20))
        )
    )

    private fun find(search: ActivitySearch) = entries.find(search, today).map { it.id }
    private fun find(words: String) = find(ActivitySearch(words))

    @Test
    fun `nothing filled in finds everything`() {
        assertEquals(log.map { it.id }, find(""))
        assertEquals(log.map { it.id }, find("   "))
        assertTrue(ActivitySearch("  ").isEmpty)
    }

    @Test
    fun `an entry is found by its app, what happened, its day and its time`() {
        assertEquals(listOf("1", "2"), find("messages"))
        assertEquals("Part of the name", listOf("1", "2"), find("sage"))
        assertEquals("Without its accent", listOf("3"), find("GALERIA"))
        assertEquals(listOf("2", "3"), find("without unlocking"))
        assertEquals("The day before, and four weeks earlier", listOf("2", "5"), find("tuesday"))
        assertEquals(listOf("1", "2"), find("messages dec"))
        assertEquals(listOf("2"), find("14:05"))
        assertEquals("As this phone writes it", listOf("2"), find("2:05 pm"))
        assertEquals(listOf("1", "3"), find("night"))
        assertEquals(listOf("1", "3"), find("photo"))
        assertEquals("Every word has to match", listOf("1"), find("messages night"))
        assertEquals(emptyList<String>(), find("messages bank"))
    }

    /** "in" is a part of "without unlocking", and of most other things. */
    @Test
    fun `short words only match the start of a word`() {
        assertEquals(listOf("4"), find("ba"))
        assertEquals(emptyList<String>(), find("nk"))
    }

    @Test
    fun `each choice narrows it down`() {
        assertEquals(listOf("1", "2", "3"), find(ActivitySearch(what = What.NOT_IN)))
        assertEquals(listOf("4"), find(ActivitySearch(what = What.GOT_IN)))
        assertEquals(listOf("5"), find(ActivitySearch(what = What.NOT_LOCKED)))
        assertEquals(listOf("1"), find(ActivitySearch(since = Since.TODAY)))
        assertEquals("Seven days with today", listOf("1", "2", "3"), find(ActivitySearch(since = Since.WEEK)))
        assertEquals(log.map { it.id }, find(ActivitySearch(since = Since.MONTH)))
        assertEquals(listOf("1", "3"), find(ActivitySearch(hours = Hours.NIGHT)))
        assertEquals(listOf("4"), find(ActivitySearch(hours = Hours.MORNING)))
        assertEquals(listOf("1", "2"), find(ActivitySearch(packageName = "chat")))
        assertEquals(listOf("1", "3"), find(ActivitySearch(hasPhoto = true)))
        assertEquals(
            listOf("1"), find(ActivitySearch("messages", What.NOT_IN, Since.WEEK, Hours.NIGHT, "chat", hasPhoto = true))
        )
    }

    @Test
    fun `every hour belongs to one part of the day`() {
        (0..23).forEach { hour -> assertEquals("$hour", 1, Hours.entries.count { hour in it }) }
        assertEquals(Hours.NIGHT, Hours.of(23))
        assertEquals(Hours.NIGHT, Hours.of(5))
        assertEquals(Hours.MORNING, Hours.of(6))
    }

    @Test
    fun `the facts only count`() {
        val facts = factsOf(log)
        assertEquals(5, facts.count)
        assertEquals(3, facts.notIn)
        assertEquals(2, facts.photos)
        assertEquals(listOf(AppCount("chat", "Messages", 2), AppCount("bank", "Bank", 1), AppCount("gallery", "Galería", 1)), facts.apps)
        assertEquals("A gap is not a moment", 4, facts.byHour.sum())
        assertEquals(1, facts.byHour[23])
        assertEquals(SearchFacts(), factsOf(emptyList()))
    }

    @Test
    fun `the busiest hours are only named when most of it happened then`() {
        fun facts(vararg hours: Int) = SearchFacts(byHour = List(24) { hour -> hours.count { it == hour } })
        assertEquals(21, facts(21, 21, 22, 23, 9).busiestFrom)
        assertEquals("Past midnight", 23, facts(23, 0, 1, 1).busiestFrom)
        assertNull("Too few to say", facts(21, 21, 22).busiestFrom)
        assertNull("Spread over the day", facts(3, 8, 12, 17, 21, 22).busiestFrom)
        assertNull(facts().busiestFrom)
    }

    @Test
    fun `saved searches come back as they were`() = runBlocking {
        val searches = SavedSearches(WcmpPreferences(context))
        val whole = ActivitySearch("\"late\" calls", What.NOT_IN, Since.WEEK, Hours.NIGHT, "chat", "Messages", true)
        val simple = ActivitySearch(hasPhoto = true)
        suspend fun kept() = searches.all.first().map { it.search }
        assertEquals(emptyList<ActivitySearch>(), kept())

        searches.save(simple)
        searches.save(whole.copy(words = "  \"late\"  calls "))
        assertEquals("Newest first, without the extra spaces", listOf(whole, simple), kept())
        searches.save(simple)
        assertEquals("Not twice", listOf(simple, whole), kept())
        searches.forget(whole)
        assertEquals(listOf(simple), kept())

        repeat(30) { searches.save(ActivitySearch("word $it")) }
        assertEquals(SavedSearches.MOST, kept().size)
        assertEquals("word 29", kept().first().words)
    }

    @Test
    fun `a newer or broken list of saved searches does no harm`() {
        assertEquals(
            listOf(SavedSearch(ActivitySearch("a", since = Since.WEEK), 5)),
            searchesFrom("""[{"words":"a","since":"WEEK","hours":"TEATIME","colour":"red","seen":5}]""")
        )
        assertEquals(emptyList<SavedSearch>(), searchesFrom("[{"))
        assertEquals(emptyList<SavedSearch>(), searchesFrom(null))
    }

    @Test
    fun `what was noted while the owner was away is found too`() {
        val all = everything(listOf(chatAtNight, chatByDay), listOf(report))
        assertEquals(
            "By time, and what stayed locked only once",
            listOf("1", "moment-5", "moment-4", "moment-3", "2", "moment-1"), all.map { it.id }
        )
        val entries = all.map { SearchEntry(it, it.searchText(context)) }
        fun find(search: ActivitySearch) = entries.find(search, today).map { it.id }
        assertEquals(listOf("moment-3"), find(ActivitySearch("gallery")))
        assertEquals(listOf("moment-4"), find(ActivitySearch("tracker installed")))
        assertEquals(listOf("moment-5"), find(ActivitySearch("charger")))
        assertEquals("As the choice is called", 4, find(ActivitySearch("away")).size)
        assertEquals(4, find(ActivitySearch(what = What.AWAY)).size)
        assertEquals(listOf("1", "2"), find(ActivitySearch(what = What.NOT_IN)))

        val facts = factsOf(all)
        assertEquals(6, facts.count)
        assertEquals(4, facts.away)
        assertEquals("A charger is nobody at the phone", 5, facts.byHour.sum())
    }

    @Test
    fun `wrong tries at the phone's lock are found by what they are`() {
        val phone = Attempt(
            "6", Attempt.Kind.PHONE_LOCK, null, null, at(0, 3), null, phoneLock = PhoneLockTries(3, at(0, 3, 2), null)
        )
        val entry = listOf(Found.Entry(phone).let { SearchEntry(it, it.searchText(context)) })
        listOf("pin", "wrong", "phone", "night", "didn't get in").forEach {
            assertEquals(it, 1, entry.find(ActivitySearch(it), today).size)
        }
        assertEquals(1, entry.find(ActivitySearch(what = What.NOT_IN), today).size)
    }

    @Test
    fun `a saved search says how much is new since it was last opened`() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        var clock = at(1, 20)
        val searches = SavedSearches(WcmpPreferences(context)) { clock }
        val found = MutableStateFlow(log)
        val model = SearchViewModel(found, searches) { it.searchText(context) }
        suspend fun newCounts(expected: Map<String, Int>) = withTimeout(10_000) {
            model.saved.first { saved -> saved.associate { it.search.words to it.newCount } == expected }
        }
        try {
            searches.save(ActivitySearch("messages"))
            searches.save(ActivitySearch("bank"))
            newCounts(mapOf("bank" to 0, "messages" to 1)) // The one of tonight
            searches.setSeen(ActivitySearch("bank"))
            newCounts(mapOf("bank" to 0, "messages" to 1))
            clock = at(0, 23, 50)
            searches.setSeen(ActivitySearch(" messages "))
            newCounts(mapOf("bank" to 0, "messages" to 0))
            found.value = log + Found.Entry(bank.copy(id = "9", time = at(0, 23, 55)))
            newCounts(mapOf("bank" to 1, "messages" to 0))
            Unit
        } finally {
            listOf("messages", "bank").forEach { searches.forget(ActivitySearch(it)) }
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `a search survives the phone being turned`() {
        val search = ActivitySearch("a b", What.GOT_IN, Since.MONTH, Hours.EVENING, "chat", "Messages", true)
        val kept = with(ActivitySearchSaver) { SaverScope { true }.save(search) }!!
        assertEquals(search, ActivitySearchSaver.restore(kept))
        assertFalse(search.isEmpty)
    }
}
