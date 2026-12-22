package com.numan.wcmp.feature.activity

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.numan.wcmp.core.security.evidence.PhotoStore
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.data.repository.ProtectedAppsRepository
import com.numan.wcmp.data.repository.SecurityRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The activity log with app names filled in. Shared by Home and Activity. */
fun observeAttempts(
    security: SecurityRepository,
    apps: ProtectedAppsRepository
): Flow<List<Attempt>> = combine(
    security.observeSecurityEvents(),
    security.observeVaultEvidence(),
    apps.observeInstalledApps()
) { events, photos, installed ->
    buildAttempts(events, photos, installed.associate { it.packageName to it.name })
}

class ActivityViewModel(
    private val security: SecurityRepository,
    apps: ProtectedAppsRepository,
    private val photoStore: PhotoStore
) : ViewModel() {

    /** Null while the log is still loading. */
    val attempts: StateFlow<List<Attempt>?> = observeAttempts(security, apps)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun delete(attempt: Attempt) {
        viewModelScope.launch {
            attempt.photoId?.let { photoStore.delete(it) }
            security.deleteSecurityEvent(attempt.id)
        }
    }

    companion object {
        fun factory(context: Context) = viewModelFactory {
            val app = context.applicationContext
            initializer {
                ActivityViewModel(
                    WcmpRepositoryProvider.getSecurityRepository(app),
                    WcmpRepositoryProvider.getProtectedAppsRepository(app),
                    WcmpRepositoryProvider.getPhotoStore(app)
                )
            }
        }
    }
}
