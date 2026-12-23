package com.numan.wcmp.feature.health

import com.numan.wcmp.core.health.PhoneReadings
import com.numan.wcmp.core.health.PhotoCheck
import com.numan.wcmp.core.health.PhotoFault
import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.data.repository.ProtectedAppsRepository
import com.numan.wcmp.data.repository.SecurityRepository
import com.numan.wcmp.domain.protection.ProtectionLog
import com.numan.wcmp.feature.protectedapps.model.ProtectedApp
import com.numan.wcmp.feature.protectedapps.model.ProtectedAppCategory
import com.numan.wcmp.feature.vault.model.VaultCategory
import com.numan.wcmp.feature.vault.model.VaultEvidence
import com.numan.wcmp.feature.vault.model.VaultEvidenceType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

@OptIn(ExperimentalCoroutinesApi::class)
class HealthViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val day = 24 * 60 * 60 * 1000L
    private val now = 1000 * day
    private val events = MutableStateFlow(emptyList<SecurityEventEntity>())
    private val photos = MutableStateFlow(listOf(photo("a"), photo("b")))
    private val keepDays = MutableStateFlow(0)
    private val isPaused = MutableStateFlow(false)
    private var readings = PhoneReadings()
    private var check: suspend (String) -> PhotoFault? = { null }

    private val security = mock<SecurityRepository> {
        on { autoProtectionEnabled } doReturn flowOf(true)
        on { cameraEvidenceEnabled } doReturn flowOf(true)
        on { notifiesTries } doReturn flowOf(false)
        on { notifiesProtection } doReturn flowOf(false)
        on { notifiesNewApps } doReturn flowOf(true)
        on { keepActivityDays } doReturn keepDays
        on { observeSecurityEvents() } doReturn events
        on { observeVaultEvidence() } doReturn photos
    }
    private val apps = mock<ProtectedAppsRepository> {
        on { observeInstalledApps() } doReturn flowOf(emptyList())
        on { observeProtectedAppsOnly() } doReturn
            flowOf(listOf(ProtectedApp("chat", "Messages", isProtected = true, category = ProtectedAppCategory.OTHER)))
    }

    private fun photo(id: String) = VaultEvidence(
        id = id, title = "", type = VaultEvidenceType.PHOTO, relatedEvent = "MANUAL_TEST", timestamp = "1", size = "",
        category = VaultCategory.PHOTOS
    )

    private fun gap(id: String, from: Long, length: Long?) = SecurityEventEntity(
        id = id, type = ProtectionLog.EVENT_TYPE, severity = "", title = "", description = "", trigger = "",
        timestamp = from, evidenceCount = 0, duration = length ?: 0,
        status = if (length == null) ProtectionLog.STATUS_OPEN else ProtectionLog.STATUS_ENDED
    )

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.open(): HealthViewModel {
        val model = HealthViewModel(
            security, apps, flowOf(true), isPaused, { readings }, { check(it) }, background = dispatcher, now = { now }
        )
        backgroundScope.launch { model.uiState.collect {} }
        runCurrent()
        return model
    }

    @Test
    fun `nothing is claimed before the phone was read, and each look reads it again`() = runTest(dispatcher) {
        val model = open()
        assertNull(model.uiState.value)
        model.refresh()
        runCurrent()
        assertEquals(false, model.uiState.value!!.phone.hasUsbDebugging)
        assertEquals(setOf("chat"), model.uiState.value!!.lockedApps)

        readings = readings.copy(hasUsbDebugging = true)
        assertEquals(false, model.uiState.value!!.phone.hasUsbDebugging)
        model.refresh()
        runCurrent()
        assertEquals(true, model.uiState.value!!.phone.hasUsbDebugging)
    }

    @Test
    fun `a pause is something to look at, even though App Lock is on`() = runTest(dispatcher) {
        val model = open()
        model.refresh()
        runCurrent()
        assertEquals(HealthLevel.GOOD, model.uiState.value!!.levelOf(HealthTopic.APP_LOCK))
        isPaused.value = true
        runCurrent()
        assertEquals(true, model.uiState.value!!.isAppLockOn)
        assertEquals(HealthLevel.LOOK, model.uiState.value!!.levelOf(HealthTopic.APP_LOCK))
        assertEquals("One of the three notifications is on", true, model.uiState.value!!.wantsNotifications)
    }

    @Test
    fun `every photo is checked once, and closing the screen forgets the answer`() = runTest(dispatcher) {
        val second = CompletableDeferred<PhotoFault?>()
        val asked = mutableListOf<String>()
        check = { id ->
            asked += id
            if (id == "b") second.await() else null
        }
        val model = open()
        model.refresh()
        model.checkPhotos()
        // A second tap must not start it twice
        model.checkPhotos()
        runCurrent()
        assertEquals(PhotoCheck.Running(1, 2), model.uiState.value!!.photoCheck)

        second.complete(PhotoFault.DAMAGED)
        runCurrent()
        assertEquals(listOf("a", "b"), asked)
        assertEquals(listOf("b"), model.uiState.value!!.brokenPhotos.map { it.photoId })

        model.forgetPhotoCheck()
        runCurrent()
        assertEquals(PhotoCheck.NotDone, model.uiState.value!!.photoCheck)
    }

    @Test
    fun `closing the screen stops a check`() = runTest(dispatcher) {
        val asked = mutableListOf<String>()
        val first = CompletableDeferred<PhotoFault?>()
        check = { id ->
            asked += id
            first.await()
        }
        val model = open()
        model.refresh()
        model.checkPhotos()
        runCurrent()
        model.forgetPhotoCheck()
        first.complete(null)
        runCurrent()
        assertEquals(listOf("a"), asked)
        assertEquals(PhotoCheck.NotDone, model.uiState.value!!.photoCheck)
    }

    @Test
    fun `only gaps that reach into the last 30 days count`() = runTest(dispatcher) {
        events.value = listOf(
            gap("old", now - 40 * day, length = day),
            gap("began before, ended since", now - 31 * day, length = 2 * day),
            gap("recent", now - 2 * day, length = 60_000),
            gap("still open", now - 50 * day, length = null)
        )
        val model = open()
        model.refresh()
        runCurrent()
        assertEquals(
            listOf("recent", "began before, ended since", "still open"),
            model.uiState.value!!.gaps.map { it.id }
        )

        // With a shorter memory, WCMP can only speak for that long
        keepDays.value = 7
        runCurrent()
        assertEquals(7, model.uiState.value!!.gapDays)
        assertEquals(listOf("recent", "still open"), model.uiState.value!!.gaps.map { it.id })
    }
}
