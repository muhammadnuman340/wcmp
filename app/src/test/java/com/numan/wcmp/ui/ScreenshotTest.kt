package com.numan.wcmp.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker.CheckLevel
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.checkRoboAccessibility
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckPreset
import com.numan.wcmp.R
import com.numan.wcmp.core.health.PhoneReadings
import com.numan.wcmp.core.health.PhotoCheck
import com.numan.wcmp.core.health.PhotoFault
import com.numan.wcmp.core.health.SpecialApp
import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.domain.evidence.PhotoProblem
import com.numan.wcmp.domain.protection.GapCause
import com.numan.wcmp.domain.protection.LockPause
import com.numan.wcmp.domain.watch.WatchMoment
import com.numan.wcmp.domain.watch.WatchReport
import com.numan.wcmp.feature.activity.ActivityFilter
import com.numan.wcmp.feature.activity.ActivityScreen
import com.numan.wcmp.feature.activity.Attempt
import com.numan.wcmp.feature.activity.AttemptScreen
import com.numan.wcmp.feature.activity.GapScreen
import com.numan.wcmp.feature.activity.PhoneLockTries
import com.numan.wcmp.feature.activity.PhotoViewer
import com.numan.wcmp.feature.activity.ProtectionGap
import com.numan.wcmp.feature.activity.lastSevenDays
import com.numan.wcmp.feature.applock.AppLockScreen
import com.numan.wcmp.feature.applock.LockPrompt
import com.numan.wcmp.feature.apps.AppsScreen
import com.numan.wcmp.feature.apps.AppsUiState
import com.numan.wcmp.feature.health.HealthScreen
import com.numan.wcmp.feature.health.HealthState
import com.numan.wcmp.feature.home.HomeScreen
import com.numan.wcmp.feature.home.HomeUiState
import com.numan.wcmp.feature.home.LockStatus
import com.numan.wcmp.feature.home.PhoneSetup
import com.numan.wcmp.feature.phonelock.PhoneLockPhotoScreen
import com.numan.wcmp.feature.protectedapps.model.ProtectedApp
import com.numan.wcmp.feature.protectedapps.model.ProtectedAppCategory
import com.numan.wcmp.feature.search.ActivitySearch
import com.numan.wcmp.feature.search.Found
import com.numan.wcmp.feature.search.SavedSearchState
import com.numan.wcmp.feature.search.SearchScreen
import com.numan.wcmp.feature.search.SearchUiState
import com.numan.wcmp.feature.search.countApps
import com.numan.wcmp.feature.search.everything
import com.numan.wcmp.feature.search.factsOf
import com.numan.wcmp.feature.settings.SettingsScreen
import com.numan.wcmp.feature.settings.SettingsUiState
import com.numan.wcmp.feature.watch.ReportScreen
import com.numan.wcmp.feature.welcome.WelcomeScreen
import com.numan.wcmp.ui.components.ImageSource
import com.numan.wcmp.ui.components.LocalImageSource
import com.numan.wcmp.ui.components.PhoneLockDialog
import com.numan.wcmp.ui.components.PhotoResult
import com.numan.wcmp.ui.theme.WcmpTheme
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.hamcrest.Matchers
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws every screen to app/build/screens, so changes can be looked at without a phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = PHONE, application = android.app.Application::class)
class ScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    private fun time(daysAgo: Long, hour: Int, minute: Int): Long =
        LocalDate.now().minusDays(daysAgo).atTime(LocalTime.of(hour, minute))
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private val attempts = listOf(
        Attempt("1", Attempt.Kind.FAILED, "chat", "Messages", time(0, 14, 20), "p1"),
        Attempt("2", Attempt.Kind.LEFT, "gallery", "Gallery", time(0, 9, 5), "p2"),
        Attempt("3", Attempt.Kind.UNLOCKED, "bank", "Bank", time(0, 8, 41), null),
        Attempt("4", Attempt.Kind.FAILED, "bank", "Bank", time(1, 22, 13), null, PhotoProblem.CAMERA_FAILED),
        Attempt("5", Attempt.Kind.TEST_PHOTO, null, null, time(6, 18, 2), "p3")
    )

    private val apps = listOf(
        app("bank", "Bank", true, ProtectedAppCategory.FINANCE),
        app("calculator", "Calculator", false),
        app("com.android.settings", "Settings", false),
        app("chat", "Messages", true, ProtectedAppCategory.COMMUNICATION),
        app("clock", "Clock", false),
        app("gallery", "Gallery", true, ProtectedAppCategory.MEDIA),
        app("notes", "Notes and voice memos for work", false),
        app("maps", "Maps", false),
        app("weather", "Weather", false)
    ).sortedBy { it.name }

    private fun app(
        id: String,
        name: String,
        locked: Boolean,
        category: ProtectedAppCategory = ProtectedAppCategory.OTHER
    ) = ProtectedApp(id, name, isProtected = locked, category = category)

    private val lockedApps = listOf("bank", "gallery", "chat")
    private val on = HomeUiState(
        LockStatus.ON, lockedApps, latest = attempts[0], newCount = 2, week = attempts.lastSevenDays(), photoCount = 3,
        canWatch = true
    )
    private val quiet = HomeUiState(LockStatus.ON, lockedApps, week = emptyList<Attempt>().lastSevenDays())

    @Test fun home_on() = shoot("home-on") { Tabs(Tab.HOME) { Home(on) } }
    @Test fun home_on_light() = shoot("home-on-light", dark = false) { Tabs(Tab.HOME) { Home(on) } }
    @Test fun home_first_run() = shoot("home-first-run") {
        Tabs(Tab.HOME) { Home(HomeUiState(LockStatus.NEEDS_ACCESS, setup = PhoneSetup(true, false))) }
    }
    @Test fun home_first_run_light() = shoot("home-first-run-light", dark = false) {
        Tabs(Tab.HOME) { Home(HomeUiState(LockStatus.NEEDS_ACCESS, setup = PhoneSetup(true, false))) }
    }
    @Test fun home_off() = shoot("home-off") {
        Tabs(Tab.HOME) { Home(on.copy(status = LockStatus.TURNED_OFF, newCount = 0)) }
    }
    private val report = WatchReport(
        id = 1,
        startedAt = time(0, 13, 5),
        endedAt = time(0, 14, 40),
        moments = listOf(
            WatchMoment(1, WatchMoment.Kind.UNLOCK, null, null, time(0, 13, 20), null),
            WatchMoment(2, WatchMoment.Kind.APP, "gallery", "Gallery", time(0, 13, 21), 6 * 60_000L),
            WatchMoment(3, WatchMoment.Kind.STAYED_LOCKED, "chat", "Messages", time(0, 13, 28), 9_000L),
            WatchMoment(4, WatchMoment.Kind.APP, "maps", "Maps", time(0, 13, 29), 20_000L),
            WatchMoment(5, WatchMoment.Kind.UNLOCK, null, null, time(0, 14, 2), null),
            WatchMoment(6, WatchMoment.Kind.APP, "clock", "Clock", time(0, 14, 2), 71 * 60_000L)
        )
    )
    private val runningReport = report.copy(endedAt = null)

    private val changes = report.copy(
        moments = listOf(
            WatchMoment(1, WatchMoment.Kind.CHARGER_OUT, null, null, time(0, 13, 19), null),
            WatchMoment(2, WatchMoment.Kind.UNLOCK, null, null, time(0, 13, 20), null),
            WatchMoment(3, WatchMoment.Kind.INSTALLED, "tracker", "Family Tracker", time(0, 13, 24), null),
            WatchMoment(4, WatchMoment.Kind.REMOVED, "maps", "Maps", time(0, 13, 25), null),
            WatchMoment(5, WatchMoment.Kind.SIM_OUT, null, null, time(0, 13, 30), null),
            WatchMoment(6, WatchMoment.Kind.SWITCHED_OFF, null, null, time(0, 13, 31), null),
            WatchMoment(7, WatchMoment.Kind.SWITCHED_ON, null, null, time(0, 13, 40), null),
            WatchMoment(8, WatchMoment.Kind.SIM_IN, null, null, time(0, 13, 41), null),
            WatchMoment(9, WatchMoment.Kind.CHARGER_IN, null, null, time(0, 14, 2), null)
        )
    )
    @Test
    @Config(qualifiers = "w360dp-h1300dp-xhdpi")
    fun report_changes() = shoot("report-changes") { Tabs(Tab.HOME) { ReportScreen(changes, {}, {}, {}) } }
    @Test
    @Config(qualifiers = "w360dp-h1300dp-xhdpi")
    fun report_changes_light() = shoot("report-changes-light", dark = false) {
        Tabs(Tab.HOME) { ReportScreen(changes, {}, {}, {}) }
    }

    private val paused = on.copy(status = LockStatus.PAUSED, pause = LockPause.Pause(time(0, 19, 45)))
    @Test
    @Config(qualifiers = "w360dp-h1500dp-xhdpi")
    fun home_unusual() = shoot("home-unusual") { Tabs(Tab.HOME) { Home(on.copy(usualTries = 1)) } }
    @Test
    @Config(qualifiers = "w360dp-h1500dp-xhdpi")
    fun home_unusual_light() = shoot("home-unusual-light", dark = false) { Tabs(Tab.HOME) { Home(on.copy(usualTries = 0)) } }
    @Test
    @Config(qualifiers = "w360dp-h2600dp-xhdpi")
    fun photo_after_dialog() = shootDialog("photo-after-dialog", open = "Take it after") { Settings(SettingsUiState()) }
    @Test fun pause_dialog() = shootDialog("pause-dialog", open = "Pause") { Tabs(Tab.HOME) { Home(on) } }
    @Test fun phone_lock_dialog() = shootDialog("phone-lock-dialog") { PhoneLockDialog({}, {}) }
    @Test fun phone_lock_dialog_light() = shootDialog("phone-lock-dialog-light", dark = false) { PhoneLockDialog({}, {}) }
    @Test fun home_paused() = shoot("home-paused") { Tabs(Tab.HOME) { Home(paused) } }
    @Test fun home_paused_light() = shoot("home-paused-light", dark = false) {
        Tabs(Tab.HOME) { Home(paused.copy(pause = LockPause.Pause(null))) }
    }

    private val phoneLock = Attempt(
        "pin", Attempt.Kind.PHONE_LOCK, null, null, time(0, 14, 3), "p1",
        phoneLock = PhoneLockTries(4, time(0, 14, 6), unlockedAt = null)
    )
    @Test fun phone_lock_yesterday() = shoot("phone-lock-yesterday") {
        Tabs(Tab.ACTIVITY) {
            AttemptScreen(
                phoneLock.copy(
                    time = time(1, 23, 40), photoId = null, photoProblem = PhotoProblem.NO_SCREEN,
                    phoneLock = PhoneLockTries(3, time(1, 23, 42), time(0, 7, 5))
                ), {}, {}, {}, {}
            )
        }
    }
    @Test fun phone_lock() = shoot("phone-lock") { Tabs(Tab.ACTIVITY) { AttemptScreen(phoneLock, {}, {}, {}, {}) } }
    @Test fun phone_lock_one_try_light() = shoot("phone-lock-one-try-light", dark = false) {
        Tabs(Tab.ACTIVITY) {
            AttemptScreen(
                phoneLock.copy(photoId = null, phoneLock = PhoneLockTries(1, time(0, 14, 3), time(0, 14, 9))), {}, {}, {}, {}
            )
        }
    }
    @Test fun phone_lock_entries() = shoot("phone-lock-entries") {
        Tabs(Tab.ACTIVITY) {
            Activity(listOf(phoneLock, phoneLock.copy(id = "pin2", photoId = null, phoneLock = PhoneLockTries(1, 0, null))) + attempts)
        }
    }
    @Test fun phone_lock_photo() = shoot("phone-lock-photo") { PhoneLockPhotoScreen() }
    @Test fun phone_lock_photo_large_text() = shoot("phone-lock-photo-large-text", fontScale = 2f) { PhoneLockPhotoScreen() }
    @Test fun home_watching() = shoot("home-watching") { Tabs(Tab.HOME) { Home(on.copy(watch = runningReport)) } }
    @Test fun home_watching_light() = shoot("home-watching-light", dark = false) {
        Tabs(Tab.HOME) { Home(on.copy(watch = runningReport)) }
    }
    @Test fun home_watching_blind() = shoot("home-watching-blind") {
        Tabs(Tab.HOME) { Home(on.copy(status = LockStatus.NEEDS_ACCESS, watch = runningReport, canWatch = false)) }
    }
    @Test fun report() = shoot("report") { Tabs(Tab.HOME) { ReportScreen(report, {}, {}, {}) } }
    @Test fun report_light() = shoot("report-light", dark = false) { Tabs(Tab.HOME) { ReportScreen(report, {}, {}, {}) } }
    @Test fun report_running() = shoot("report-running") { Tabs(Tab.HOME) { ReportScreen(runningReport, {}, {}, {}) } }
    @Test fun report_empty() = shoot("report-empty") {
        Tabs(Tab.HOME) { ReportScreen(report.copy(moments = emptyList()), {}, {}, {}) }
    }
    @Test fun report_large_text() = shoot("report-large-text", fontScale = 2f) {
        Tabs(Tab.HOME) { ReportScreen(report, {}, {}, {}) }
    }
    @Test fun photos() = shoot("photos") { Tabs(Tab.ACTIVITY) { Activity(filter = ActivityFilter.PHOTOS) } }
    @Test fun reports() = shoot("reports") {
        Tabs(Tab.ACTIVITY) { Activity(filter = ActivityFilter.REPORTS, reports = listOf(report, report.copy(id = 2, moments = emptyList()))) }
    }
    @Test fun reports_empty() = shoot("reports-empty") { Tabs(Tab.ACTIVITY) { Activity(filter = ActivityFilter.REPORTS) } }
    @Test fun welcome_4() = shoot("welcome-4") { WelcomeScreen({}, startPage = 3) }

    @Test fun home_quiet() = shoot("home-quiet") { Tabs(Tab.HOME, new = 0) { Home(quiet) } }
    @Test fun home_access_blocked() = shoot("home-access-blocked") {
        Tabs(Tab.HOME, new = 0) {
            Home(HomeUiState(LockStatus.NEEDS_ACCESS, setup = PhoneSetup(true, false, true)), onAccessHelp = {})
        }
    }
    @Test fun apps_undo() = shoot("apps-undo") {
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(Unit) { snackbar.showSnackbar("Calculator now opens without a check", "Undo") }
        Tabs(Tab.APPS, snackbar = snackbar) { AppsScreen(AppsUiState(apps), { _, _ -> }, {}) }
    }
    @Test fun apps_undo_light() = shoot("apps-undo-light", dark = false) {
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(Unit) { snackbar.showSnackbar("Calculator now opens without a check", "Undo") }
        Tabs(Tab.APPS, snackbar = snackbar) { AppsScreen(AppsUiState(apps), { _, _ -> }, {}) }
    }
    @Test fun photo_viewer() = shoot("photo-viewer") { PhotoViewer("p1", {}) }
    @Test fun apps() = shoot("apps") { Tabs(Tab.APPS) { AppsScreen(AppsUiState(apps), { _, _ -> }, {}) } }
    @Test fun apps_light() = shoot("apps-light", dark = false) {
        Tabs(Tab.APPS) { AppsScreen(AppsUiState(apps), { _, _ -> }, {}) }
    }
    @Test fun activity() = shoot("activity") { Tabs(Tab.ACTIVITY) { Activity() } }
    @Test fun activity_light() = shoot("activity-light", dark = false) {
        Tabs(Tab.ACTIVITY) { Activity() }
    }
    private val busyLog = List(14) {
        Attempt(
            "s$it", if (it % 3 == 0) Attempt.Kind.LEFT else Attempt.Kind.FAILED, if (it % 4 == 0) "gallery" else "chat",
            if (it % 4 == 0) "Gallery" else "Messages", time(it / 3L, listOf(21, 22, 23, 9)[it % 4], 5 + it), "p$it"
        )
    }
    private val saved = listOf(
        SavedSearchState(ActivitySearch(hours = ActivitySearch.Hours.NIGHT, packageName = "chat", appName = "Messages"), 2),
        SavedSearchState(ActivitySearch(since = ActivitySearch.Since.WEEK, hasPhoto = true))
    )

    @Composable
    private fun Search(
        search: ActivitySearch,
        found: List<Found> = busyLog.filter { it.packageName == "chat" }.map { Found.Entry(it) },
        isSaved: Boolean = false
    ) = Tabs(Tab.ACTIVITY) {
        SearchScreen(
            search, SearchUiState(found, factsOf(found), everything(busyLog, emptyList()).countApps()),
            if (isSaved) saved + SavedSearchState(search) else saved,
            {}, {}, {}, {}, {}, {}
        )
    }

    private val chatAtNight = ActivitySearch(
        "messages", what = ActivitySearch.What.NOT_IN, packageName = "chat", appName = "Messages"
    )

    @Test fun search() = shoot("search") { Search(chatAtNight) }
    // Without words. The checker takes the line around a filled in field for its text
    @Test fun search_light() = shoot("search-light", dark = false) {
        Search(chatAtNight.copy(words = "", hours = ActivitySearch.Hours.NIGHT), isSaved = true)
    }
    @Test fun search_start() = shoot("search-start") { Search(ActivitySearch(), busyLog.map { Found.Entry(it) }) }
    @Test
    @Config(qualifiers = "w360dp-h1500dp-xhdpi")
    fun search_away() = shoot("search-away") {
        Search(ActivitySearch("gallery"), everything(busyLog.filter { it.appName == "Gallery" }, listOf(report)).filter { it.appName == "Gallery" })
    }
    @Test fun search_nothing() = shoot("search-nothing") { Search(ActivitySearch("bank"), emptyList()) }
    @Test
    @Config(qualifiers = "w360dp-h1400dp-xhdpi")
    fun search_large_text() = shoot("search-large-text", fontScale = 2f) { Search(chatAtNight) }
    @Test fun activity_saved_searches() = shoot("activity-saved-searches") {
        Tabs(Tab.ACTIVITY) {
            ActivityScreen(attempts, emptyList(), ActivityFilter.NOT_UNLOCKED, {}, {}, {}, savedSearches = saved)
        }
    }
    @Test fun activity_empty() = shoot("activity-empty") { Tabs(Tab.ACTIVITY) { Activity(entries = emptyList()) } }
    @Test fun attempt() = shoot("attempt") { Tabs(Tab.ACTIVITY) { AttemptScreen(attempts[0], {}, {}, {}, {}) } }
    @Test fun attempt_no_photo() = shoot("attempt-no-photo") { Tabs(Tab.ACTIVITY) { AttemptScreen(attempts[3], {}, {}, {}, {}) } }
    @Test fun attempt_photo_missed() = shoot("attempt-photo-missed", dark = false) {
        Tabs(Tab.ACTIVITY) {
            AttemptScreen(attempts[1].copy(photoId = null, photoProblem = PhotoProblem.SCREEN_GONE), {}, {}, {}, {})
        }
    }
    @Test fun attempt_no_key() = shoot("attempt-no-key") {
        Tabs(Tab.ACTIVITY) { AttemptScreen(attempts[0].copy(photoId = NO_KEY), {}, {}, {}, {}) }
    }
    @Test fun photo_viewer_no_key() = shoot("photo-viewer-no-key") { PhotoViewer(NO_KEY, {}) }
    @Test fun activity_gaps() = shoot("activity-gaps") {
        Tabs(Tab.ACTIVITY) {
            Activity(
                listOf(
                    gap(GapCause.ACCESS_OFF, time(0, 15, 2), null).copy(id = "g1"), attempts[0],
                    gap(GapCause.FOUND_OFF, time(1, 23, 10), time(0, 7, 5)).copy(id = "g2"), attempts[3],
                    gap(GapCause.LOCK_OFF, time(1, 12, 0), time(1, 12, 4)).copy(id = "g3")
                )
            )
        }
    }
    @Test fun gap_open() = shoot("gap-open") {
        val entry = gap(GapCause.ACCESS_OFF, time(0, 15, 2), null)
        Tabs(Tab.ACTIVITY) { GapScreen(entry, entry.gap!!, {}, {}) }
    }
    @Test fun gap_found_light() = shoot("gap-found-light", dark = false) {
        val entry = gap(GapCause.FOUND_OFF, time(1, 23, 10), time(0, 7, 5))
        Tabs(Tab.ACTIVITY) { GapScreen(entry, entry.gap!!, {}, {}) }
    }
    @Test fun gap_large_text() = shoot("gap-large-text", fontScale = 2f) {
        val entry = gap(GapCause.NOT_RUNNING, time(0, 9, 0), time(0, 9, 40))
        Tabs(Tab.ACTIVITY) { GapScreen(entry, entry.gap!!, {}, {}) }
    }
    @Test
    @Config(qualifiers = "w360dp-h2600dp-xhdpi")
    fun settings_whole() = shoot("settings-whole") {
        Tabs(Tab.SETTINGS) {
            Settings(
                SettingsUiState(
                    notifiesTries = true, notifiesProtection = true, canNotify = false, hearsPhoneLock = true, problems = problems
                )
            )
        }
    }
    private val healthy = HealthState(
        phone = PhoneReadings(
            securityUpdate = LocalDate.now().minusMonths(1),
            notificationReaders = listOf(SpecialApp("Watch companion", false), SpecialApp("Digital Wellbeing", true)),
            admins = listOf(SpecialApp("Find My Device", true))
        ),
        lockedApps = setOf("bank", "gallery", "com.android.settings"),
        photos = attempts.filter { it.photoId != null }
    )
    private val unhealthy = healthy.copy(
        phone = healthy.phone.copy(
            isBackgroundRestricted = true,
            canUseCamera = false,
            hasUsbDebugging = true,
            securityUpdate = LocalDate.now().minusMonths(14),
            screenReaders = listOf(SpecialApp("Phone Helper", false))
        ),
        isAccessRunning = false,
        lockedApps = setOf("bank", "gallery"),
        gaps = listOf(gap(GapCause.NOT_RUNNING, time(0, 9, 0), null), gap(GapCause.LOCK_OFF, time(1, 9, 0), time(1, 9, 9))),
        photoCheck = PhotoCheck.Done(setOf("p1", "p2", "p3"), mapOf("p1" to PhotoFault.NO_KEY, "p2" to PhotoFault.DAMAGED))
    )

    @Test
    @Config(qualifiers = "w360dp-h1500dp-xhdpi")
    fun health_advanced_protection() = shoot("health-advanced-protection") {
        Tabs(Tab.HOME) {
            Health(
                healthy.copy(
                    phone = healthy.phone.copy(hasAdvancedProtection = true, androidVersion = 37), isPaused = true
                )
            )
        }
    }
    @Test fun health() = shoot("health") { Tabs(Tab.HOME) { Health(healthy) } }
    @Test fun health_light() = shoot("health-light", dark = false) { Tabs(Tab.HOME) { Health(healthy) } }
    @Test fun health_large_text() = shoot("health-large-text", fontScale = 2f) { Tabs(Tab.HOME) { Health(unhealthy) } }
    @Test
    @Config(qualifiers = "w360dp-h2000dp-xhdpi")
    fun health_whole() = shoot("health-whole") { Tabs(Tab.HOME) { Health(healthy) } }
    @Test
    @Config(qualifiers = "w360dp-h2700dp-xhdpi")
    fun health_to_look_at() = shoot("health-to-look-at") { Tabs(Tab.HOME) { Health(unhealthy) } }
    @Test
    @Config(qualifiers = "w360dp-h2700dp-xhdpi")
    fun health_to_look_at_light() = shoot("health-to-look-at-light", dark = false) {
        Tabs(Tab.HOME) {
            Health(
                unhealthy.copy(
                    phone = unhealthy.phone.copy(
                        hasScreenLock = false, isAccessAllowed = false, canNotify = false, showsDeveloperOptions = false
                    ),
                    isAppLockOn = false, lockedApps = emptySet(), wantsNotifications = true,
                    photoCheck = PhotoCheck.Running(1, 3)
                )
            )
        }
    }
    @Test fun settings() = shoot("settings") { Tabs(Tab.SETTINGS) { Settings() } }
    @Test fun settings_light() = shoot("settings-light", dark = false) { Tabs(Tab.SETTINGS) { Settings() } }
    @Test fun lock() = shoot("lock") { Lock("Messages", LockPrompt.WAITING) }
    @Test fun lock_no_match() = shoot("lock-no-match") { Lock("Gallery", LockPrompt.NO_MATCH) }
    @Test fun lock_no_screen_lock() = shoot("lock-no-screen-lock") { Lock("Bank", LockPrompt.NO_SCREEN_LOCK) }
    @Test fun lock_leaving() = shoot("lock-leaving") {
        Lock("Messages", LockPrompt.LEAVING, isTakingPhoto = true)
    }
    @Test fun lock_no_match_photo_large_text() = shoot("lock-no-match-photo-large-text", fontScale = 2f) {
        Lock("Messages", LockPrompt.NO_MATCH, isTakingPhoto = true)
    }
    @Test fun lock_long_name() = shoot("lock-long-name") {
        Lock("Notes and voice memos for work", LockPrompt.WAITING)
    }

    @Test fun home_large_text() = shoot("home-large-text", fontScale = 2f) { Tabs(Tab.HOME) { Home(on) } }
    @Test fun apps_large_text() = shoot("apps-large-text", fontScale = 2f) {
        Tabs(Tab.APPS) { AppsScreen(AppsUiState(apps), { _, _ -> }, {}) }
    }
    @Test fun activity_large_text() = shoot("activity-large-text", fontScale = 2f) {
        Tabs(Tab.ACTIVITY) { Activity() }
    }
    @Test fun settings_large_text() = shoot("settings-large-text", fontScale = 2f) {
        Tabs(Tab.SETTINGS) { Settings() }
    }
    @Test fun home_first_run_large_text() = shoot("home-first-run-large-text", fontScale = 2f) {
        Tabs(Tab.HOME, new = 0) { Home(HomeUiState(LockStatus.NEEDS_ACCESS, setup = PhoneSetup(true, false))) }
    }
    // Not checked: buttons half hidden under the search field count as too small
    @Test fun apps_scrolled() = shoot("apps-scrolled", check = false) {
        val settingsLocked = apps.map { if (it.name == "Settings") it.copy(isProtected = true) else it }
        Tabs(Tab.APPS) {
            AppsScreen(AppsUiState(settingsLocked), { _, _ -> }, {}, listState = rememberLazyListState(5))
        }
    }
    /** The icon as phones cut it: a circle and a rounded square. */
    @Test
    fun app_icon() = shoot("app-icon", check = false) {
        Row(Modifier.padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            listOf(CircleShape, RoundedCornerShape(30)).forEach { shape ->
                Box(Modifier.size(140.dp).clip(shape), contentAlignment = Alignment.Center) {
                    // The outer edge of an adaptive icon is never shown
                    listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground).forEach {
                        Image(painterResource(it), contentDescription = null, modifier = Modifier.requiredSize(210.dp))
                    }
                }
            }
        }
    }
    @Test fun welcome_1() = shoot("welcome-1") { WelcomeScreen({}) }
    @Test fun welcome_2() = shoot("welcome-2") { WelcomeScreen({}, startPage = 1) }
    @Test fun welcome_3() = shoot("welcome-3") { WelcomeScreen({}, startPage = 2) }
    @Test fun welcome_large_text() = shoot("welcome-large-text", fontScale = 2f) { WelcomeScreen({}) }
    @Test fun attempt_light() = shoot("attempt-light", dark = false) {
        Tabs(Tab.ACTIVITY) { AttemptScreen(attempts[0], {}, {}, {}, {}) }
    }
    @Test fun wcmp_locked_large_text() = shoot("wcmp-locked-large-text", fontScale = 2f) {
        AppLockScreen("WCMP", LockPrompt.WAITING, {}, {}, {})
    }
    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun wcmp_locked_small() = shoot("wcmp-locked-small") { AppLockScreen("WCMP", LockPrompt.NO_MATCH, {}, {}, {}) }
    @Test
    @Config(qualifiers = "w640dp-h360dp-land-xhdpi")
    fun welcome_sideways() = shoot("welcome-sideways") { WelcomeScreen({}) }
    @Test fun wcmp_locked() = shoot("wcmp-locked") { AppLockScreen("WCMP", LockPrompt.WAITING, {}, {}, {}) }
    @Test fun lock_large_text() = shoot("lock-large-text", fontScale = 2f) { Lock("Messages", LockPrompt.NO_MATCH) }

    @Test
    @Config(qualifiers = "w900dp-h600dp-land-mdpi")
    fun home_tablet() = shoot("home-tablet") { Tabs(Tab.HOME) { Home(on) } }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land-xhdpi")
    fun lock_sideways() = shoot("lock-sideways") { Lock("Messages", LockPrompt.WAITING) }

    /** Proves the accessibility checks above can fail at all. */
    @Test
    fun a_bad_screen_is_caught() {
        val error = runCatching {
            shoot("bad-on-purpose", dark = false) {
                Column {
                    Text("Grey on white", color = Color(0xFFDDDDDD))
                    Box(Modifier.size(12.dp).background(Color.Black).clickable { })
                }
            }
        }.exceptionOrNull()
        val message = error?.message.orEmpty()
        listOf("TextContrastCheck", "TouchTargetSizeCheck", "SpeakableTextPresentCheck").forEach {
            assertTrue("$it missed it: $message", it in message)
        }
    }

    @Composable
    private fun Tabs(
        tab: Tab,
        new: Int = 2,
        snackbar: SnackbarHostState = remember { SnackbarHostState() },
        content: @Composable () -> Unit
    ) = TabScaffold(tab, {}, new, snackbar, content)

    @Composable
    private fun Home(state: HomeUiState, onAccessHelp: (() -> Unit)? = null) =
        HomeScreen(state, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, onAccessHelp)

    @Composable
    private fun Activity(
        entries: List<Attempt> = attempts,
        filter: ActivityFilter = ActivityFilter.NOT_UNLOCKED,
        reports: List<WatchReport> = emptyList()
    ) = ActivityScreen(entries, reports, filter, {}, {}, {}, newSince = time(0, 9, 0))

    @Composable
    private fun Settings(state: SettingsUiState = SettingsUiState()) =
        SettingsScreen(state, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})

    @Composable
    private fun Health(state: HealthState) = HealthScreen(state, {}, {}, {}, {})

    private fun gap(cause: GapCause, start: Long, end: Long?) =
        Attempt("gap", Attempt.Kind.NOT_PROTECTED, null, null, start, null, gap = ProtectionGap(cause, end))

    private val problems = listOf(
        SecurityEventEntity(
            id = "1", type = "PROBLEM", severity = "", title = "Taking a photo",
            description = "CameraUnavailableException: The camera is used by another app", trigger = "",
            timestamp = time(0, 14, 20), evidenceCount = 0, duration = 0
        )
    )

    @Composable
    private fun Lock(name: String, prompt: LockPrompt, isTakingPhoto: Boolean = false) =
        AppLockScreen(name, prompt, {}, {}, {}, packageName = name, isTakingPhoto = isTakingPhoto)

    private fun shoot(
        name: String,
        dark: Boolean = true,
        fontScale: Float = 1f,
        check: Boolean = true,
        content: @Composable () -> Unit
    ) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale),
                LocalImageSource provides DrawnImages
            ) {
                WcmpTheme(dark) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() }
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screens/$name.png", RoborazziOptions())
        if (!check) return
        // Touch sizes, contrast, names for screen readers and so on, as in Google's Accessibility Scanner
        compose.onRoot().checkRoboAccessibility(
            RoborazziATFAccessibilityCheckOptions(
                RoborazziATFAccessibilityChecker(AccessibilityCheckPreset.LATEST, Matchers.not(Matchers.anything())),
                CheckLevel.Warning
            )
        )
    }

    /** A dialog has a window of its own. @param open the text on the button that opens it, if it needs one. */
    private fun shootDialog(name: String, dark: Boolean = true, open: String? = null, content: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalImageSource provides DrawnImages) {
                WcmpTheme(dark) { Surface(Modifier.fillMaxSize()) { content() } }
            }
        }
        if (open != null) compose.onNodeWithText(open).performClick()
        compose.onNode(isDialog()).captureRoboImage("build/screens/$name.png", RoborazziOptions())
    }

    /** Stand-ins drawn in code: coloured tiles for apps, a plain figure for photos. */
    private object DrawnImages : ImageSource {
        private val colours = listOf(0xFF2F6F4F, 0xFF7A3E9D, 0xFFB5482A, 0xFF1F5FA8, 0xFF5B5B5B, 0xFFA3327A)

        override suspend fun appIcon(packageName: String): ImageBitmap {
            val bitmap = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colours[packageName.hashCode().mod(colours.size)].toInt()
            }
            Canvas(bitmap).apply {
                drawCircle(72f, 72f, 72f, paint)
                paint.color = 0xFFFFFFFF.toInt()
                drawRoundRect(48f, 48f, 96f, 96f, 14f, 14f, paint)
            }
            return bitmap.asImageBitmap()
        }

        override suspend fun photo(photoId: String, maxSizePx: Int): PhotoResult {
            if (photoId == NO_KEY) return PhotoResult.KeyUnavailable
            val bitmap = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            Canvas(bitmap).apply {
                drawColor(0xFF3D4650.toInt())
                paint.color = 0xFF59636E.toInt()
                drawRect(380f, 0f, 600f, 800f, paint)
                paint.color = 0xFF20262C.toInt()
                drawOval(110f, 560f, 490f, 1100f, paint)
                paint.color = 0xFFC49A7C.toInt()
                drawOval(200f, 260f, 400f, 540f, paint)
                paint.color = 0xFF2B211C.toInt()
                drawArc(190f, 230f, 410f, 470f, 180f, 180f, true, paint)
            }
            return PhotoResult.Ready(bitmap.asImageBitmap())
        }
    }
}

/** A photo whose key the phone does not give. */
private const val NO_KEY = "no-key"
private const val PHONE = "w360dp-h800dp-xhdpi"
