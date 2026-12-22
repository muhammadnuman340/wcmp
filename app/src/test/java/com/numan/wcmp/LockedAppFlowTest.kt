package com.numan.wcmp

import android.Manifest
import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.feature.applock.AppLockActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Opens the real activities. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class LockedAppFlowTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val lock = WcmpRepositoryProvider.wcmpLock

    @Before
    fun startLocked() {
        lock.lock()
        phoneHasScreenLock(true)
        // Android grants this one at install. Robolectric does not.
        shadowOf(context as Application).grantPermissions(Manifest.permission.HIDE_OVERLAY_WINDOWS)
        shadowOf(context.getSystemService(PowerManager::class.java)).turnScreenOn(true)
    }

    private fun phoneHasScreenLock(value: Boolean) =
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(value)

    private fun waitFor(text: String) = compose.waitUntil(10_000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun `WCMP opens behind its own lock`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("WCMP is locked")
            compose.onNodeWithText("Apps").assertDoesNotExist()
            compose.onNodeWithText("Turn off").assertDoesNotExist()
        }
    }

    @Test
    fun `WCMP opens once unlocked and locks when the screen turns off`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitFor("WCMP is locked")
            scenario.onActivity { lock.unlock() }
            waitFor("Your apps are not locked")

            shadowOf(context.getSystemService(PowerManager::class.java)).turnScreenOn(false)
            scenario.moveToState(Lifecycle.State.CREATED)
            assertFalse(lock.isUnlocked.value)
        }
    }

    @Test
    fun `without a screen lock Home asks for one first`() {
        phoneHasScreenLock(false)
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("Set a screen lock")
            compose.onNodeWithText("Set a screen lock").assertIsDisplayed()
        }
    }

    @Test
    fun `Allow access explains first and only then opens Android settings`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { lock.unlock() }
            waitFor("Allow access")
            compose.onNodeWithText("Allow access").performScrollTo().performClick()

            waitFor("Allow Accessibility access?")
            scenario.onActivity { assertNotEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, lastStarted(it)?.action) }

            compose.onNodeWithText("Agree").performClick()
            compose.waitForIdle()
            scenario.onActivity { assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, lastStarted(it)?.action) }
        }
    }

    @Test
    fun `every tab opens`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { lock.unlock() }
            waitFor("Your apps are not locked")
            listOf("Apps" to "Search apps", "Activity" to "Not unlocked", "Settings" to "Privacy policy")
                .forEach { (tab, content) ->
                    compose.onAllNodesWithText(tab)[0].performClick()
                    waitFor(content)
                }
        }
    }

    @Test
    fun `going back from the lock screen goes home, not into the app`() {
        ActivityScenario.launch<AppLockActivity>(lockIntent("com.chat", "Messages")).use { scenario ->
            waitFor("Messages is locked")
            scenario.onActivity { activity ->
                activity.onBackPressedDispatcher.onBackPressed()
                val next = lastStarted(activity)!!
                assertEquals(Intent.ACTION_MAIN, next.action)
                assertTrue(next.hasCategory(Intent.CATEGORY_HOME))
                assertTrue(activity.isFinishing)
            }
        }
    }

    @Test
    fun `opening a second locked app asks for that one`() {
        ActivityScenario.launch<AppLockActivity>(lockIntent("com.chat", "Messages")).use { scenario ->
            waitFor("Messages is locked")
            scenario.onActivity {
                InstrumentationRegistry.getInstrumentation()
                    .callActivityOnNewIntent(it, lockIntent("com.bank", "Bank"))
            }
            waitFor("Bank is locked")
            compose.onNode(hasText("Messages is locked")).assertDoesNotExist()
        }
    }

    @Test
    fun `screens cannot be recorded or covered`() {
        listOf(Intent(context, MainActivity::class.java), lockIntent("com.chat", "Messages")).forEach { intent ->
            ActivityScenario.launch<android.app.Activity>(intent).use { scenario ->
                scenario.onActivity {
                    val flags = it.window.attributes.flags
                    assertNotEquals(0, flags and WindowManager.LayoutParams.FLAG_SECURE)
                    assertTrue(it.window.decorView.filterTouchesWhenObscured)
                }
            }
        }
    }

    private fun lastStarted(activity: android.app.Activity): Intent? =
        shadowOf(activity).peekNextStartedActivity()

    private fun lockIntent(packageName: String, name: String) =
        Intent(context, AppLockActivity::class.java)
            .putExtra(AppLockActivity.EXTRA_PACKAGE_NAME, packageName)
            .putExtra(AppLockActivity.EXTRA_APPLICATION_NAME, name)
}
