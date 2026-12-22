package com.numan.wcmp.domain.security

import com.numan.wcmp.data.repository.ProtectedAppsRepository
import com.numan.wcmp.data.repository.SecurityRepository
import com.numan.wcmp.domain.evidence.EvidenceCaptureCoordinator
import com.numan.wcmp.domain.evidence.EvidenceCaptureResult
import com.numan.wcmp.domain.protection.AppLockController
import com.numan.wcmp.domain.protection.AppLockPresenter
import com.numan.wcmp.domain.protection.AuthenticationResult
import com.numan.wcmp.domain.protection.DefaultAppLockPolicy
import com.numan.wcmp.feature.protectedapps.model.ProtectedApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock

/** The engine and the lock working together, along the routes someone could use to get around them. */
class LockBypassTest {

    private class Monitor : ForegroundMonitor {
        override val status = MutableStateFlow(ForegroundMonitorStatus.RUNNING)
        override val foregroundApp = MutableStateFlow<ForegroundApp?>(null)
        override val screenOff = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        override fun start() = Unit
        override fun stop() = Unit
        private var clock = 0L
        fun open(packageName: String) {
            foregroundApp.value = ForegroundApp(packageName, observedAt = ++clock)
        }
    }

    private val monitor = Monitor()
    private val lockedApps = MutableSharedFlow<List<ProtectedApp>>(replay = 1)
    private val lockScreens = mutableListOf<String>()
    private lateinit var controller: AppLockController

    @Before
    fun start() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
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
            coroutineScope = scope
        )
        SecurityEngine(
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
        ).start()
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
