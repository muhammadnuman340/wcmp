package com.numan.wcmp.data

import android.content.Context
import android.os.SystemClock
import com.numan.wcmp.core.access.PhoneAccess
import com.numan.wcmp.core.apps.openableAppName
import com.numan.wcmp.core.evidence.AndroidCameraCaptureStrategy
import com.numan.wcmp.core.monitoring.AccessibilityForegroundMonitor
import com.numan.wcmp.core.notifications.WcmpNotifications
import com.numan.wcmp.core.problems.Problems
import com.numan.wcmp.core.security.WcmpLock
import com.numan.wcmp.core.security.evidence.EncryptedEvidenceStorage
import com.numan.wcmp.core.security.evidence.PhotoStore
import com.numan.wcmp.data.local.apps.DefaultInstalledAppDataSource
import com.numan.wcmp.data.local.database.WcmpDatabaseProvider
import com.numan.wcmp.data.local.preferences.WcmpPreferences
import com.numan.wcmp.data.repository.DefaultProtectedAppsRepository
import com.numan.wcmp.data.repository.DefaultSecurityRepository
import com.numan.wcmp.data.repository.ProtectedAppsRepository
import com.numan.wcmp.data.repository.SecurityRepository
import com.numan.wcmp.domain.evidence.DefaultEvidenceCaptureCoordinator
import com.numan.wcmp.domain.evidence.EvidenceCaptureCoordinator
import com.numan.wcmp.domain.evidence.EvidencePolicy
import com.numan.wcmp.domain.evidence.EvidenceType
import com.numan.wcmp.domain.protection.AppLockController
import com.numan.wcmp.domain.protection.DefaultAppLockPolicy
import com.numan.wcmp.domain.protection.DefaultAppLockPresenter
import com.numan.wcmp.domain.protection.GapCause
import com.numan.wcmp.domain.protection.ProtectionLog
import com.numan.wcmp.domain.security.SecurityEngine
import com.numan.wcmp.domain.security.SecurityEventProcessor
import com.numan.wcmp.domain.security.SecuritySessionManager
import com.numan.wcmp.domain.watch.PhoneWatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

object WcmpRepositoryProvider {

    private val sharedSupervisorScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default +
            CoroutineExceptionHandler { _, error -> Problems.note("Working in the background", error) }
    )

    @Volatile
    private var photoStore: PhotoStore? = null

    @Volatile
    private var securityRepository: SecurityRepository? = null

    @Volatile
    private var protectedAppsRepository: ProtectedAppsRepository? = null

    @Volatile
    private var securityEngine: SecurityEngine? = null

    @Volatile
    private var appLockController: AppLockController? = null

    @Volatile
    private var evidenceCaptureCoordinator: EvidenceCaptureCoordinator? = null

    @Volatile
    private var phoneWatcher: PhoneWatcher? = null

    /** 0, the strictest, until the owner's choice has been read. */
    @Volatile
    private var relockAfterMillis = 0L

    @Volatile
    private var securitySessionManager: SecuritySessionManager? = null

    fun getSecuritySessionManager(): SecuritySessionManager {
        return securitySessionManager ?: synchronized(this) {
            securitySessionManager ?: SecuritySessionManager().also {
                securitySessionManager = it
            }
        }
    }

    fun getEvidenceCaptureCoordinator(context: Context): EvidenceCaptureCoordinator {
        val appContext = context.applicationContext
        return evidenceCaptureCoordinator ?: synchronized(this) {
            evidenceCaptureCoordinator ?: run {
                val prefs = WcmpPreferences(appContext)
                val policy = EvidencePolicy(
                    cameraEnabledFlow = prefs.cameraEvidenceEnabled,
                    audioEnabledFlow = prefs.audioEvidenceEnabled,
                    locationEnabledFlow = prefs.locationEvidenceEnabled
                )
                val storage = EncryptedEvidenceStorage(
                    appContext.filesDir,
                    getSecurityRepository(appContext)
                )
                val strategies = mapOf(
                    EvidenceType.FRONT_CAMERA_PHOTO to AndroidCameraCaptureStrategy(appContext)
                )
                DefaultEvidenceCaptureCoordinator(policy, strategies, storage).also {
                    evidenceCaptureCoordinator = it
                }
            }
        }
    }

    fun getAppLockController(context: Context): AppLockController {
        val appContext = context.applicationContext
        return appLockController ?: synchronized(this) {
            appLockController ?: AppLockController(
                policy = DefaultAppLockPolicy(),
                securityRepository = getSecurityRepository(appContext),
                presenter = DefaultAppLockPresenter(appContext),
                evidenceCoordinator = getEvidenceCaptureCoordinator(appContext),
                coroutineScope = sharedSupervisorScope,
                sessionManager = getSecuritySessionManager(),
                relockAfterMillis = { relockAfterMillis },
                onUnlocked = AccessibilityForegroundMonitor::onLockedAppOpened,
                onFailedTry = { appName ->
                    val security = getSecurityRepository(appContext)
                    if (security.notifiesTries.first()) {
                        val count = security.countFailedTriesSince(security.activitySeenAt.first())
                        WcmpNotifications(appContext).showTries(count, appName)
                    }
                }
            ).also {
                appLockController = it
                val delay = getSecurityRepository(appContext).relockDelay
                sharedSupervisorScope.launch { delay.collect { relockAfterMillis = it.millis } }
            }
        }
    }

    fun getSecurityEngine(context: Context): SecurityEngine {
        val appContext = context.applicationContext
        return securityEngine ?: synchronized(this) {
            securityEngine ?: SecurityEngine(
                foregroundMonitor = AccessibilityForegroundMonitor,
                protectedAppsRepository = getProtectedAppsRepository(appContext),
                eventProcessor = SecurityEventProcessor(
                    getSecurityRepository(appContext),
                    getSecuritySessionManager()
                ),
                appLockController = getAppLockController(appContext),
                coroutineScope = sharedSupervisorScope,
                sessionManager = getSecuritySessionManager()
            ).also {
                securityEngine = it
            }
        }
    }

    fun getPhoneWatcher(context: Context): PhoneWatcher {
        val appContext = context.applicationContext
        return phoneWatcher ?: synchronized(this) {
            phoneWatcher ?: PhoneWatcher(
                events = AccessibilityForegroundMonitor.events,
                dao = WcmpDatabaseProvider.getDatabase(appContext).watchDao(),
                scope = sharedSupervisorScope,
                appName = { openableAppName(appContext, it) },
                isCovered = getSecurityEngine(appContext)::isCovered
            ).also {
                phoneWatcher = it
            }
        }
    }

    /** Not kept, because only the application runs it, for as long as WCMP does. */
    fun newProtectionLog(context: Context): ProtectionLog {
        val appContext = context.applicationContext
        val security = getSecurityRepository(appContext)
        val notifications = WcmpNotifications(appContext)
        return ProtectionLog(
            repository = security,
            isConnected = AccessibilityForegroundMonitor.isConnected,
            hasLockedApps = getProtectedAppsRepository(appContext).observeProtectedAppsOnly()
                .map { it.isNotEmpty() }.distinctUntilChanged(),
            signsOfLife = AccessibilityForegroundMonitor.screenOff,
            isAccessAllowed = { PhoneAccess.isAccessibilityAllowed(appContext) },
            onStopped = { cause ->
                // Nobody needs to be told about what they just did in WCMP
                if (cause != GapCause.LOCK_OFF && security.notifiesProtection.first()) {
                    notifications.showProtectionStopped()
                }
            },
            onBack = notifications::hideProtectionStopped
        )
    }

    fun getActivityCleaner(context: Context) = ActivityCleaner(
        getSecurityRepository(context),
        { getPhotoStore(context).delete(it) },
        WcmpDatabaseProvider.getDatabase(context.applicationContext).watchDao()
    )

    fun setProtectedAppsRepositoryForTest(repo: ProtectedAppsRepository?) {
        synchronized(this) {
            protectedAppsRepository = repo
        }
    }

    fun getProtectedAppsRepository(context: Context): ProtectedAppsRepository {
        val appContext = context.applicationContext
        return protectedAppsRepository ?: synchronized(this) {
            protectedAppsRepository ?: run {
                val db = WcmpDatabaseProvider.getDatabase(appContext)
                val dataSource = DefaultInstalledAppDataSource(appContext)
                DefaultProtectedAppsRepository(
                    appDataSource = dataSource,
                    protectedAppDao = db.protectedAppDao()
                ).also {
                    protectedAppsRepository = it
                }
            }
        }
    }

    fun getSecurityRepository(context: Context): SecurityRepository {
        val appContext = context.applicationContext
        return securityRepository ?: synchronized(this) {
            securityRepository ?: run {
                val db = WcmpDatabaseProvider.getDatabase(appContext)
                val prefs = WcmpPreferences(appContext)
                DefaultSecurityRepository(
                    securityEventDao = db.securityEventDao(),
                    vaultEvidenceDao = db.vaultEvidenceDao(),
                    protectedAppDao = db.protectedAppDao(),
                    preferences = prefs
                ).also {
                    securityRepository = it
                }
            }
        }
    }

    fun getPhotoStore(context: Context): PhotoStore {
        val appContext = context.applicationContext
        return photoStore ?: synchronized(this) {
            photoStore ?: PhotoStore(appContext.filesDir, getSecurityRepository(appContext)).also {
                photoStore = it
            }
        }
    }

    /** Whether WCMP itself is unlocked. Lost when the process ends, so it always starts locked. */
    val wcmpLock = WcmpLock(now = SystemClock::elapsedRealtime)
}
