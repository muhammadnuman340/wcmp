package com.numan.wcmp.ui

import android.Manifest
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.numan.wcmp.R
import com.numan.wcmp.core.access.PhoneAccess
import com.numan.wcmp.core.apps.DeviceImageSource
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.feature.activity.ActivityScreen
import com.numan.wcmp.feature.activity.ActivityViewModel
import com.numan.wcmp.feature.activity.AttemptScreen
import com.numan.wcmp.feature.apps.AppsScreen
import com.numan.wcmp.feature.apps.AppsViewModel
import com.numan.wcmp.feature.home.HomeScreen
import com.numan.wcmp.feature.home.HomeViewModel
import com.numan.wcmp.feature.settings.SettingsScreen
import com.numan.wcmp.feature.settings.SettingsViewModel
import com.numan.wcmp.ui.components.AccessibilityDisclosureDialog
import com.numan.wcmp.ui.components.LocalImageSource

enum class Tab(@StringRes val label: Int, @DrawableRes val icon: Int) {
    HOME(R.string.tab_home, R.drawable.ic_home),
    APPS(R.string.tab_apps, R.drawable.ic_apps),
    ACTIVITY(R.string.tab_activity, R.drawable.ic_activity),
    SETTINGS(R.string.tab_settings, R.drawable.ic_settings)
}

/** Everything behind the lock: the four tabs and what they open. */
@Composable
fun WcmpShell() {
    val context = LocalContext.current
    val home: HomeViewModel = viewModel(factory = HomeViewModel.factory(context))
    val apps: AppsViewModel = viewModel(factory = AppsViewModel.factory(context))
    val activity: ActivityViewModel = viewModel(factory = ActivityViewModel.factory(context))
    val settings: SettingsViewModel = viewModel(factory = SettingsViewModel.factory(context))

    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var openAttemptId by rememberSaveable { mutableStateOf<String?>(null) }
    var showDisclosure by rememberSaveable { mutableStateOf(false) }

    fun refresh() {
        home.refresh()
        settings.refresh()
    }
    LifecycleResumeEffect(Unit) {
        refresh()
        onPauseOrDispose { }
    }

    var askedForCameraAt by remember { mutableLongStateOf(0L) }
    val cameraRequest = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refresh()
        // After two refusals Android answers at once without asking, so only its settings page can help
        val wasNotShown = SystemClock.elapsedRealtime() - askedForCameraAt < 300
        if (!granted && wasNotShown) PhoneAccess.openAppSettings(context)
    }
    val allowCamera = {
        askedForCameraAt = SystemClock.elapsedRealtime()
        cameraRequest.launch(Manifest.permission.CAMERA)
    }

    BackHandler(enabled = openAttemptId != null || tab != Tab.HOME) {
        if (openAttemptId != null) openAttemptId = null else tab = Tab.HOME
    }

    val images = remember { DeviceImageSource(context.applicationContext, WcmpRepositoryProvider.getPhotoStore(context)) }
    CompositionLocalProvider(LocalImageSource provides images) {
        val attempts by activity.attempts.collectAsStateWithLifecycle()
        val openAttempt = openAttemptId?.let { id -> attempts?.firstOrNull { it.id == id } }

        TabScaffold(
            selected = tab,
            onSelect = {
                openAttemptId = null
                tab = it
            }
        ) {
            if (openAttempt != null) {
                AttemptScreen(
                    attempt = openAttempt,
                    onBack = { openAttemptId = null },
                    onDelete = {
                        openAttemptId = null
                        activity.delete(openAttempt)
                    }
                )
                return@TabScaffold
            }
            when (tab) {
                Tab.HOME -> {
                    val state by home.uiState.collectAsStateWithLifecycle()
                    HomeScreen(
                        state = state,
                        onTurnOn = home::turnOn,
                        onTurnOff = home::turnOff,
                        onAllowAccess = { showDisclosure = true },
                        onSetScreenLock = { PhoneAccess.openScreenLockSettings(context) },
                        onAllowCamera = allowCamera,
                        onChooseApps = { tab = Tab.APPS },
                        onOpenAttempt = { openAttemptId = it.id }
                    )
                }
                Tab.APPS -> {
                    val state by apps.uiState.collectAsStateWithLifecycle()
                    AppsScreen(state, onSetLocked = apps::setLocked, onRetry = apps::refresh)
                }
                Tab.ACTIVITY -> ActivityScreen(attempts, onOpen = { openAttemptId = it.id })
                Tab.SETTINGS -> {
                    val state by settings.uiState.collectAsStateWithLifecycle()
                    SettingsScreen(
                        state = state,
                        onSetTakesPhotos = settings::setTakesPhotos,
                        onAllowCamera = allowCamera,
                        onTakeTestPhoto = settings::takeTestPhoto,
                        onSetTheme = settings::setTheme,
                        onOpenAccessibility = { showDisclosure = true },
                        onDeleteAll = settings::deleteAllActivity
                    )
                }
            }
        }
    }

    if (showDisclosure) {
        AccessibilityDisclosureDialog(
            onAgree = {
                showDisclosure = false
                PhoneAccess.openAccessibilitySettings(context)
            },
            onDecline = { showDisclosure = false }
        )
    }
}
