package com.numan.wcmp.feature.activity

import android.content.ContentResolver
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.numan.wcmp.core.notifications.WcmpNotifications
import com.numan.wcmp.core.security.evidence.PhotoStore
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.data.repository.ProtectedAppsRepository
import com.numan.wcmp.data.repository.SecurityRepository
import com.numan.wcmp.domain.watch.PhoneWatcher
import com.numan.wcmp.domain.watch.WatchReport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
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
    private val photoStore: PhotoStore,
    private val watcher: PhoneWatcher,
    private val resolver: ContentResolver,
    /** Takes away the notification about new tries, once they have been seen. */
    private val hideNotification: () -> Unit = {}
) : ViewModel() {

    /** Null while the log is still loading. */
    val attempts: StateFlow<List<Attempt>?> = observeAttempts(security, apps)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Newest first, with the running one at the top. */
    val reports: StateFlow<List<WatchReport>> = watcher.reports
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun deleteReport(id: Long) {
        viewModelScope.launch { watcher.delete(id) }
    }

    fun saveCopy(attempt: Attempt, onDone: (saved: Boolean) -> Unit) {
        val photoId = attempt.photoId ?: return
        viewModelScope.launch { onDone(photoStore.saveCopy(photoId, attempt.time, resolver)) }
    }

    /** How many failed tries the owner has not looked at yet. */
    val newCount: StateFlow<Int> = combine(attempts, security.activitySeenAt) { attempts, seenAt ->
        attempts.orEmpty().countNew(seenAt)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _newSince = MutableStateFlow(Long.MAX_VALUE)

    /** Tries after this are marked as new for as long as Activity stays open. */
    val newSince: StateFlow<Long> = _newSince

    private var isOpen = false

    /** Safe to call again while it is open, as happens when the phone is turned sideways. */
    fun onOpened() {
        if (isOpen) return
        isOpen = true
        hideNotification()
        viewModelScope.launch {
            _newSince.value = security.activitySeenAt.first()
            security.setActivitySeenAt(System.currentTimeMillis())
        }
    }

    fun onLeft() {
        if (!isOpen) return
        isOpen = false
        viewModelScope.launch { security.setActivitySeenAt(System.currentTimeMillis()) }
    }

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
                    WcmpRepositoryProvider.getPhotoStore(app),
                    WcmpRepositoryProvider.getPhoneWatcher(app),
                    app.contentResolver,
                    WcmpNotifications(app)::hideTries
                )
            }
        }
    }
}
