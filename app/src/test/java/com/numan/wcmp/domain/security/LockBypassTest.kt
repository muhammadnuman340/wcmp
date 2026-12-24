package com.numan.wcmp.domain.security

import com.numan.wcmp.core.monitoring.AccessibilityForegroundMonitor
import com.numan.wcmp.data.repository.ProtectedAppsRepository
import com.numan.wcmp.data.repository.SecurityRepository
import com.numan.wcmp.domain.evidence.EvidenceCaptureCoordinator
import com.numan.wcmp.domain.evidence.EvidenceCaptureResult
import com.numan.wcmp.domain.protection.AppLockController
import com.numan.wcmp.domain.protection.AppLockPresenter
import com.numan.wcmp.domain.protection.AuthenticationResult
import com.numan.wcmp.domain.protection.AwaitedLock
import com.numan.wcmp.domain.protection.DefaultAppLockPolicy
import com.numan.wcmp.feature.protectedapps.model.ProtectedApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock

/** The engine and the lock working together, along the routes someone could use to get around them. */
@OptIn(ExperimentalCoroutinesApi::class)
class LockBypassTest {

    private inner class Monitor : ForegroundMonitor {
        override val status = MutableStateFlow(ForegroundMonitorStatus.RUNNING)
        override val foregroundApp = MutableStateFlow<ForegroundApp?>(null)
        override val screenOff = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        override fun start() = Unit
        override fun stop() = Unit
        private var count = 0L
        fun open(packageName: String, seenAt: Long = clock) {
            foregroundApp.value = ForegroundApp(packageName, observedAt = ++count, seenAt = seenAt)
        }
    }

    private val monitor = Monitor()
    private val lockedApps = MutableSharedFlow<List<ProtectedApp>>(replay = 1)
    private val lockScreens = mutableListOf<String>()
    private lateinit var controller: AppLockController
    private lateinit var engine: SecurityEngine
    private var relockAfter = 0L
    private var isPaused = false
    private var clock = 5_000L

    @Before
    fun start() = startWith(monitor, CoroutineScope(Dispatchers.Unconfined))

    private fun startWith(monitor: ForegroundMonitor, scope: CoroutineScope) {
        controller = AppLockController(
            policy = DefaultAppLockPolicy(),
            securityRepository = mock<SecurityRepository> { on { autoProtectionEnabled } doReturn flowOf(true) },
            presenter = object : AppLockPresenter {
                override fun presentLockScreen(packageName: String, applicationName: String?) {
                    lockScreens += packageName
                }
            },
            evidenceCoordinator = mock<EvidenceCaptureCoordinator> {
                onBlocking { requestCapture(any()) } doSuspendableAnswer { EvidenceCaptureResult.RejectedByPolicy }
            },
            coroutineScope = scope,
            relockAfterMillis = { relockAfter },
            isPaused = { isPaused },
            now = { clock }
        )
        engine = SecurityEngine(
            foregroundMonitor = monitor,
            protectedAppsRepository = object : ProtectedAppsRepository {
                override fun observeInstalledApps(): Flow<List<ProtectedApp>> = lockedApps
                override fun observeProtectedAppsOnly(): Flow<List<ProtectedApp>> = lockedApps
                override suspend fun refreshInstalledApps() = Unit
                override suspend fun setProtected(packageName: String, isProtected: Boolean) = Unit
                override suspend fun setProtected(packageNames: List<String>, isProtected: Boolean) = Unit
            },
            eventProcessor = SecurityEventProcessor(null),
            appLockController = controller,
            coroutineScope = scope
        )
        engine.start()
    }

    private fun lockChat() {
        lockedApps.tryEmit(listOf(ProtectedApp("chat", "Messages", isProtected = true)))
    }

    @Test
    fun `switching back to an app that was never unlocked locks it again`() {
        lockChat()
        monitor.open("chat")
        monitor.open("chat")
        assertEquals(listOf("chat", "chat"), lockScreens)
    }

    @Test
    fun `an unlocked app is not locked again while it stays open`() {
        lockChat()
        monitor.open("chat")
        controller.onAuthenticationCompleted("chat", AuthenticationResult.SUCCESS)
        monitor.open("chat")
        monitor.open("chat")
        assertEquals(listOf("chat"), lockScreens)
    }

    @Test
    fun `an unlocked app is locked again after the screen turns off`() {
        lockChat()
        monitor.open("chat")
        controller.onAuthenticationCompleted("chat", AuthenticationResult.SUCCESS)
        monitor.screenOff.tryEmit(Unit)
        monitor.open("chat")
        assertEquals(listOf("chat", "chat"), lockScreens)
    }

    @Test
    fun `leaving an unlocked app locks it for next time`() {
        lockChat()
        monitor.open("chat")
        controller.onAuthenticationCompleted("chat", AuthenticationResult.SUCCESS)
        monitor.open("launcher")
        monitor.open("chat")
        assertEquals(listOf("chat", "chat"), lockScreens)
    }

    /** Found on a virtual phone: the home screen had taken over while the PIN was still on the screen. */
    @Test
    fun `an app that was unlocked out of sight asks the next time`() {
        lockChat()
        monitor.open("chat")
        monitor.open("launcher")
        controller.onAuthenticationCompleted("chat", AuthenticationResult.SUCCESS)
        monitor.open("launcher")
        assertTrue(engine.isCovered("chat"))
        monitor.open("chat")
        assertEquals(listOf("chat", "chat"), lockScreens)
    }

    @Test
    fun `a pause opens everything, and leaves nothing open behind it`() {
        lockChat()
        isPaused = true
        monitor.open("chat")
        assertEquals(emptyList<String>(), lockScreens)
        assertFalse("Watch my phone has to say that it was opened", engine.isCovered("chat"))

        // The end of a pause has the app in front looked at again
        isPaused = false
        monitor.open("chat")
        assertEquals(listOf("chat"), lockScreens)
        assertTrue(engine.isCovered("chat"))
        monitor.open("launcher")
        monitor.open("chat")
        assertEquals(listOf("chat", "chat"), lockScreens)
    }

    /** Found on a virtual phone: Android 10 made the lock screen wait, and the app could be read until then. */
    @Test
    fun `it is known which app still waits for its lock screen`() {
        fun awaited() = controller.awaitedLock.value?.packageName
        lockChat()
        monitor.open("notes")
        assertEquals(null, awaited())
        monitor.open("chat")
        assertEquals(AwaitedLock("chat", "Messages"), controller.awaitedLock.value)
        controller.onWcmpInFront(true)
        assertEquals("The lock screen is there", null, awaited())
        monitor.open("chat")
        assertEquals("Another window of the same app, behind the lock screen", null, awaited())
        controller.onWcmpInFront(false)

        listOf<Pair<String, () -> Unit>>(
            "They went elsewhere" to { clock += 1_000; monitor.open("launcher") },
            "The screen turned off" to { monitor.screenOff.tryEmit(Unit); Unit },
            "They were let in" to {
                controller.onAuthenticationCompleted("chat", AuthenticationResult.SUCCESS); Unit
            }
        ).forEach { (why, happens) ->
            monitor.open("chat")
            assertEquals("chat", awaited())
            happens()
            assertEquals(why, null, awaited())
        }
    }

    /**
     * Found on a virtual phone with Android 10. The home screen, which also has the list of recent apps, spoke
     * once more after the app had opened from there. WCMP took the cover away, and the app could be read.
     */
    @Test
    fun `a home screen that speaks too late doesn't uncover an app`() {
        lockChat()
        monitor.open("chat")
        clock += 200
        monitor.open("launcher")
        assertEquals("chat", controller.awaitedLock.value?.packageName)
        clock += 400
        monitor.open("launcher")
        assertEquals("Now they did go there", null, controller.awaitedLock.value)
    }

    @Test
    fun `what counts is when an app came in front, not when WCMP heard of it`() {
        fun awaited() = controller.awaitedLock.value?.packageName
        lockChat()
        clock = 9_000
        monitor.open("chat", seenAt = 5_000)
        monitor.open("launcher", seenAt = 5_100)
        assertEquals("The home screen spoke too late, and WCMP heard it later still", "chat", awaited())

        monitor.open("chat", seenAt = 6_000)
        monitor.open("launcher", seenAt = 7_000)
        assertEquals("They did leave, and WCMP heard of both at once", null, awaited())
    }

    /**
     * Found on a virtual phone with Android 10. The home screen spoke an instant after the app had opened from the
     * list of recent apps, before WCMP had looked. WCMP only remembered the last one, so the app stayed open.
     */
    @Test
    fun `an app that opens an instant before something else is locked too`() {
        val phone = TestScope()
        val elsewhere = mutableListOf<String>()
        startWith(AccessibilityForegroundMonitor, phone)
        AccessibilityForegroundMonitor.onServiceConnected()
        try {
            phone.backgroundScope.launch { controller.elsewhere.collect { elsewhere += it } }
            lockChat()
            phone.runCurrent()
            AccessibilityForegroundMonitor.onForegroundPackageChanged("chat")
            AccessibilityForegroundMonitor.onForegroundPackageChanged("launcher")
            phone.runCurrent()
            assertEquals(listOf("chat"), lockScreens)
            assertEquals("Covered until its lock screen is there", "chat", controller.awaitedLock.value?.packageName)
            assertEquals("Nobody has left it", emptyList<String>(), elsewhere)
        } finally {
            engine.stop()
            AccessibilityForegroundMonitor.onServiceDisconnected()
        }
    }

    /** Right after a restart, Android can tell about an app before WCMP has read that it should lock any. */
    @Test
    fun `an app that opened while WCMP was still starting is locked too`() {
        AccessibilityForegroundMonitor.onServiceConnected()
        AccessibilityForegroundMonitor.onForegroundPackageChanged("launcher")
        AccessibilityForegroundMonitor.onForegroundPackageChanged("chat")
        startWith(AccessibilityForegroundMonitor, CoroutineScope(Dispatchers.Unconfined))
        try {
            lockChat()
            assertEquals(listOf("chat"), lockScreens)
            engine.start()
            assertEquals("Being asked to start twice changes nothing", listOf("chat"), lockScreens)
        } finally {
            engine.stop()
            AccessibilityForegroundMonitor.onServiceDisconnected()
        }
    }

    /** Android 10's own PIN screen doesn't say that someone pressed Home on it. */
    @Test
    fun `leaving while being asked is noticed`() {
        lockChat()
        val left = mutableListOf<String>()
        CoroutineScope(Dispatchers.Unconfined).launch { controller.leftWhileAsked.collect { left += it } }
        monitor.open("chat")
        monitor.screenOff.tryEmit(Unit)
        assertEquals("Putting the phone away is not leaving", emptyList<String>(), left)
        monitor.open("chat")
        clock += 1_000
        monitor.open("launcher")
        assertEquals(listOf("launcher"), left)

        monitor.open("chat")
        controller.onAuthenticationCompleted("chat", AuthenticationResult.SUCCESS)
        monitor.open("launcher")
        assertEquals("They were let in", listOf("launcher"), left)
    }

    private fun unlockThenLeave() {
        lockChat()
        monitor.open("chat")
        controller.onAuthenticationCompleted("chat", AuthenticationResult.SUCCESS)
        monitor.open("launcher")
    }

    @Test
    fun `with a delay, coming back in time does not ask again`() {
        relockAfter = 60_000
        unlockThenLeave()
        clock += 59_000
        monitor.open("chat")
        assertEquals(listOf("chat"), lockScreens)
    }

    @Test
    fun `with a delay, coming back too late asks again`() {
        relockAfter = 60_000
        unlockThenLeave()
        clock += 60_000
        monitor.open("chat")
        assertEquals(listOf("chat", "chat"), lockScreens)
    }

    @Test
    fun `the countdown starts when the app is left, not when it was unlocked`() {
        relockAfter = 60_000
        lockChat()
        monitor.open("chat")
        controller.onAuthenticationCompleted("chat", AuthenticationResult.SUCCESS)
        clock += 3_600_000
        monitor.open("launcher")
        clock += 30_000
        monitor.open("chat")
        assertEquals(listOf("chat"), lockScreens)
    }

    @Test
    fun `the screen turning off locks at once, whatever the delay`() {
        relockAfter = 300_000
        unlockThenLeave()
        monitor.screenOff.tryEmit(Unit)
        monitor.open("chat")
        assertEquals(listOf("chat", "chat"), lockScreens)
    }

    @Test
    fun `a delay for one app does not open another`() {
        relockAfter = 60_000
        lockedApps.tryEmit(
            listOf(
                ProtectedApp("chat", "Messages", isProtected = true),
                ProtectedApp("bank", "Bank", isProtected = true)
            )
        )
        monitor.open("chat")
        controller.onAuthenticationCompleted("chat", AuthenticationResult.SUCCESS)
        monitor.open("bank")
        assertEquals(listOf("chat", "bank"), lockScreens)
    }

    @Test
    fun `knows which apps are covered by the lock screen`() {
        lockChat()
        monitor.open("chat")
        assertTrue(engine.isCovered("chat"))
        assertFalse(engine.isCovered("notes"))
        controller.onAuthenticationCompleted("chat", AuthenticationResult.SUCCESS)
        assertFalse(engine.isCovered("chat"))
    }

    @Test
    fun `an app opened before the list has loaded is still locked`() {
        monitor.open("chat")
        assertEquals(emptyList<String>(), lockScreens)
        lockChat()
        assertEquals(listOf("chat"), lockScreens)
    }

    @Test
    fun `failing does not count as unlocking`() {
        lockChat()
        monitor.open("chat")
        controller.onAuthenticationCompleted("chat", AuthenticationResult.FAILED)
        monitor.open("chat")
        assertEquals(listOf("chat", "chat"), lockScreens)
    }
}
