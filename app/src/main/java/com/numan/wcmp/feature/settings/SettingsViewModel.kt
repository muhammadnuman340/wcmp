package com.numan.wcmp.feature.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.numan.wcmp.core.access.PhoneAccess
import com.numan.wcmp.core.notifications.WcmpNotifications
import com.numan.wcmp.core.security.evidence.PhotoStore
import com.numan.wcmp.data.ActivityCleaner
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.data.local.preferences.WcmpPreferences
import com.numan.wcmp.data.repository.SecurityRepository
import com.numan.wcmp.domain.evidence.EvidenceCaptureCoordinator
import com.numan.wcmp.domain.evidence.EvidenceCaptureRequest
import com.numan.wcmp.domain.evidence.EvidenceCaptureResult
import com.numan.wcmp.domain.evidence.EvidenceTrigger
import com.numan.wcmp.domain.evidence.EvidenceType
import com.numan.wcmp.domain.protection.RelockDelay
import com.numan.wcmp.domain.watch.PhoneWatcher
import com.numan.wcmp.ui.theme.ThemeChoice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class TestPhoto { NONE, TAKING, SAVED, FAILED }

data class SettingsUiState(
    val takesPhotos: Boolean = true,
    val canUseCamera: Boolean = true,
    val theme: ThemeChoice = ThemeChoice.DARK,
    val testPhoto: TestPhoto = TestPhoto.NONE,
    val relockDelay: RelockDelay = RelockDelay.RIGHT_AWAY,
    /** 0 keeps activity until the owner deletes it. */
    val keepDays: Int = 0,
    /** After how many wrong tries a photo is taken. */
    val photoAfter: Int = WcmpPreferences.DEFAULT_PHOTO_AFTER,
    val notifiesTries: Boolean = false,
    val notifiesProtection: Boolean = false,
    val notifiesNewApps: Boolean = false,
    /** Whether wrong tries at the phone's own lock are noted. Null on phones where an app can't hear about them. */
    val hearsPhoneLock: Boolean? = false,
    /** Whether Android lets WCMP show notifications. */
    val canNotify: Boolean = true,
    /** Errors that WCMP ran into, newest first. */
    val problems: List<SecurityEventEntity> = emptyList()
) {
    /** Switched on, but nothing will be shown. */
    val isNotifyingBlocked: Boolean
        get() = (notifiesTries || notifiesProtection || notifiesNewApps) && !canNotify
}

class SettingsViewModel(
    private val security: SecurityRepository,
    private val photoStore: PhotoStore,
    private val capture: EvidenceCaptureCoordinator,
    private val watcher: PhoneWatcher,
    private val cleaner: ActivityCleaner,
    private val readCanNotify: () -> Boolean,
    private val readHearsPhoneLock: () -> Boolean?,
    private val stopPhoneLock: () -> Unit,
    /** Deletes what was noted before the first unlock after a restart, if that is still waiting. */
    private val deleteEarlyTries: suspend () -> Unit,
    private val readCanUseCamera: () -> Boolean
) : ViewModel() {

    private val canUseCamera = MutableStateFlow(readCanUseCamera())
    private val canNotify = MutableStateFlow(readCanNotify())
    private val hearsPhoneLock = MutableStateFlow(readHearsPhoneLock())
    private val testPhoto = MutableStateFlow(TestPhoto.NONE)

    val uiState: StateFlow<SettingsUiState> = combine(
        security.cameraEvidenceEnabled,
        canUseCamera,
        security.theme,
        testPhoto
    ) { takesPhotos, canUseCamera, theme, testPhoto ->
        SettingsUiState(takesPhotos, canUseCamera, ThemeChoice.fromKey(theme), testPhoto)
    }.combine(
        combine(security.relockDelay, security.keepActivityDays, security.photoAfter, ::Triple)
    ) { state, (delay, days, photoAfter) ->
        state.copy(relockDelay = delay, keepDays = days, photoAfter = photoAfter)
    }.combine(
        combine(security.notifiesTries, security.notifiesProtection, canNotify, ::Triple)
    ) { state, (tries, protection, canNotify) ->
        state.copy(notifiesTries = tries, notifiesProtection = protection, canNotify = canNotify)
    }.combine(combine(security.notifiesNewApps, hearsPhoneLock, ::Pair)) { state, (newApps, hearsPhoneLock) ->
        state.copy(notifiesNewApps = newApps, hearsPhoneLock = hearsPhoneLock)
    }.combine(security.observeProblems()) { state, problems ->
        state.copy(problems = problems)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun refresh() {
        canUseCamera.value = readCanUseCamera()
        canNotify.value = readCanNotify()
        hearsPhoneLock.value = readHearsPhoneLock()
    }

    fun setNotifiesTries(on: Boolean) {
        viewModelScope.launch { security.setNotifiesTries(on) }
    }

    fun setNotifiesProtection(on: Boolean) {
        viewModelScope.launch { security.setNotifiesProtection(on) }
    }

    fun setNotifiesNewApps(on: Boolean) {
        viewModelScope.launch { security.setNotifiesNewApps(on) }
    }

    /** Switching it on is up to Android's own page. */
    fun stopHearingPhoneLock() {
        stopPhoneLock()
        // Android takes a moment before it says so itself
        hearsPhoneLock.value = false
    }

    fun setPhotoAfter(tries: Int) {
        viewModelScope.launch { security.setPhotoAfter(tries) }
    }

    fun setTakesPhotos(on: Boolean) {
        viewModelScope.launch { security.setCameraEvidence(on) }
    }

    fun setRelockDelay(delay: RelockDelay) {
        viewModelScope.launch { security.setRelockDelay(delay) }
    }

    /** Also deletes what is already too old. */
    fun setKeepDays(days: Int) {
        viewModelScope.launch {
            security.setKeepActivityDays(days)
            cleaner.clean()
        }
    }

    fun setTheme(theme: ThemeChoice) {
        viewModelScope.launch { security.setTheme(theme.key) }
    }

    fun takeTestPhoto() {
        if (testPhoto.value == TestPhoto.TAKING) return
        viewModelScope.launch {
            testPhoto.value = TestPhoto.TAKING
            val result = capture.requestCapture(
                EvidenceCaptureRequest(EvidenceTrigger.MANUAL_TEST, EvidenceType.FRONT_CAMERA_PHOTO)
            )
            testPhoto.value =
                if (result is EvidenceCaptureResult.Success) TestPhoto.SAVED else TestPhoto.FAILED
        }
    }

    fun deleteAllActivity() {
        viewModelScope.launch {
            photoStore.deleteAll()
            security.deleteAllSecurityEvents()
            deleteEarlyTries()
            watcher.deleteAll()
        }
    }

    companion object {
        fun factory(context: Context) = viewModelFactory {
            val app = context.applicationContext
            initializer {
                SettingsViewModel(
                    WcmpRepositoryProvider.getSecurityRepository(app),
                    WcmpRepositoryProvider.getPhotoStore(app),
                    WcmpRepositoryProvider.getEvidenceCaptureCoordinator(app),
                    WcmpRepositoryProvider.getPhoneWatcher(app),
                    WcmpRepositoryProvider.getActivityCleaner(app),
                    readCanNotify = WcmpNotifications(app)::areAllowed,
                    readHearsPhoneLock = {
                        if (PhoneAccess.canHearPhoneLock(app)) PhoneAccess.hearsPhoneLock(app) else null
                    },
                    stopPhoneLock = { PhoneAccess.stopHearingPhoneLock(app) },
                    deleteEarlyTries = { WcmpRepositoryProvider.deleteEarlyTries(app) }
                ) { PhoneAccess.canUseCamera(app) }
            }
        }
    }
}
