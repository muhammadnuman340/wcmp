package com.numan.wcmp.feature.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.numan.wcmp.core.access.PhoneAccess
import com.numan.wcmp.core.security.evidence.PhotoStore
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.data.repository.SecurityRepository
import com.numan.wcmp.domain.evidence.EvidenceCaptureCoordinator
import com.numan.wcmp.domain.evidence.EvidenceCaptureRequest
import com.numan.wcmp.domain.evidence.EvidenceCaptureResult
import com.numan.wcmp.domain.evidence.EvidenceTrigger
import com.numan.wcmp.domain.evidence.EvidenceType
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
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
    val testPhoto: TestPhoto = TestPhoto.NONE
)

class SettingsViewModel(
    private val security: SecurityRepository,
    private val photoStore: PhotoStore,
    private val capture: EvidenceCaptureCoordinator,
    private val readCanUseCamera: () -> Boolean
) : ViewModel() {

    private val canUseCamera = MutableStateFlow(readCanUseCamera())
    private val testPhoto = MutableStateFlow(TestPhoto.NONE)

    val uiState: StateFlow<SettingsUiState> = combine(
        security.cameraEvidenceEnabled,
        canUseCamera,
        security.theme,
        testPhoto
    ) { takesPhotos, canUseCamera, theme, testPhoto ->
        SettingsUiState(takesPhotos, canUseCamera, ThemeChoice.fromKey(theme), testPhoto)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun refresh() {
        canUseCamera.value = readCanUseCamera()
    }

    fun setTakesPhotos(on: Boolean) {
        viewModelScope.launch { security.setCameraEvidence(on) }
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
        }
    }

    companion object {
        fun factory(context: Context) = viewModelFactory {
            val app = context.applicationContext
            initializer {
                SettingsViewModel(
                    WcmpRepositoryProvider.getSecurityRepository(app),
                    WcmpRepositoryProvider.getPhotoStore(app),
                    WcmpRepositoryProvider.getEvidenceCaptureCoordinator(app)
                ) { PhoneAccess.canUseCamera(app) }
            }
        }
    }
}
