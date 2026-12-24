package com.numan.wcmp.domain.protection

import com.numan.wcmp.data.repository.SecurityRepository
import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.domain.evidence.EvidenceCaptureCoordinator
import com.numan.wcmp.domain.evidence.EvidenceCaptureRequest
import com.numan.wcmp.domain.evidence.EvidenceCaptureResult
import com.numan.wcmp.domain.evidence.DefaultEvidenceCaptureCoordinator
import com.numan.wcmp.domain.evidence.EvidencePolicy
import com.numan.wcmp.domain.evidence.EvidenceRecord
import com.numan.wcmp.domain.evidence.EvidenceStorage
import com.numan.wcmp.domain.evidence.EvidenceType
import com.numan.wcmp.domain.evidence.PhotoProblem
import com.numan.wcmp.domain.security.ForegroundApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.stub
import org.mockito.kotlin.verifyBlocking

class AppLockControllerTest {

    private lateinit var controller: AppLockController
    private lateinit var presenter: FakeAppLockPresenter
    private lateinit var mockSecurityRepository: SecurityRepository
    private lateinit var dummyCoordinator: EvidenceCaptureCoordinator

    class FakeAppLockPresenter : AppLockPresenter {
        var lastPresentedPackage: String? = null
        override fun presentLockScreen(packageName: String, applicationName: String?) {
            lastPresentedPackage = packageName
        }
    }
    
    class DummyStorage : EvidenceStorage {
        override suspend fun saveEvidenceRecord(record: EvidenceRecord, relatedEventId: String?, title: String, category: String, sessionId: String?) {}
        override suspend fun deleteEvidenceRecord(id: String) {}
    }

    @Before
    fun setup() {
        presenter = FakeAppLockPresenter()
        mockSecurityRepository = mock {
            on { autoProtectionEnabled } doReturn flowOf(true)
        }
        
        dummyCoordinator = DefaultEvidenceCaptureCoordinator(
            policy = EvidencePolicy(flowOf(false), flowOf(false), flowOf(false)),
            strategies = emptyMap(),
            storage = DummyStorage()
        )
        
        controller = AppLockController(
            policy = DefaultAppLockPolicy(),
            securityRepository = mockSecurityRepository,
            presenter = presenter,
            evidenceCoordinator = dummyCoordinator,
            coroutineScope = CoroutineScope(Dispatchers.Unconfined)
        )
    }

    @Test
    fun `unprotected package is ignored`() = runBlocking {
        val decision = DefaultAppLockPolicy().requiresAuthentication("com.unprotected", false, true, null)
        assertEquals(AppLockDecision.Ignore, decision)
    }

    @Test
    fun `protected package with locking disabled is allowed`() = runBlocking {
        val localMockRepo = mock<SecurityRepository> {
            on { autoProtectionEnabled } doReturn flowOf(false)
        }
        
        val localController = AppLockController(
            DefaultAppLockPolicy(), localMockRepo, presenter, dummyCoordinator, CoroutineScope(Dispatchers.Unconfined)
        )
        
        localController.onProtectedAppAccessed(ForegroundApp("com.protected"))
        assertEquals(AppLockState.UNLOCKED, localController.state.value)
        assertEquals(null, presenter.lastPresentedPackage)
    }

    @Test
    fun `protected package with locking enabled and no session requires authentication`() = runBlocking {
        controller.onProtectedAppAccessed(ForegroundApp("com.protected"))
        
        assertEquals(AppLockState.LOCK_REQUIRED, controller.state.value)
        assertEquals("com.protected", presenter.lastPresentedPackage)
    }

    @Test
    fun `authentication success creates session and allows access`() = runBlocking {
        controller.onProtectedAppAccessed(ForegroundApp("com.protected"))
        assertEquals(AppLockState.LOCK_REQUIRED, controller.state.value)
        
        controller.onAuthenticationCompleted("com.protected", AuthenticationResult.SUCCESS)
        
        assertEquals(AppLockState.UNLOCKED, controller.state.value)
        
        presenter.lastPresentedPackage = null
        controller.onProtectedAppAccessed(ForegroundApp("com.protected"))
        
        assertEquals(AppLockState.UNLOCKED, controller.state.value)
        assertEquals(null, presenter.lastPresentedPackage)
    }

    @Test
    fun `authentication failure denies access`() = runBlocking {
        controller.onProtectedAppAccessed(ForegroundApp("com.protected"))
        controller.onAuthenticationCompleted("com.protected", AuthenticationResult.FAILED)
        
        assertEquals(AppLockState.DENIED, controller.state.value)
    }

    @Test
    fun `authentication cancellation denies access`() = runBlocking {
        controller.onProtectedAppAccessed(ForegroundApp("com.protected"))
        controller.onAuthenticationCompleted("com.protected", AuthenticationResult.CANCELLED)
        
        assertEquals(AppLockState.DENIED, controller.state.value)
    }

    @Test
    fun `leaving protected application clears session`() = runBlocking {
        controller.onAuthenticationCompleted("com.protected", AuthenticationResult.SUCCESS)
        assertEquals(AppLockState.UNLOCKED, controller.state.value)
        
        controller.onProtectedAppsLeft(ForegroundApp("launcher"))
        assertEquals(AppLockState.WAITING_FOR_PROTECTED_APP, controller.state.value)
        
        controller.onProtectedAppAccessed(ForegroundApp("com.protected"))
        assertEquals(AppLockState.LOCK_REQUIRED, controller.state.value)
    }

    @Test
    fun `multiple protected packages maintain isolation`() = runBlocking {
        controller.onAuthenticationCompleted("com.app.a", AuthenticationResult.SUCCESS)
        
        controller.onProtectedAppAccessed(ForegroundApp("com.app.b"))
        assertEquals(AppLockState.LOCK_REQUIRED, controller.state.value)
        assertEquals("com.app.b", presenter.lastPresentedPackage)
    }

    private val saved = mutableListOf<SecurityEventEntity>()

    private fun controllerWith(camera: EvidenceCaptureCoordinator) = AppLockController(
        policy = DefaultAppLockPolicy(),
        securityRepository = mockSecurityRepository.also { repository ->
            repository.stub {
                onBlocking { insertSecurityEvent(any()) } doAnswer { saved += it.getArgument<SecurityEventEntity>(0) }
            }
        },
        presenter = presenter,
        evidenceCoordinator = camera,
        coroutineScope = CoroutineScope(Dispatchers.Unconfined)
    )

    @Test
    fun `a try is on record even if WCMP is stopped while taking the photo`() {
        val cameraThatNeverFinishes = object : EvidenceCaptureCoordinator {
            override suspend fun requestCapture(request: EvidenceCaptureRequest): EvidenceCaptureResult =
                awaitCancellation()
        }
        listOf(AuthenticationResult.FAILED, AuthenticationResult.CANCELLED).forEach {
            controllerWith(cameraThatNeverFinishes).onAuthenticationCompleted("com.protected", it)
        }
        assertEquals(listOf("AUTHENTICATION_FAILED", "AUTHENTICATION_CANCELLED"), saved.map { it.type })
    }

    @Test
    fun `a try has the time it happened, not the time its photo was ready`() {
        var cameraStarted = 0L
        val slowCamera = object : EvidenceCaptureCoordinator {
            override suspend fun requestCapture(request: EvidenceCaptureRequest): EvidenceCaptureResult {
                Thread.sleep(30)
                cameraStarted = System.currentTimeMillis()
                return EvidenceCaptureResult.RejectedByPolicy
            }
        }
        controllerWith(slowCamera).onAuthenticationCompleted("com.protected", AuthenticationResult.FAILED)
        assertTrue(saved.single().timestamp < cameraStarted)
    }

    @Test
    fun `the photo, or why there is none, is added to the try`() {
        val photo = EvidenceRecord("p1", EvidenceType.FRONT_CAMERA_PHOTO, "file://p1", 1L)
        val expected = listOf(
            EvidenceCaptureResult.Success(photo) to null,
            EvidenceCaptureResult.RejectedByPolicy to PhotoProblem.SWITCHED_OFF,
            EvidenceCaptureResult.CapabilityUnavailable to PhotoProblem.NOT_ALLOWED,
            EvidenceCaptureResult.Failure(PhotoProblem.SCREEN_GONE, "") to PhotoProblem.SCREEN_GONE
        )
        expected.forEach { (answer, problem) ->
            val camera = object : EvidenceCaptureCoordinator {
                override suspend fun requestCapture(request: EvidenceCaptureRequest) = answer
            }
            controllerWith(camera).onAuthenticationCompleted("com.protected", AuthenticationResult.CANCELLED)
            verifyBlocking(mockSecurityRepository) { setPhotoResult(saved.last().id, problem) }
        }
    }

    @Test
    fun `an unlock takes no photo`() {
        val camera = object : EvidenceCaptureCoordinator {
            override suspend fun requestCapture(request: EvidenceCaptureRequest) = error("No photo expected")
        }
        controllerWith(camera).onAuthenticationCompleted("com.protected", AuthenticationResult.SUCCESS)
        assertEquals("AUTHENTICATION_SUCCESS", saved.single().type)
    }

    @Test
    fun `leaving that is noticed later has the time it happened, and no photo of whoever is there now`() {
        val camera = object : EvidenceCaptureCoordinator {
            override suspend fun requestCapture(request: EvidenceCaptureRequest) = error("No photo expected")
        }
        controllerWith(camera).onLeftUnseen("com.protected", time = 1234)
        val entry = saved.single()
        assertEquals("AUTHENTICATION_CANCELLED", entry.type)
        assertEquals(1234, entry.timestamp)
        assertEquals("SCREEN_GONE", entry.photoProblem)
    }
}
