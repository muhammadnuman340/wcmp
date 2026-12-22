package com.numan.wcmp.feature.apps

import android.content.Context
import android.telecom.TelecomManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.numan.wcmp.core.problems.Problems
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.data.repository.ProtectedAppsRepository
import com.numan.wcmp.feature.protectedapps.model.ProtectedApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AppsUiState(
    /** Null while the list is still loading. */
    val apps: List<ProtectedApp>? = null,
    val couldNotLoad: Boolean = false,
    /** The app that shows incoming calls. Locking it would cover those too. */
    val phoneApp: String? = null
)

class AppsViewModel(
    private val repository: ProtectedAppsRepository,
    private val phoneApp: String?
) : ViewModel() {

    private enum class Sync { RUNNING, DONE, FAILED }

    private val sync = MutableStateFlow(Sync.RUNNING)

    val uiState: StateFlow<AppsUiState> = combine(repository.observeInstalledApps(), sync) { apps, sync ->
        AppsUiState(
            apps = apps.sortedBy { it.name.lowercase() }.takeIf { it.isNotEmpty() || sync == Sync.DONE },
            couldNotLoad = sync == Sync.FAILED && apps.isEmpty(),
            phoneApp = phoneApp
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppsUiState())

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            sync.value = Sync.RUNNING
            sync.value = try {
                repository.refreshInstalledApps()
                Sync.DONE
            } catch (e: Exception) {
                Problems.note("Reading the list of apps", e)
                Sync.FAILED
            }
        }
    }

    fun setLocked(packageName: String, locked: Boolean) {
        viewModelScope.launch { repository.setProtected(packageName, locked) }
    }

    companion object {
        fun factory(context: Context) = viewModelFactory {
            val app = context.applicationContext
            initializer {
                AppsViewModel(
                    WcmpRepositoryProvider.getProtectedAppsRepository(app),
                    app.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
                )
            }
        }
    }
}
