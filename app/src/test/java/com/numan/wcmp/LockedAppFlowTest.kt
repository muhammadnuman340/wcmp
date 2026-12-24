package com.numan.wcmp

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.numan.wcmp.core.evidence.CameraScreen
import com.numan.wcmp.core.monitoring.AccessibilityForegroundMonitor
import com.numan.wcmp.core.monitoring.WcmpAccessibilityService
import com.numan.wcmp.core.security.AndroidWcmpAuthenticatorTest
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.data.local.apps.DefaultInstalledAppDataSource
import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.domain.evidence.EvidenceCaptureCoordinator
import com.numan.wcmp.domain.evidence.EvidenceCaptureRequest
import com.numan.wcmp.domain.evidence.EvidenceCaptureResult
import com.numan.wcmp.domain.protection.AppLockState
import com.numan.wcmp.domain.security.ForegroundApp
import com.numan.wcmp.feature.applock.AppLockActivity
import com.numan.wcmp.feature.vault.model.VaultCategory
import com.numan.wcmp.feature.vault.model.VaultEvidence
import com.numan.wcmp.feature.vault.model.VaultEvidenceType
import com.numan.wcmp.feature.watch.WatchTileService
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowActivity
import org.robolectric.shadows.ShadowBiometricManager
import org.robolectric.util.ReflectionHelpers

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
        runBlocking { WcmpRepositoryProvider.getSecurityRepository(context).setWelcomeSeen() }
        // Android grants this one at install. Robolectric does not.
        shadowOf(context as Application).grantPermissions(Manifest.permission.HIDE_OVERLAY_WINDOWS)
        shadowOf(context.getSystemService(PowerManager::class.java)).turnScreenOn(true)
    }

    private fun phoneHasScreenLock(value: Boolean) =
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(value)

    private fun phoneHasFingerprint(value: Boolean) =
        Shadow.extract<ShadowBiometricManager>(context.getSystemService(BiometricManager::class.java))
            .setCanAuthenticate(value)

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

    private fun turnScreenOffAndOn() {
        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** Found on a virtual phone: coming back within 30 seconds never asked, even with the screen off in between. */
    @Test
    fun `turning the screen off locks WCMP that was left a moment ago`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { lock.unlock() }
            waitFor("Your apps are not locked")
            scenario.moveToState(Lifecycle.State.CREATED)
            assertTrue("Only a short trip away", lock.isUnlocked.value)

            turnScreenOffAndOn()
            scenario.moveToState(Lifecycle.State.RESUMED)
            waitFor("WCMP is locked")
        }
    }

    /** A slow phone tells WCMP that it is out of sight when the screen is already on again. */
    @Test
    fun `turning the screen off and on quickly locks WCMP and asks again`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { lock.unlock() }
            waitFor("Your apps are not locked")
            turnScreenOffAndOn()
            waitFor("WCMP is locked")
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            compose.waitForIdle()
            assertFalse(lock.isUnlocked.value)
            compose.onNodeWithText("WCMP is locked").assertIsDisplayed()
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
            listOf("Apps" to "Search apps", "Activity" to "Tries", "Settings" to "Privacy policy")
                .forEach { (tab, content) ->
                    compose.onAllNodesWithText(tab)[0].performClick()
                    waitFor(content)
                }
        }
    }

    @Test
    fun `the welcome comes after unlocking, once`() {
        val settings = WcmpRepositoryProvider.getSecurityRepository(context)
        runBlocking { settings.setWelcomeSeen(false) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitFor("WCMP is locked")
            compose.onNodeWithText("Know who checked your phone").assertDoesNotExist()
            scenario.onActivity { lock.unlock() }
            waitFor("Know who checked your phone")
            compose.onNodeWithText("Next").performClick()
            waitFor("See who it was")
            compose.onNodeWithText("Skip").performClick()
            waitFor("Your apps are not locked")
        }
        assertTrue(runBlocking { settings.welcomeSeen.first() })
    }

    @Test
    fun `tabs keep the search, also after WCMP locks and unlocks`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { lock.unlock() }
            waitFor("Your apps are not locked")
            compose.onAllNodesWithText("Apps")[0].performClick()
            waitFor("Search apps")
            compose.onNode(hasSetTextAction()).performTextInput("zzz")
            waitFor("No app called “zzz”")

            compose.onAllNodesWithText("Settings")[0].performClick()
            waitFor("Privacy policy")
            compose.onAllNodesWithText("Apps")[0].performClick()
            waitFor("No app called “zzz”")

            scenario.onActivity { lock.lock() }
            waitFor("WCMP is locked")
            compose.onNodeWithText("No app called “zzz”").assertDoesNotExist()
            scenario.onActivity { lock.unlock() }
            waitFor("No app called “zzz”")
        }
    }

    @Test
    fun `a search in Activity can be saved, opened again and removed`() {
        val security = WcmpRepositoryProvider.getSecurityRepository(context)
        fun entry(id: String, type: String, app: String) = SecurityEventEntity(
            id = id, type = type, severity = "", title = "", description = "", trigger = "", packageName = "com.$app",
            applicationLabel = app, timestamp = System.currentTimeMillis(), evidenceCount = 0, duration = 0
        )
        runBlocking {
            security.insertSecurityEvent(entry("a", "AUTHENTICATION_FAILED", "Mail"))
            security.insertSecurityEvent(entry("b", "AUTHENTICATION_FAILED", "Photos"))
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { lock.unlock() }
                waitFor("Settings")
                compose.onNodeWithText("Activity").performClick()
                waitFor("Failed to unlock Mail")
                compose.onNodeWithContentDescription("Search").performClick()
                waitFor("What happened")
                compose.onNode(hasSetTextAction()).performTextInput("mail")
                waitFor("1 entry")
                compose.onNodeWithText("Failed to unlock Photos").assertDoesNotExist()
                compose.onNodeWithText("What happened").performClick()
                compose.onNodeWithText("Got in").performClick()
                waitFor("Nothing found")
                compose.onNodeWithText("Got in").performClick()
                compose.onNodeWithText("Any").performClick()
                waitFor("1 entry")
                compose.onNodeWithText("Save this search").performClick()
                waitFor("Remove from saved searches")

                compose.onNodeWithContentDescription("Back").performClick()
                waitFor("Failed to unlock Photos")
                compose.onNodeWithText("“mail”").performClick()
                waitFor("1 entry")
                compose.onNodeWithText("Remove from saved searches").performClick()
                waitFor("Save this search")
                compose.onNodeWithContentDescription("Back").performClick()
                waitFor("Failed to unlock Photos")
                compose.onNodeWithText("“mail”").assertDoesNotExist()
            }
        } finally {
            runBlocking { security.deleteAllSecurityEvents() }
        }
    }

    @Test
    fun `the week on Home opens as a report`() {
        val security = WcmpRepositoryProvider.getSecurityRepository(context)
        runBlocking {
            security.insertSecurityEvent(
                SecurityEventEntity(
                    id = "week", type = "AUTHENTICATION_FAILED", severity = "", title = "", description = "",
                    trigger = "", packageName = "com.mail", applicationLabel = "Mail",
                    timestamp = System.currentTimeMillis(), evidenceCount = 0, duration = 0
                )
            )
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { lock.unlock() }
                waitFor("1 try that didn't get in.")
                compose.onNodeWithText("1 try that didn't get in.").performScrollTo().performClick()
                waitFor("1 entry")
                compose.onNodeWithText("Didn't get in").assertExists()
                compose.onNodeWithContentDescription("Back").performClick()
                waitFor("1 try that didn't get in.")
            }
        } finally {
            runBlocking { security.deleteAllSecurityEvents() }
        }
    }

    @Test
    fun `the number of wrong tries before a photo can be chosen`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            shadowOf(context as Application).grantPermissions(Manifest.permission.CAMERA)
            scenario.onActivity { lock.unlock() }
            waitFor("Your apps are not locked")
            compose.onAllNodesWithText("Settings")[0].performClick()
            waitFor("Take it after")
            compose.onNodeWithText("Take it after").performScrollTo().performClick()
            compose.onNodeWithText("3 wrong tries").performClick()
            compose.onNode(isDialog()).assertDoesNotExist()
            compose.waitUntil(10_000) { WcmpRepositoryProvider.photoAfter == 3 }
            waitFor("3 wrong tries")
            compose.onNodeWithText("Take it after").performClick()
            compose.onNode(hasText("2 wrong tries") and hasAnyAncestor(isDialog())).performClick()
            compose.onNode(isDialog()).assertDoesNotExist()
            compose.waitUntil(10_000) { WcmpRepositoryProvider.photoAfter == 2 }
        }
    }

    @Test
    fun `switching an app off can be undone`() {
        install("com.example.chat", "Chatter")
        val apps = WcmpRepositoryProvider.getProtectedAppsRepository(context)
        fun isLocked() = runBlocking { apps.observeProtectedAppsOnly().first() }.any { it.name == "Chatter" }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { lock.unlock() }
            waitFor("Your apps are not locked")
            compose.onAllNodesWithText("Apps")[0].performClick()
            waitFor("Chatter")
            compose.onNodeWithText("Chatter").performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText("Chatter") and isOn()).fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(isLocked())

            compose.onNodeWithText("Chatter").performClick()
            waitFor("Chatter now opens without a check")
            compose.waitUntil(10_000) { !isLocked() }

            compose.onNodeWithText("Undo").performClick()
            compose.waitUntil(10_000) { isLocked() }
        }
    }

    @Test
    fun `a new try is marked until Activity has been opened`() {
        val security = WcmpRepositoryProvider.getSecurityRepository(context)
        val event = SecurityEventEntity(
            id = "new-try", type = "AUTHENTICATION_FAILED", severity = "HIGH", title = "", description = "",
            trigger = "", packageName = "com.chat", applicationLabel = "Messages",
            timestamp = System.currentTimeMillis(), evidenceCount = 0, duration = 0
        )
        runBlocking { security.insertSecurityEvent(event) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { lock.unlock() }
                waitFor("1 new try")
                compose.onNodeWithContentDescription("1 new", useUnmergedTree = true).assertExists()

                compose.onAllNodesWithText("Activity")[0].performClick()
                waitFor("New")
                compose.onNodeWithText("Failed to unlock Messages").performClick()
                waitFor("Delete")
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                waitFor("New")

                compose.onAllNodesWithText("Home")[0].performClick()
                waitFor("Latest try")
            }
        } finally {
            runBlocking { security.deleteSecurityEvent(event.id) }
        }
    }

    @Test
    fun `the health check finds a lost photo, and follows Android's settings`() {
        val security = WcmpRepositoryProvider.getSecurityRepository(context)
        val resolver = context.contentResolver
        val lost = VaultEvidence(
            id = "lost", title = "", type = VaultEvidenceType.PHOTO, relatedEvent = "MANUAL_TEST", timestamp = "1000",
            size = "", category = VaultCategory.PHOTOS
        )
        runBlocking { security.insertVaultEvidence(lost) }
        Settings.Global.putInt(resolver, Settings.Global.ADB_ENABLED, 1)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { lock.unlock() }
                waitFor("Your apps are not locked")
                compose.onAllNodesWithText("Settings")[0].performClick()
                waitFor("Health check")
                compose.onNodeWithText("Health check").performClick()
                waitFor("USB debugging is on")
                waitFor("1 saved photo")

                compose.onNodeWithText("Check them now", substring = true).performScrollTo().performClick()
                waitFor("1 saved photo doesn't open")
                compose.onNodeWithText("Test photo", substring = true).performScrollTo().performClick()
                waitFor("Delete")
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                waitFor("1 saved photo doesn't open")

                // The page to turn it off is hidden, and About phone is where it can be shown again
                fun follow(page: String) {
                    compose.onNodeWithText("USB debugging is on", substring = true).performScrollTo().performClick()
                    compose.waitForIdle()
                    scenario.onActivity { assertEquals(page, lastStarted(it)?.action) }
                }
                follow(Settings.ACTION_DEVICE_INFO_SETTINGS)
                Settings.Global.putInt(resolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 1)
                scenario.moveToState(Lifecycle.State.CREATED)
                scenario.moveToState(Lifecycle.State.RESUMED)
                waitFor("Open Developer options")
                follow(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)

                // They turn it off there and come back
                Settings.Global.putInt(resolver, Settings.Global.ADB_ENABLED, 0)
                scenario.moveToState(Lifecycle.State.CREATED)
                scenario.moveToState(Lifecycle.State.RESUMED)
                waitFor("USB debugging is off")
                waitFor("1 saved photo doesn't open")

                // The next time is a new look, from the top. Leaving WCMP while it is open must not change that
                compose.onNodeWithText("Other apps with special access").performScrollTo()
                compose.waitForIdle()
                compose.onNodeWithText("This is what Android tells WCMP", substring = true).assertIsNotDisplayed()
                scenario.moveToState(Lifecycle.State.CREATED)
                // Android does this each time, and Robolectric does not
                scenario.onActivity {
                    InstrumentationRegistry.getInstrumentation().callActivityOnSaveInstanceState(it, Bundle())
                }
                scenario.moveToState(Lifecycle.State.RESUMED)
                compose.waitForIdle()
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                waitFor("Privacy policy")
                compose.onNodeWithText("Health check").performClick()
                waitFor("Check them now")
                compose.onNodeWithText("This is what Android tells WCMP", substring = true).assertIsDisplayed()
            }
        } finally {
            Settings.Global.putInt(resolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0)
            Settings.Global.putInt(resolver, Settings.Global.ADB_ENABLED, 0)
            runBlocking { security.deleteVaultEvidence("lost") }
        }
    }

    @Test
    fun `a notification opens Activity, but only after unlocking`() {
        val fromNotification = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPENS_ACTIVITY, true)
        ActivityScenario.launch<MainActivity>(fromNotification).use { scenario ->
            waitFor("WCMP is locked")
            compose.onNodeWithText("Tries").assertDoesNotExist()
            scenario.onActivity { lock.unlock() }
            waitFor("Tries")
        }
    }

    @Test
    fun `only apps that can be opened are listed`() {
        install("com.example.chat", "Chatter")
        shadowOf(context.packageManager).installPackage(PackageInfo().apply {
            packageName = "com.example.systempart"
            applicationInfo = ApplicationInfo().apply { packageName = "com.example.systempart" }
        })
        val names = DefaultInstalledAppDataSource(context).getInstalledApps().map { it.packageName }
        assertTrue("com.example.chat" in names)
        assertFalse("com.example.systempart" in names)
        assertFalse(context.packageName in names)
    }

    @Test
    fun `watching the phone ends in a report of what was opened`() {
        install("com.example.snaps", "Snaps")
        val watcher = WcmpRepositoryProvider.getPhoneWatcher(context)
        runBlocking { watcher.deleteAll() }
        AccessibilityForegroundMonitor.onServiceConnected()
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { lock.unlock() }
                waitFor("Leaving your phone?")
                compose.onNodeWithText("Watch my phone").performScrollTo().performClick()
                waitFor("Nothing has happened.")

                // Someone else picks up the phone
                AccessibilityForegroundMonitor.onScreenOff()
                AccessibilityForegroundMonitor.onPhoneUnlocked()
                AccessibilityForegroundMonitor.onForegroundPackageChanged("com.example.snaps")
                AccessibilityForegroundMonitor.onForegroundPackageChanged(context.packageName)
                waitFor("Unlocked 1 time. 1 app opened.")

                compose.onNodeWithText("Stop").performScrollTo().performClick()
                waitFor("While you were away")
                waitFor("Snaps opened")
                waitFor("Phone unlocked")

                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                waitFor("Leaving your phone?")
                compose.onAllNodesWithText("Activity")[0].performClick()
                waitFor("Reports")
                compose.onNodeWithText("Reports").performClick()
                waitFor("Unlocked 1 time. 1 app opened.")
            }
        } finally {
            AccessibilityForegroundMonitor.onServiceDisconnected()
            runBlocking { watcher.deleteAll() }
        }
    }

    @Test
    fun `the quick settings button starts watching`() {
        val watcher = WcmpRepositoryProvider.getPhoneWatcher(context)
        runBlocking { watcher.deleteAll() }
        val button = Robolectric.buildService(WatchTileService::class.java).create().get()
        AccessibilityForegroundMonitor.onServiceConnected()
        try {
            button.onClick()
            waitOffScreen { runBlocking { watcher.running.first() } != null }
        } finally {
            AccessibilityForegroundMonitor.onServiceDisconnected()
            runBlocking { watcher.deleteAll() }
        }
    }

    /** For work without a screen, where there is nothing for the compose rule to wait on. */
    private fun waitOffScreen(condition: () -> Boolean) {
        repeat(200) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(20)
        }
        fail("Did not happen in time")
    }

    /** Puts an app with a launcher icon on the pretend phone. */
    private fun install(packageName: String, label: String) {
        val component = ComponentName(packageName, "$packageName.Main")
        val launcher = IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        shadowOf(context.packageManager).apply {
            installPackage(PackageInfo().apply {
                this.packageName = packageName
                applicationInfo = ApplicationInfo().apply {
                    this.packageName = packageName
                    name = label
                    nonLocalizedLabel = label
                }
            })
            addActivityIfNotPresent(component)
            addIntentFilterForActivity(component, launcher)
        }
    }

    @Test
    fun `going back from the lock screen goes home, not into the app`() {
        lateinit var screen: AppLockActivity
        ActivityScenario.launch<AppLockActivity>(lockIntent("com.chat", "Messages")).use { scenario ->
            waitFor("Messages is locked")
            scenario.onActivity { activity ->
                screen = activity
                activity.onBackPressedDispatcher.onBackPressed()
            }
            waitOffScreen { screen.isFinishing }
            val next = lastStarted(screen)!!
            assertEquals(Intent.ACTION_MAIN, next.action)
            assertTrue(next.hasCategory(Intent.CATEGORY_HOME))
        }
    }

    /** Android 10 can make the lock screen wait. Until it is there, WCMP has to cover the app in another way. */
    @Test
    fun `an app waits for its lock screen until that has drawn itself`() {
        val controller = WcmpRepositoryProvider.getAppLockController(context)
        fun open() = controller.onProtectedAppAccessed(ForegroundApp("com.chat", "Messages"))
        fun waits() = controller.awaitedLock.value?.packageName == "com.chat"
        try {
            open()
            waitOffScreen { waits() }
            ActivityScenario.launch<AppLockActivity>(lockIntent("com.chat", "Messages")).use { scenario ->
                waitFor("Messages is locked")
                waitOffScreen { !waits() }
                open()
                repeat(20) {
                    shadowOf(Looper.getMainLooper()).idle()
                    Thread.sleep(10)
                }
                assertFalse("The lock screen is there already", waits())

                scenario.moveToState(Lifecycle.State.STARTED)
                open()
                waitOffScreen { waits() }
            }
        } finally {
            controller.lockAll()
        }
        assertFalse(waits())
    }

    /** Android refuses the camera once no screen of WCMP is showing. */
    @Test
    fun `the lock screen stays until the camera is done with someone who gives up`() {
        val screenWasThere = mutableListOf<Boolean>()
        var screen: AppLockActivity? = null
        withCamera({
            delay(400)
            screenWasThere += screen?.isFinishing == false
            EvidenceCaptureResult.RejectedByPolicy
        }) {
            ActivityScenario.launch<AppLockActivity>(lockIntent("com.chat", "Messages")).use { scenario ->
                waitFor("Messages is locked")
                scenario.onActivity {
                    screen = it
                    it.onBackPressedDispatcher.onBackPressed()
                }
                waitOffScreen { screenWasThere.isNotEmpty() && screen!!.isFinishing }
                assertEquals(listOf(true), screenWasThere)
                assertTrue(lastStarted(screen!!)!!.hasCategory(Intent.CATEGORY_HOME))
            }
        }
    }

    @Test
    fun `the lock screen says so while it takes a photo`() {
        val photoIsDone = CompletableDeferred<Unit>()
        withCamera({
            CameraScreen.whileTakingPhoto { photoIsDone.await() }
            EvidenceCaptureResult.RejectedByPolicy
        }) {
            ActivityScenario.launch<AppLockActivity>(lockIntent("com.chat", "Messages")).use { scenario ->
                waitFor("Messages is locked")
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                waitFor("Taking a photo")
                waitFor("Going back")
                compose.onNodeWithText("Unlock").assertDoesNotExist()
                photoIsDone.complete(Unit)
            }
        }
    }

    @Test
    fun `someone who left during the photo is not pulled back, and the app stays covered`() {
        val photoIsDone = CompletableDeferred<Unit>()
        var isSaved = false
        withCamera({
            photoIsDone.await()
            isSaved = true
            EvidenceCaptureResult.RejectedByPolicy
        }) {
            ActivityScenario.launch<AppLockActivity>(lockIntent("com.chat", "Messages")).use { scenario ->
                waitFor("Messages is locked")
                lateinit var screen: AppLockActivity
                scenario.onActivity {
                    screen = it
                    it.onBackPressedDispatcher.onBackPressed()
                }
                scenario.moveToState(Lifecycle.State.CREATED)
                photoIsDone.complete(Unit)
                waitOffScreen { isSaved }
                repeat(20) {
                    shadowOf(Looper.getMainLooper()).idle()
                    Thread.sleep(10)
                }
                assertFalse(screen.isFinishing)
                assertNotEquals(true, lastStarted(screen)?.hasCategory(Intent.CATEGORY_HOME))

                scenario.moveToState(Lifecycle.State.RESUMED)
                waitFor("Messages is locked")
            }
        }
    }

    /** Found on a virtual phone: whoever opened the app again was sent to the home screen. */
    @Test
    fun `opening the app again during the photo asks again, and does not send anyone away`() {
        val photoIsDone = CompletableDeferred<Unit>()
        var isSaved = false
        withCamera({
            photoIsDone.await()
            isSaved = true
            EvidenceCaptureResult.RejectedByPolicy
        }) {
            ActivityScenario.launch<AppLockActivity>(lockIntent("com.chat", "Messages")).use { scenario ->
                waitFor("Messages is locked")
                lateinit var screen: AppLockActivity
                scenario.onActivity {
                    screen = it
                    it.onBackPressedDispatcher.onBackPressed()
                }
                waitFor("Going back")
                scenario.moveToState(Lifecycle.State.CREATED)
                scenario.onActivity {
                    InstrumentationRegistry.getInstrumentation()
                        .callActivityOnNewIntent(it, lockIntent("com.chat", "Messages"))
                }
                scenario.moveToState(Lifecycle.State.RESUMED)
                photoIsDone.complete(Unit)
                waitOffScreen { isSaved }
                repeat(20) {
                    shadowOf(Looper.getMainLooper()).idle()
                    Thread.sleep(10)
                }
                assertFalse(screen.isFinishing)
                compose.onNodeWithText("Going back").assertDoesNotExist()
            }
        }
    }

    /** Found on a virtual phone: a slow one says too late that Home was pressed during the photo. */
    @Test
    fun `being back before the phone put the lock screen away asks again`() = openAgainDuringPhoto(wasElsewhere = true)

    @Test
    fun `the locked app opening one more window does not keep anyone who is leaving`() =
        openAgainDuringPhoto(wasElsewhere = false)

    private fun openAgainDuringPhoto(wasElsewhere: Boolean) {
        val photoIsDone = CompletableDeferred<Unit>()
        var isSaved = false
        withCamera({
            photoIsDone.await()
            isSaved = true
            EvidenceCaptureResult.RejectedByPolicy
        }) {
            ActivityScenario.launch<AppLockActivity>(lockIntent("com.chat", "Messages")).use { scenario ->
                waitFor("Messages is locked")
                lateinit var screen: AppLockActivity
                scenario.onActivity {
                    screen = it
                    it.onBackPressedDispatcher.onBackPressed()
                }
                waitFor("Going back")
                val controller = WcmpRepositoryProvider.getAppLockController(context)
                controller.onProtectedAppsLeft(ForegroundApp(context.packageName))
                if (wasElsewhere) controller.onProtectedAppsLeft(ForegroundApp("launcher"))
                shadowOf(Looper.getMainLooper()).idle()
                // Paused, but never stopped
                scenario.moveToState(Lifecycle.State.STARTED)
                scenario.onActivity {
                    InstrumentationRegistry.getInstrumentation()
                        .callActivityOnNewIntent(it, lockIntent("com.chat", "Messages"))
                }
                scenario.moveToState(Lifecycle.State.RESUMED)
                photoIsDone.complete(Unit)
                waitOffScreen { isSaved }
                repeat(20) {
                    shadowOf(Looper.getMainLooper()).idle()
                    Thread.sleep(10)
                }
                assertEquals(!wasElsewhere, screen.isFinishing)
                assertEquals(!wasElsewhere, lastStarted(screen)?.hasCategory(Intent.CATEGORY_HOME) == true)
            }
        }
    }

    /**
     * Found on a virtual phone. Android 10 shows its PIN screen over ours, so ours coming back by
     * itself straight away does not mean that someone left. On newer phones it does.
     */
    @Test
    fun `coming back over Android 10's PIN screen is not a try, leaving and coming back is`() {
        val security = WcmpRepositoryProvider.getSecurityRepository(context)
        fun entries() = runBlocking { security.observeSecurityEvents().first() }.size

        fun comeBackAt(sdk: Int) =
            ActivityScenario.launch<AppLockActivity>(lockIntent("com.chat", "Messages")).use { scenario ->
                waitFor("Messages is locked")
                scenario.moveToState(Lifecycle.State.CREATED)
                val realSdk = Build.VERSION.SDK_INT
                scenario.onActivity {
                    ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", sdk)
                    try {
                        InstrumentationRegistry.getInstrumentation()
                            .callActivityOnNewIntent(it, lockIntent("com.chat", "Messages"))
                    } finally {
                        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", realSdk)
                    }
                }
                repeat(30) {
                    shadowOf(Looper.getMainLooper()).idle()
                    Thread.sleep(10)
                }
            }

        val before = entries()
        try {
            comeBackAt(sdk = 29)
            assertEquals(before, entries())
            comeBackAt(sdk = 34)
            waitOffScreen { entries() == before + 1 }
        } finally {
            runBlocking { security.deleteAllSecurityEvents() }
        }
    }

    /** Android 10 asks for the PIN on a screen of the Settings app. */
    @Test
    fun `the phone's own PIN screen is never locked, but Settings can be`() {
        val service = Robolectric.buildService(WcmpAccessibilityService::class.java).create().get()
        fun open(packageName: String, className: String) = service.onAccessibilityEvent(
            AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply {
                this.packageName = packageName
                this.className = className
            }
        )
        fun inFront() = AccessibilityForegroundMonitor.inFront?.packageName

        try {
            AccessibilityForegroundMonitor.start()
            AccessibilityForegroundMonitor.onServiceConnected()
            open("com.chat", "com.chat.Main")
            assertEquals("com.chat", inFront())
            listOf(
                "com.android.settings.password.ConfirmDeviceCredentialActivity\$InternalActivity",
                "com.android.settings.password.ConfirmLockPassword",
                "com.android.settings.password.ConfirmLockPattern",
                // Phone makers can have their own
                "com.android.settings.MakersConfirmPassword"
            ).forEach {
                open("com.android.settings", it)
                assertEquals(it, "com.chat", inFront())
            }
            open("com.android.settings", "com.android.settings.Settings")
            assertEquals("com.android.settings", inFront())
        } finally {
            // The other tests start with the access off
            AccessibilityForegroundMonitor.onServiceDisconnected()
            AccessibilityForegroundMonitor.stop()
        }
    }

    /** Runs [test] with [take] in place of the camera. */
    private fun withCamera(take: suspend () -> EvidenceCaptureResult, test: () -> Unit) {
        val camera = object : EvidenceCaptureCoordinator {
            override suspend fun requestCapture(request: EvidenceCaptureRequest) = take()
        }
        fun use(camera: EvidenceCaptureCoordinator?) {
            ReflectionHelpers.setField(WcmpRepositoryProvider, "evidenceCaptureCoordinator", camera)
            ReflectionHelpers.setField(WcmpRepositoryProvider, "appLockController", null)
        }
        use(camera)
        try {
            test()
        } finally {
            use(null)
        }
    }

    private fun <A : FragmentActivity> questionOf(scenario: ActivityScenario<A>): Job {
        lateinit var job: Job
        scenario.onActivity { job = ReflectionHelpers.getField(it, "authJob") }
        return job
    }

    /** Android 10 without a fingerprint asks on a screen of its own, on top of the one that asks. */
    private fun <A : FragmentActivity> openPinScreen(
        scenario: ActivityScenario<A>, title: String
    ): ShadowActivity.IntentForResult {
        waitFor(title)
        lateinit var opened: ShadowActivity.IntentForResult
        // A locked app gets some time to draw itself first
        shadowOf(Looper.getMainLooper()).idleFor(3, TimeUnit.SECONDS)
        scenario.onActivity { opened = shadowOf(it).nextStartedActivityForResult }
        scenario.moveToState(Lifecycle.State.CREATED)
        return opened
    }

    private fun <A : FragmentActivity> closePinScreen(
        scenario: ActivityScenario<A>, opened: ShadowActivity.IntentForResult, resultCode: Int
    ) {
        scenario.moveToState(Lifecycle.State.STARTED)
        scenario.onActivity { shadowOf(it).receiveResult(opened.intent, resultCode, null) }
    }

    @Test
    @Config(sdk = [29])
    fun `on Android 10 the PIN opens WCMP, also after the screen was off`() {
        phoneHasFingerprint(false)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val opened = openPinScreen(scenario, "WCMP is locked")
            shadowOf(context.getSystemService(PowerManager::class.java)).turnScreenOn(false)
            turnScreenOffAndOn()
            // Long enough for a question on top of WCMP to be too old
            shadowOf(Looper.getMainLooper()).idleFor(10, TimeUnit.MINUTES)
            shadowOf(context.getSystemService(PowerManager::class.java)).turnScreenOn(true)

            closePinScreen(scenario, opened, Activity.RESULT_OK)
            scenario.moveToState(Lifecycle.State.RESUMED)
            waitFor("Your apps are not locked")
            scenario.onActivity { assertNull("It asks only once", shadowOf(it).nextStartedActivityForResult) }
        }
    }

    @Test
    @Config(sdk = [29])
    fun `on Android 10 closing the PIN screen does not bring it back at once`() {
        phoneHasFingerprint(false)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val opened = openPinScreen(scenario, "WCMP is locked")
            closePinScreen(scenario, opened, Activity.RESULT_CANCELED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            shadowOf(Looper.getMainLooper()).idleFor(10, TimeUnit.SECONDS)
            scenario.onActivity { assertNull(shadowOf(it).nextStartedActivityForResult) }

            compose.onNodeWithText("Unlock").performClick()
            compose.waitForIdle()
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
            scenario.onActivity { assertNotNull(shadowOf(it).nextStartedActivityForResult) }
        }
    }

    /** That screen says nothing when someone presses Home on it. */
    @Test
    @Config(sdk = [29])
    fun `on Android 10 leaving the PIN screen is written down at once, and only once`() {
        phoneHasFingerprint(false)
        val security = WcmpRepositoryProvider.getSecurityRepository(context)
        val controller = WcmpRepositoryProvider.getAppLockController(context)
        fun tries() = runBlocking { security.observeSecurityEvents().first() }.count { it.packageName == "com.left" }
        fun waitForTries(count: Int) {
            repeat(100) {
                if (tries() == count) return
                shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)
                Thread.sleep(20)
            }
            assertEquals(count, tries())
        }
        runBlocking { security.setAutoProtection(true) }
        controller.onProtectedAppAccessed(ForegroundApp("com.left", observedAt = 1))
        repeat(100) { if (controller.state.value != AppLockState.LOCK_REQUIRED) Thread.sleep(20) }
        ActivityScenario.launch<AppLockActivity>(lockIntent("com.left", "Left")).use { scenario ->
            openPinScreen(scenario, "Left is locked")
            val question = questionOf(scenario)

            controller.onProtectedAppsLeft(ForegroundApp("com.android.settings"))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("The PIN screen itself, under a name of its own", 0, tries())
            controller.onProtectedAppsLeft(ForegroundApp("launcher"))
            waitForTries(1)
            assertTrue("The right PIN would still open the app", question.isActive)

            // They open it again
            scenario.onActivity { it.startActivity(lockIntent("com.left", "Left")) }
            scenario.onActivity {
                ReflectionHelpers.callInstanceMethod<Unit>(
                    it, "onNewIntent",
                    ReflectionHelpers.ClassParameter.from(Intent::class.java, lockIntent("com.left", "Left"))
                )
            }
            assertTrue(question.isCancelled)
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
            Thread.sleep(300)
            assertEquals(1, tries())
        }
    }

    /** Going elsewhere closes the question. Whoever comes back should not have to look for a button. */
    @Test
    @Config(shadows = [AndroidWcmpAuthenticatorTest.Phone::class])
    fun `WCMP asks again after going elsewhere, but not after giving up`() {
        phoneHasFingerprint(true)
        val questions = AndroidWcmpAuthenticatorTest.Phone.questions.apply { clear() }
        fun pass(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS)
        fun giveUp() = questions.last().onAuthenticationError(BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED, "")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitFor("WCMP is locked")
            repeat(60) { if (questions.isEmpty()) pass(50) }
            pass(800)
            giveUp()
            pass(200)
            assertEquals("They closed it to look at something", 1, questions.size)

            compose.onNodeWithText("Unlock").performClick()
            compose.waitForIdle()
            pass(200)
            assertEquals("The button works at once", 2, questions.size)
            pass(5_000)
            assertEquals(2, questions.size)
            scenario.moveToState(Lifecycle.State.CREATED)
            giveUp()
            pass(300)
            scenario.moveToState(Lifecycle.State.RESUMED)
            pass(3_000)
            assertEquals("Also when they are back soon", 3, questions.size)
        }
    }

    /** With a fingerprint, "Use PIN" still leads to a screen that covers WCMP. The answer comes while it does. */
    @Test
    @Config(sdk = [29], shadows = [AndroidWcmpAuthenticatorTest.Phone::class])
    fun `on Android 10 the right PIN opens WCMP now, and not later`() {
        phoneHasFingerprint(true)
        fun enterPin(scenario: ActivityScenario<MainActivity>) {
            waitFor("WCMP is locked")
            shadowOf(Looper.getMainLooper()).idleFor(3, TimeUnit.SECONDS)
            scenario.moveToState(Lifecycle.State.CREATED)
            AndroidWcmpAuthenticatorTest.Phone.questions.last().onAuthenticationSucceeded(null)
            shadowOf(Looper.getMainLooper()).idle()
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            enterPin(scenario)
            scenario.moveToState(Lifecycle.State.RESUMED)
            waitFor("Your apps are not locked")
        }
        lock.lock()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            enterPin(scenario)
            // They went elsewhere, and somebody opens WCMP a minute later
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.MINUTES)
            scenario.moveToState(Lifecycle.State.RESUMED)
            waitFor("WCMP is locked")
        }
    }

    /** The phone can lose a question without saying so. Nobody may be locked out because of that. */
    @Test
    fun `Unlock brings a new question when the last one was lost`() {
        phoneHasFingerprint(true)

        fun <A : FragmentActivity> check(scenario: ActivityScenario<A>, title: String) {
            fun question() = questionOf(scenario)

            fun tapUnlock() {
                compose.onNodeWithText("Unlock").performClick()
                compose.waitForIdle()
                shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
            }
            waitFor(title)
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
            val first = question()
            assertTrue(first.isActive)
            tapUnlock()
            assertSame("It may still be on its way", first, question())

            shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
            tapUnlock()
            assertTrue(first.isCancelled)
            assertTrue(question().isActive)
        }
        ActivityScenario.launch(MainActivity::class.java).use { check(it, "WCMP is locked") }
        ActivityScenario.launch<AppLockActivity>(lockIntent("com.chat", "Messages"))
            .use { check(it, "Messages is locked") }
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
