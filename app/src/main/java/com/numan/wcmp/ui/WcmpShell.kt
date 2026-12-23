package com.numan.wcmp.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.numan.wcmp.R
import com.numan.wcmp.core.access.PhoneAccess
import com.numan.wcmp.core.apps.DeviceImageSource
import com.numan.wcmp.core.problems.Problems
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.domain.watch.WatchReport
import com.numan.wcmp.feature.activity.ActivityFilter
import com.numan.wcmp.feature.activity.ActivityScreen
import com.numan.wcmp.feature.activity.ActivityViewModel
import com.numan.wcmp.feature.activity.Attempt
import com.numan.wcmp.feature.activity.AttemptScreen
import com.numan.wcmp.feature.activity.GapScreen
import com.numan.wcmp.feature.activity.PhotoViewer
import com.numan.wcmp.feature.apps.AppsScreen
import com.numan.wcmp.feature.apps.AppsViewModel
import com.numan.wcmp.feature.health.HealthScreen
import com.numan.wcmp.feature.health.HealthTopic
import com.numan.wcmp.feature.health.HealthViewModel
import com.numan.wcmp.feature.home.HomeScreen
import com.numan.wcmp.feature.home.HomeViewModel
import com.numan.wcmp.feature.search.ActivitySearch
import com.numan.wcmp.feature.search.ActivitySearchSaver
import com.numan.wcmp.feature.search.Found
import com.numan.wcmp.feature.search.SearchScreen
import com.numan.wcmp.feature.search.SearchViewModel
import com.numan.wcmp.feature.settings.SettingsScreen
import com.numan.wcmp.feature.settings.SettingsViewModel
import com.numan.wcmp.feature.watch.ReportScreen
import com.numan.wcmp.ui.components.AccessibilityDisclosureDialog
import com.numan.wcmp.ui.components.ConfirmDialog
import com.numan.wcmp.ui.components.LocalImageSource
import com.numan.wcmp.ui.components.PhoneLockDialog
import kotlinx.coroutines.launch

enum class Tab(@StringRes val label: Int, @DrawableRes val icon: Int) {
    HOME(R.string.tab_home, R.drawable.ic_home),
    APPS(R.string.tab_apps, R.drawable.ic_apps),
    ACTIVITY(R.string.tab_activity, R.drawable.ic_activity),
    SETTINGS(R.string.tab_settings, R.drawable.ic_settings)
}

/** Where the owner is: a tab, the health check, the search, or an entry or report opened from any of them. */
private data class Place(
    val tab: Tab,
    val isHealth: Boolean = false,
    val isSearch: Boolean = false,
    val attemptId: String? = null,
    val reportId: Long? = null
) {
    val key: String get() = "$tab/$isHealth/$isSearch/$attemptId/$reportId"
    val depth: Int get() = (if (isHealth || isSearch) 1 else 0) + (if (attemptId != null || reportId != null) 1 else 0)
}

/** Everything behind the lock: the four tabs and what they open. */
@Composable
fun WcmpShell(
    /** Set when a notification asks for Activity. */
    opensActivity: Boolean = false,
    onOpenedActivity: () -> Unit = {}
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val home: HomeViewModel = viewModel(factory = HomeViewModel.factory(context))
    val apps: AppsViewModel = viewModel(factory = AppsViewModel.factory(context))
    val activity: ActivityViewModel = viewModel(factory = ActivityViewModel.factory(context))
    val settings: SettingsViewModel = viewModel(factory = SettingsViewModel.factory(context))
    val health: HealthViewModel = viewModel(factory = HealthViewModel.factory(context))
    val searching: SearchViewModel = viewModel(factory = SearchViewModel.factory(context))

    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var openAttemptId by rememberSaveable { mutableStateOf<String?>(null) }
    var openReportId by rememberSaveable { mutableStateOf<Long?>(null) }
    var isHealthOpen by rememberSaveable { mutableStateOf(false) }
    var isSearchOpen by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable(stateSaver = ActivitySearchSaver) { mutableStateOf(ActivitySearch()) }
    var activityFilter by rememberSaveable { mutableStateOf(ActivityFilter.NOT_UNLOCKED) }
    var openPhotoId by rememberSaveable { mutableStateOf<String?>(null) }
    var showDisclosure by rememberSaveable { mutableStateOf(false) }
    var showPhoneLockInfo by rememberSaveable { mutableStateOf(false) }
    var showAccessHelp by rememberSaveable { mutableStateOf(false) }
    var hasAskedForAccess by rememberSaveable { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val savedScreens = rememberSaveableStateHolder()
    val appsList = rememberLazyListState()
    val activityList = rememberLazyListState()
    val healthScroll = rememberScrollState()
    val searchList = rememberLazyListState()

    fun refresh() {
        home.refresh()
        settings.refresh()
    }
    LifecycleResumeEffect(Unit) {
        refresh()
        onPauseOrDispose { }
    }
    LaunchedEffect(tab) { if (tab == Tab.ACTIVITY) activity.onOpened() else activity.onLeft() }
    LaunchedEffect(search) { searching.lookFor(search) }
    LaunchedEffect(isHealthOpen) {
        if (!isHealthOpen) health.forgetPhotoCheck()
    }

    var askedForCameraAt by remember { mutableLongStateOf(0L) }
    val cameraRequest = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refresh()
        health.refresh()
        // After two refusals Android answers at once without asking, so only its settings page can help
        val wasNotShown = SystemClock.elapsedRealtime() - askedForCameraAt < 300
        if (!granted && wasNotShown) PhoneAccess.openAppSettings(context)
    }
    val allowCamera = {
        askedForCameraAt = SystemClock.elapsedRealtime()
        cameraRequest.launch(Manifest.permission.CAMERA)
    }

    val phoneLockRequest = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refresh() }

    var askedToNotifyAt by remember { mutableLongStateOf(0L) }
    val notifyRequest = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refresh()
        health.refresh()
        val wasNotShown = SystemClock.elapsedRealtime() - askedToNotifyAt < 300
        if (!granted && wasNotShown) PhoneAccess.openNotificationSettings(context)
    }

    fun allowNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askedToNotifyAt = SystemClock.elapsedRealtime()
            notifyRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            PhoneAccess.openNotificationSettings(context)
        }
    }

    fun copyProblems(report: String) {
        context.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText(resources.getString(R.string.settings_problems), report))
        // Since Android 13 the phone itself shows that something was copied
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            scope.launch { snackbar.showSnackbar(resources.getString(R.string.copied)) }
        }
    }

    fun setLocked(packageName: String, locked: Boolean) {
        apps.setLocked(packageName, locked)
        snackbar.currentSnackbarData?.dismiss()
        if (locked) return
        val name = apps.uiState.value.apps?.firstOrNull { it.packageName == packageName }?.name ?: return
        scope.launch {
            val answer = snackbar.showSnackbar(
                message = resources.getString(R.string.apps_now_open, name),
                actionLabel = resources.getString(R.string.undo),
                duration = SnackbarDuration.Long
            )
            if (answer == SnackbarResult.ActionPerformed) apps.setLocked(packageName, true)
        }
    }

    fun select(next: Tab) {
        if (next == tab && openAttemptId == null && openReportId == null && !isHealthOpen && !isSearchOpen) {
            // Tapping the tab you are on goes back to the top, as in most apps
            scope.launch {
                when (next) {
                    Tab.APPS -> appsList.animateScrollToItem(0)
                    Tab.ACTIVITY -> activityList.animateScrollToItem(0)
                    else -> Unit
                }
            }
        }
        openAttemptId = null
        openReportId = null
        isHealthOpen = false
        isSearchOpen = false
        tab = next
    }

    fun openActivity(filter: ActivityFilter) {
        activityFilter = filter
        isHealthOpen = false
        isSearchOpen = false
        tab = Tab.ACTIVITY
    }

    /** Always from the top, where the things to look at are. Coming back to an open one keeps the place. */
    fun openHealth() {
        isHealthOpen = true
        scope.launch { healthScroll.scrollTo(0) }
    }

    /** Empty, or with a saved one filled in. */
    fun openSearch(filledIn: ActivitySearch) {
        if (!filledIn.isEmpty) searching.setSeen(filledIn)
        search = filledIn
        isSearchOpen = true
        scope.launch { searchList.scrollToItem(0) }
    }

    LaunchedEffect(opensActivity) {
        if (!opensActivity) return@LaunchedEffect
        openPhotoId = null
        openAttemptId = null
        openReportId = null
        openActivity(ActivityFilter.NOT_UNLOCKED)
        onOpenedActivity()
    }

    fun fix(topic: HealthTopic) {
        val state = health.uiState.value ?: return
        when (topic) {
            HealthTopic.SCREEN_LOCK, HealthTopic.ADMINS, HealthTopic.ADVANCED_PROTECTION ->
                PhoneAccess.openScreenLockSettings(context)
            HealthTopic.ACCESS ->
                if (state.phone.isAccessAllowed) PhoneAccess.openAccessibilitySettings(context)
                else showDisclosure = true
            HealthTopic.APP_LOCK -> if (state.isPaused) home.endPause() else home.turnOn()
            HealthTopic.LOCKED_APPS, HealthTopic.SETTINGS_APP -> select(Tab.APPS)
            HealthTopic.BACKGROUND -> PhoneAccess.openAppSettings(context)
            HealthTopic.GAPS -> openActivity(ActivityFilter.NOT_UNLOCKED)
            HealthTopic.CAMERA -> if (state.takesPhotos) allowCamera() else select(Tab.SETTINGS)
            HealthTopic.SAVED_PHOTOS -> health.checkPhotos()
            HealthTopic.NOTIFICATIONS -> if (state.wantsNotifications) allowNotifications() else select(Tab.SETTINGS)
            HealthTopic.USB_DEBUGGING ->
                if (state.phone.showsDeveloperOptions) PhoneAccess.openDeveloperOptions(context)
                else PhoneAccess.openAboutPhone(context)
            HealthTopic.SECURITY_UPDATE -> PhoneAccess.openAboutPhone(context)
            HealthTopic.SCREEN_READERS -> PhoneAccess.openAllAccessibility(context)
            HealthTopic.NOTIFICATION_READERS -> PhoneAccess.openNotificationAccess(context)
        }
    }

    fun stopWatching() = home.stopWatching { openReportId = it }

    fun saveCopy(attempt: Attempt) = activity.saveCopy(attempt) { isSaved ->
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(resources.getString(if (isSaved) R.string.photo_saved else R.string.photo_not_saved))
        }
    }

    BackHandler(
        enabled = openPhotoId != null || openAttemptId != null || openReportId != null || isHealthOpen ||
            isSearchOpen || tab != Tab.HOME
    ) {
        when {
            openPhotoId != null -> openPhotoId = null
            openAttemptId != null -> openAttemptId = null
            openReportId != null -> openReportId = null
            isHealthOpen -> isHealthOpen = false
            isSearchOpen -> isSearchOpen = false
            else -> tab = Tab.HOME
        }
    }

    val images = remember { DeviceImageSource(context.applicationContext, WcmpRepositoryProvider.getPhotoStore(context)) }
    CompositionLocalProvider(LocalImageSource provides images) {
        val attempts by activity.attempts.collectAsStateWithLifecycle()
        val newCount by activity.newCount.collectAsStateWithLifecycle()
        val newSince by activity.newSince.collectAsStateWithLifecycle()

        val reports by activity.reports.collectAsStateWithLifecycle()
        val savedSearches by searching.saved.collectAsStateWithLifecycle()

        // The open entry can disappear, for example after deleting all activity
        LaunchedEffect(attempts, openAttemptId) {
            val loaded = attempts ?: return@LaunchedEffect
            if (openAttemptId != null && loaded.none { it.id == openAttemptId }) openAttemptId = null
        }

        Box {
            // While a photo covers the screen, screen readers must not wander into what is under it
            Box(if (openPhotoId != null) Modifier.clearAndSetSemantics { } else Modifier) {
                TabScaffold(
                    selected = tab,
                    onSelect = ::select,
                    newInActivity = newCount,
                    snackbar = snackbar
                ) {
                    AnimatedContent(
                        targetState = Place(tab, isHealthOpen, isSearchOpen, openAttemptId, openReportId),
                        transitionSpec = { moveBetween(initialState, targetState) },
                        label = "place"
                    ) { place ->
                        savedScreens.SaveableStateProvider(place.key) {
                            if (place.attemptId != null) {
                                // Kept, so an entry being deleted does not go blank on its way out
                                var attempt by remember { mutableStateOf<Attempt?>(null) }
                                attempts?.firstOrNull { it.id == place.attemptId }?.let { attempt = it }
                                attempt?.let { open ->
                                    val gap = open.gap
                                    if (gap != null) {
                                        GapScreen(
                                            entry = open,
                                            gap = gap,
                                            onBack = { openAttemptId = null },
                                            onDelete = {
                                                openAttemptId = null
                                                activity.delete(open)
                                            }
                                        )
                                    } else AttemptScreen(
                                        attempt = open,
                                        onBack = { openAttemptId = null },
                                        onDelete = {
                                            openAttemptId = null
                                            activity.delete(open)
                                        },
                                        onOpenPhoto = { openPhotoId = open.photoId },
                                        onSaveCopy = { saveCopy(open) }
                                    )
                                }
                                return@SaveableStateProvider
                            }
                            if (place.reportId != null) {
                                var report by remember { mutableStateOf<WatchReport?>(null) }
                                reports.firstOrNull { it.id == place.reportId }?.let { report = it }
                                report?.let { open ->
                                    ReportScreen(
                                        report = open,
                                        onBack = { openReportId = null },
                                        onStop = ::stopWatching,
                                        onDelete = {
                                            openReportId = null
                                            activity.deleteReport(open.id)
                                        }
                                    )
                                }
                                return@SaveableStateProvider
                            }
                            if (place.isHealth) {
                                val state by health.uiState.collectAsStateWithLifecycle()
                                HealthScreen(
                                    state = state,
                                    onRefresh = health::refresh,
                                    onFix = ::fix,
                                    onOpenAttempt = { openAttemptId = it.id },
                                    onBack = { isHealthOpen = false },
                                    scroll = healthScroll
                                )
                                return@SaveableStateProvider
                            }
                            if (place.isSearch) {
                                val state by searching.uiState.collectAsStateWithLifecycle()
                                SearchScreen(
                                    search = search,
                                    state = state,
                                    saved = savedSearches,
                                    onChange = { search = it },
                                    onOpenSaved = ::openSearch,
                                    onSave = searching::save,
                                    onForget = searching::forget,
                                    onOpen = {
                                        when (it) {
                                            is Found.Entry -> openAttemptId = it.id
                                            is Found.Moment -> openReportId = it.reportId
                                        }
                                    },
                                    onBack = { isSearchOpen = false },
                                    listState = searchList
                                )
                                return@SaveableStateProvider
                            }
                            when (place.tab) {
                                Tab.HOME -> {
                                    val state by home.uiState.collectAsStateWithLifecycle()
                                    val canBeBlocked = state?.setup?.accessMayBeBlocked == true
                                    HomeScreen(
                                        state = state,
                                        onTurnOn = home::turnOn,
                                        onTurnOff = home::turnOff,
                                        onPause = home::pause,
                                        onEndPause = home::endPause,
                                        onAllowAccess = { showDisclosure = true },
                                        onSetScreenLock = { PhoneAccess.openScreenLockSettings(context) },
                                        onAllowCamera = allowCamera,
                                        onChooseApps = { tab = Tab.APPS },
                                        onOpenAttempt = { openAttemptId = it.id },
                                        onOpenActivity = { openActivity(ActivityFilter.NOT_UNLOCKED) },
                                        onOpenWeek = {
                                            openSearch(
                                                ActivitySearch(
                                                    what = ActivitySearch.What.NOT_IN, since = ActivitySearch.Since.WEEK
                                                )
                                            )
                                        },
                                        onOpenPhotos = { openActivity(ActivityFilter.PHOTOS) },
                                        onStartWatching = home::startWatching,
                                        onStopWatching = ::stopWatching,
                                        onOpenReport = { openReportId = state?.watch?.id },
                                        onOpenSettings = { tab = Tab.SETTINGS },
                                        onOpenHealth = ::openHealth,
                                        onSearch = { openSearch(ActivitySearch()) },
                                        // Only once they have been to Android settings and it is still off
                                        onAccessHelp = if (hasAskedForAccess && canBeBlocked) {
                                            { showAccessHelp = true }
                                        } else null
                                    )
                                }
                                Tab.APPS -> {
                                    val state by apps.uiState.collectAsStateWithLifecycle()
                                    AppsScreen(
                                        state = state,
                                        onSetLocked = ::setLocked,
                                        onRetry = apps::refresh,
                                        listState = appsList
                                    )
                                }
                                Tab.ACTIVITY -> ActivityScreen(
                                    attempts = attempts,
                                    reports = reports,
                                    filter = activityFilter,
                                    onFilter = { activityFilter = it },
                                    onOpen = { openAttemptId = it.id },
                                    onOpenReport = { openReportId = it.id },
                                    newSince = newSince,
                                    listState = activityList,
                                    savedSearches = savedSearches,
                                    onSearch = ::openSearch
                                )
                                Tab.SETTINGS -> {
                                    val state by settings.uiState.collectAsStateWithLifecycle()
                                    SettingsScreen(
                                        state = state,
                                        onOpenHealth = ::openHealth,
                                        onSetTakesPhotos = settings::setTakesPhotos,
                                        onAllowCamera = allowCamera,
                                        onTakeTestPhoto = settings::takeTestPhoto,
                                        onSetTheme = settings::setTheme,
                                        onSetPhotoAfter = settings::setPhotoAfter,
                                        onSetRelockDelay = settings::setRelockDelay,
                                        onSetKeepDays = settings::setKeepDays,
                                        onAddTile = if (PhoneAccess.canOfferTile) {
                                            { PhoneAccess.offerWatchTile(context) }
                                        } else null,
                                        onSetNotifiesTries = { on ->
                                            settings.setNotifiesTries(on)
                                            if (on && !state.canNotify) allowNotifications()
                                        },
                                        onSetNotifiesProtection = { on ->
                                            settings.setNotifiesProtection(on)
                                            if (on && !state.canNotify) allowNotifications()
                                        },
                                        onSetNotifiesNewApps = { on ->
                                            settings.setNotifiesNewApps(on)
                                            if (on && !state.canNotify) allowNotifications()
                                        },
                                        onSetHearsPhoneLock = { on ->
                                            if (on) showPhoneLockInfo = true else settings.stopHearingPhoneLock()
                                        },
                                        onAllowNotifications = ::allowNotifications,
                                        onCopyProblems = ::copyProblems,
                                        onOpenAccessibility = { showDisclosure = true },
                                        onDeleteAll = settings::deleteAllActivity
                                    )
                                }
                            }
                        }
                    }
                }
            }
            AnimatedContent(
                targetState = openPhotoId,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                label = "photo"
            ) { photoId ->
                if (photoId != null) PhotoViewer(photoId, onClose = { openPhotoId = null })
            }
        }
    }

    if (showPhoneLockInfo) {
        PhoneLockDialog(
            onAgree = {
                showPhoneLockInfo = false
                try {
                    phoneLockRequest.launch(PhoneAccess.askForPhoneLock(context))
                } catch (e: ActivityNotFoundException) {
                    // Some phones say that they have this page, and then don't
                    Problems.note("Opening Android's page for device admin apps", e)
                    scope.launch { snackbar.showSnackbar(resources.getString(R.string.phone_lock_no_page)) }
                }
            },
            onDecline = { showPhoneLockInfo = false }
        )
    }

    if (showDisclosure) {
        AccessibilityDisclosureDialog(
            onAgree = {
                showDisclosure = false
                hasAskedForAccess = true
                PhoneAccess.openAccessibilitySettings(context)
            },
            onDecline = { showDisclosure = false }
        )
    }
    if (showAccessHelp) {
        ConfirmDialog(
            title = stringResource(R.string.access_help_title),
            body = stringResource(R.string.access_help_body),
            confirm = stringResource(R.string.open_app_info),
            confirmColor = MaterialTheme.colorScheme.primary,
            onConfirm = {
                showAccessHelp = false
                PhoneAccess.openAppSettings(context)
            },
            onDismiss = { showAccessHelp = false }
        )
    }
}

/** Entries slide in over the list and back out again. Tabs only swap, since none is deeper than another. */
private fun moveBetween(from: Place, to: Place): ContentTransform {
    val opens = from.depth < to.depth
    val closes = from.depth > to.depth
    return when {
        opens -> (fadeIn(tween(200)) + slideInHorizontally(tween(240)) { it / 6 }) togetherWith
            fadeOut(tween(100))
        closes -> fadeIn(tween(200)) togetherWith
            (fadeOut(tween(120)) + slideOutHorizontally(tween(200)) { it / 6 })
        else -> fadeIn(tween(120)) togetherWith fadeOut(tween(60))
    }
}
