package com.numan.wcmp.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.numan.wcmp.feature.activity.ActivityScreen
import com.numan.wcmp.feature.activity.Attempt
import com.numan.wcmp.feature.activity.AttemptScreen
import com.numan.wcmp.feature.applock.AppLockScreen
import com.numan.wcmp.feature.applock.LockPrompt
import com.numan.wcmp.feature.apps.AppsScreen
import com.numan.wcmp.feature.apps.AppsUiState
import com.numan.wcmp.feature.home.HomeScreen
import com.numan.wcmp.feature.home.HomeUiState
import com.numan.wcmp.feature.home.LockStatus
import com.numan.wcmp.feature.home.PhoneSetup
import com.numan.wcmp.feature.protectedapps.model.ProtectedApp
import com.numan.wcmp.feature.protectedapps.model.ProtectedAppCategory
import com.numan.wcmp.feature.settings.SettingsScreen
import com.numan.wcmp.feature.settings.SettingsUiState
import com.numan.wcmp.ui.components.AccessibilityDisclosureDialog
import com.numan.wcmp.ui.components.ImageSource
import com.numan.wcmp.ui.components.LocalImageSource
import com.numan.wcmp.ui.components.PhotoResult
import com.numan.wcmp.ui.theme.WcmpTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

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
        Attempt("4", Attempt.Kind.FAILED, "bank", "Bank", time(1, 22, 13), null),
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

    private val on = HomeUiState(LockStatus.ON, lockedCount = 3, latest = attempts[0])

    @Test fun home_on() = shoot("home-on") { Tabs(Tab.HOME) { Home(on) } }
    @Test fun home_on_dark() = shoot("home-on-dark", dark = true) { Tabs(Tab.HOME) { Home(on) } }
    @Test fun home_first_run() = shoot("home-first-run") {
        Tabs(Tab.HOME) { Home(HomeUiState(LockStatus.NEEDS_ACCESS, setup = PhoneSetup(true, false))) }
    }
    @Test fun home_first_run_dark() = shoot("home-first-run-dark", dark = true) {
        Tabs(Tab.HOME) { Home(HomeUiState(LockStatus.NEEDS_ACCESS, setup = PhoneSetup(true, false))) }
    }
    @Test fun home_off() = shoot("home-off") {
        Tabs(Tab.HOME) { Home(HomeUiState(LockStatus.TURNED_OFF, lockedCount = 3, latest = attempts[0])) }
    }
    @Test fun apps() = shoot("apps") { Tabs(Tab.APPS) { AppsScreen(AppsUiState(apps), { _, _ -> }, {}) } }
    @Test fun apps_dark() = shoot("apps-dark", dark = true) {
        Tabs(Tab.APPS) { AppsScreen(AppsUiState(apps), { _, _ -> }, {}) }
    }
    @Test fun activity() = shoot("activity") { Tabs(Tab.ACTIVITY) { ActivityScreen(attempts, {}) } }
    @Test fun activity_dark() = shoot("activity-dark", dark = true) {
        Tabs(Tab.ACTIVITY) { ActivityScreen(attempts, {}) }
    }
    @Test fun activity_empty() = shoot("activity-empty") { Tabs(Tab.ACTIVITY) { ActivityScreen(emptyList(), {}) } }
    @Test fun attempt() = shoot("attempt") { Tabs(Tab.ACTIVITY) { AttemptScreen(attempts[0], {}, {}) } }
    @Test fun attempt_no_photo() = shoot("attempt-no-photo") { Tabs(Tab.ACTIVITY) { AttemptScreen(attempts[3], {}, {}) } }
    @Test fun settings() = shoot("settings") { Tabs(Tab.SETTINGS) { Settings() } }
    @Test fun settings_dark() = shoot("settings-dark", dark = true) { Tabs(Tab.SETTINGS) { Settings() } }
    @Test fun lock() = shoot("lock") { Lock("Messages", LockPrompt.WAITING) }
    @Test fun lock_dark() = shoot("lock-dark", dark = true) { Lock("Messages", LockPrompt.WAITING) }
    @Test fun lock_no_match() = shoot("lock-no-match") { Lock("Gallery", LockPrompt.NO_MATCH) }
    @Test fun lock_no_screen_lock() = shoot("lock-no-screen-lock") { Lock("Bank", LockPrompt.NO_SCREEN_LOCK) }
    @Test fun lock_long_name() = shoot("lock-long-name") {
        Lock("Notes and voice memos for work", LockPrompt.WAITING)
    }

    @Test fun home_large_text() = shoot("home-large-text", fontScale = 2f) { Tabs(Tab.HOME) { Home(on) } }
    @Test fun apps_large_text() = shoot("apps-large-text", fontScale = 2f) {
        Tabs(Tab.APPS) { AppsScreen(AppsUiState(apps), { _, _ -> }, {}) }
    }
    @Test fun lock_large_text() = shoot("lock-large-text", fontScale = 2f) { Lock("Messages", LockPrompt.NO_MATCH) }

    @Test
    @Config(qualifiers = "w900dp-h600dp-land-mdpi")
    fun home_tablet() = shoot("home-tablet") { Tabs(Tab.HOME) { Home(on) } }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land-xhdpi")
    fun lock_sideways() = shoot("lock-sideways") { Lock("Messages", LockPrompt.WAITING) }

    @Composable
    private fun Tabs(tab: Tab, content: @Composable () -> Unit) = TabScaffold(tab, {}, content)

    @Composable
    private fun Home(state: HomeUiState) = HomeScreen(state, {}, {}, {}, {}, {}, {}, {})

    @Composable
    private fun Settings() = SettingsScreen(SettingsUiState(), {}, {}, {}, {}, {}, {})

    @Composable
    private fun Lock(name: String, prompt: LockPrompt) = AppLockScreen(name, prompt, {}, {}, {})

    private fun shoot(
        name: String,
        dark: Boolean = false,
        fontScale: Float = 1f,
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

private const val PHONE = "w360dp-h800dp-xhdpi"
