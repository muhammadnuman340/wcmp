package com.numan.wcmp.data

import android.content.Context
import android.os.SystemClock
import com.numan.wcmp.R
import com.numan.wcmp.core.access.PhoneAccess
import com.numan.wcmp.core.apps.appLabel
import com.numan.wcmp.core.apps.openableAppName
import com.numan.wcmp.core.evidence.AndroidCameraCaptureStrategy
import com.numan.wcmp.core.monitoring.AccessibilityForegroundMonitor
import com.numan.wcmp.core.notifications.WcmpNotifications
import com.numan.wcmp.core.problems.Problems
import com.numan.wcmp.core.security.WcmpLock
import com.numan.wcmp.core.security.evidence.DefaultEvidenceKeyManager
import com.numan.wcmp.core.security.evidence.EncryptedEvidenceStorage
import com.numan.wcmp.core.security.evidence.EvidenceCrypto
import com.numan.wcmp.core.security.evidence.EvidenceEncryptionException
import com.numan.wcmp.core.security.evidence.EvidenceKeyManager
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
import com.numan.wcmp.domain.evidence.PhotoProblem
import com.numan.wcmp.domain.protection.AppLockController
import com.numan.wcmp.domain.protection.DefaultAppLockPolicy
import com.numan.wcmp.domain.protection.DefaultAppLockPresenter
import com.numan.wcmp.domain.protection.GapCause
import com.numan.wcmp.domain.protection.LockPause
import com.numan.wcmp.domain.protection.PhoneLockLog
import com.numan.wcmp.domain.protection.ProtectionLog
import com.numan.wcmp.domain.security.SecurityEngine
import com.numan.wcmp.domain.security.SecurityEventProcessor
import com.numan.wcmp.domain.security.SecuritySessionManager
import com.numan.wcmp.domain.watch.PhoneEvent
import com.numan.wcmp.domain.watch.PhoneWatcher
import com.numan.wcmp.feature.phonelock.PhoneLockPhotoActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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

    @Volatile
    private var phoneLockLog: PhoneLockLog? = null

    @Volatile
    private var earlyPhoneLockLog: PhoneLockLog? = null

    /** Moving the early tries and writing one never happen at the same time. */
    private val earlyTurn = Mutex()

    /** Whether the storage from before the first unlock may still hold something. */
    @Volatile
    private var mayHaveEarlyTries = true

    /** Photos that were being taken before this can't be any more. */
    private val processStartedAt = System.currentTimeMillis()

    /** 0, the strictest, until the owner's choice has been read. */
    @Volatile
    private var relockAfterMillis = 0L

    /** How many wrong fingers or faces a locked app allows before the try has failed. */
    @Volatile
    var photoAfter = WcmpPreferences.DEFAULT_PHOTO_AFTER
        private set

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
                    getSecurityRepository(appContext),
                    onKeyUsed = { BeforeUnlock(appContext).newestKey = it }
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
                isPaused = lockPause::isOn,
                onUnlocked = AccessibilityForegroundMonitor::onLockedAppOpened,
                onFailedTry = { appName -> tellAboutTry(appContext, appName) }
            ).also {
                appLockController = it
                val security = getSecurityRepository(appContext)
                sharedSupervisorScope.launch { security.relockDelay.collect { relockAfterMillis = it.millis } }
                sharedSupervisorScope.launch { security.photoAfter.collect { photoAfter = it } }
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
                isCovered = getSecurityEngine(appContext)::isCovered,
                anyName = { packageName ->
                    appLabel(appContext, packageName)
                        // WCMP's own list still has an app that was removed a moment ago
                        ?: getProtectedAppsRepository(appContext).observeInstalledApps().first()
                            .find { it.packageName == packageName }?.name
                }
            ).also {
                phoneWatcher = it
            }
        }
    }

    fun getPhoneLockLog(context: Context): PhoneLockLog {
        val appContext = context.applicationContext
        return phoneLockLog ?: synchronized(this) {
            phoneLockLog ?: PhoneLockLog(
                events = WcmpDatabaseProvider.getDatabase(appContext).securityEventDao(),
                evidence = getEvidenceCaptureCoordinator(appContext),
                photoAfter = { getSecurityRepository(appContext).photoAfter.first() },
                whyNoPhoto = {
                    when {
                        !getSecurityRepository(appContext).cameraEvidenceEnabled.first() -> PhotoProblem.SWITCHED_OFF
                        !PhoneAccess.canUseCamera(appContext) -> PhotoProblem.NOT_ALLOWED
                        else -> null
                    }
                },
                openPhotoScreen = { PhoneLockPhotoActivity.open(appContext, it) },
                onFailedTry = { tellAboutTry(appContext, appContext.getString(R.string.your_phone)) },
                scope = sharedSupervisorScope
            ).also { log ->
                phoneLockLog = log
                // Android only says so itself when it was the PIN, not for a finger or a face
                sharedSupervisorScope.launch {
                    AccessibilityForegroundMonitor.events.filterIsInstance<PhoneEvent.PhoneUnlocked>()
                        .collect { log.onUnlocked() }
                }
            }
        }
    }

    /** Runs to its end even if whoever asked is gone by then. */
    fun inPhoneLockLog(context: Context, what: suspend PhoneLockLog.() -> Unit): Job {
        val appContext = context.applicationContext
        return sharedSupervisorScope.launch {
            val isEarly = earlyTurn.withLock {
                val isEarly = !BeforeUnlock.isOver(appContext)
                if (isEarly) {
                    mayHaveEarlyTries = true
                    getEarlyPhoneLockLog(appContext).what()
                }
                isEarly
            }
            if (isEarly) return@launch
            // The tries before this one may be there
            moveEarlyTries(appContext)
            getPhoneLockLog(appContext).what()
        }
    }

    /** The log that wrong tries go to right now. */
    fun phoneLockLogNow(context: Context): PhoneLockLog =
        if (BeforeUnlock.isOver(context)) getPhoneLockLog(context) else getEarlyPhoneLockLog(context)

    /** Notes wrong tries between a restart and the first unlock, when the real database is still locked. */
    private fun getEarlyPhoneLockLog(context: Context): PhoneLockLog {
        val appContext = context.applicationContext
        return earlyPhoneLockLog ?: synchronized(this) {
            earlyPhoneLockLog ?: run {
                val before = BeforeUnlock(appContext)
                val isOff = flow { emit(false) }
                val evidence = DefaultEvidenceCaptureCoordinator(
                    EvidencePolicy(flow { emit(before.takesPhotos) }, isOff, isOff),
                    mapOf(EvidenceType.FRONT_CAMERA_PHOTO to AndroidCameraCaptureStrategy(before.storage)),
                    EncryptedEvidenceStorage(
                        before.filesDir,
                        getEarlyRepository(appContext),
                        KeysBeforeUnlock(before),
                        onKeyUsed = { before.newestKey = it }
                    )
                )
                PhoneLockLog(
                    events = WcmpDatabaseProvider.getEarlyDatabase(before.storage).securityEventDao(),
                    evidence = evidence,
                    photoAfter = { before.photoAfter },
                    whyNoPhoto = {
                        when {
                            !before.takesPhotos -> PhotoProblem.SWITCHED_OFF
                            !PhoneAccess.canUseCamera(appContext) -> PhotoProblem.NOT_ALLOWED
                            else -> null
                        }
                    },
                    openPhotoScreen = { PhoneLockPhotoActivity.open(appContext, it) },
                    // The phone may have been unlocked while the photo was being taken
                    onFailedTry = {
                        mayHaveEarlyTries = true
                        sharedSupervisorScope.launch { moveEarlyTries(appContext) }
                    },
                    scope = sharedSupervisorScope
                ).also { earlyPhoneLockLog = it }
            }
        }
    }

    /** For writing entries before the first unlock. Its settings can't be read by then. */
    fun getEarlyRepository(context: Context): SecurityRepository {
        val storage = BeforeUnlock(context).storage
        val database = WcmpDatabaseProvider.getEarlyDatabase(storage)
        return DefaultSecurityRepository(
            securityEventDao = database.securityEventDao(),
            vaultEvidenceDao = database.vaultEvidenceDao(),
            protectedAppDao = database.protectedAppDao(),
            preferences = WcmpPreferences(context.applicationContext)
        )
    }

    /** Brings over what was noted before the first unlock. Does nothing until then. */
    suspend fun moveEarlyTries(context: Context) {
        val appContext = context.applicationContext
        if (!mayHaveEarlyTries || !BeforeUnlock.isOver(appContext)) return
        val failed = earlyTurn.withLock {
            if (!mayHaveEarlyTries) return
            mayHaveEarlyTries = false
            try {
                earlyTries(appContext)?.moveAll(processStartedAt) ?: return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // They are still there, so the next time can work
                mayHaveEarlyTries = true
                Problems.note("Bringing over tries from before the phone was unlocked", e)
                return
            }
        }
        if (failed > 0) tellAboutTry(appContext, appContext.getString(R.string.your_phone))
    }

    /** For when the owner deletes everything. */
    suspend fun deleteEarlyTries(context: Context) =
        earlyTurn.withLock { earlyTries(context.applicationContext)?.deleteAll() ?: Unit }

    /** Null when nothing was ever noted before a first unlock. */
    private fun earlyTries(appContext: Context): EarlyTries? {
        val before = BeforeUnlock(appContext)
        if (!WcmpDatabaseProvider.hasEarlyDatabase(before.storage)) return null
        return EarlyTries(
            WcmpDatabaseProvider.getEarlyDatabase(before.storage), before.filesDir,
            WcmpDatabaseProvider.getDatabase(appContext), appContext.filesDir
        )
    }

    /** Notes what has to be known before the first unlock after the next restart. Runs for as long as WCMP does. */
    suspend fun prepareForRestart(context: Context) {
        val appContext = context.applicationContext
        val before = BeforeUnlock(appContext)
        try {
            before.newestKey = withContext(Dispatchers.IO) {
                EvidenceCrypto.newestKeyNumber(PhotoStore.folder(appContext.filesDir))
            }
        } catch (e: EvidenceEncryptionException) {
            // The number from before is most likely still right
            Problems.note("Looking at the saved photos", e)
        }
        val security = getSecurityRepository(appContext)
        combine(security.photoAfter, security.cameraEvidenceEnabled, ::Pair)
            .collect { (photoAfter, takesPhotos) -> before.noteSettings(photoAfter, takesPhotos) }
    }

    private suspend fun tellAboutTry(context: Context, what: String?) {
        val security = getSecurityRepository(context)
        if (!security.notifiesTries.first()) return
        val count = security.countFailedTriesSince(security.activitySeenAt.first())
        WcmpNotifications(context).showTries(count, what)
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
            isPaused = lockPause.current.map { it != null }.distinctUntilChanged(),
            onStopped = { cause ->
                // Nobody needs to be told about what they just did in WCMP
                val isOwnChoice = cause == GapCause.LOCK_OFF || cause == GapCause.PAUSED
                if (!isOwnChoice && security.notifiesProtection.first()) {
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

    /** Offers to lock each app that is installed, if the owner wants that. Runs for as long as WCMP does. */
    suspend fun offerToLockNewApps(context: Context) {
        val appContext = context.applicationContext
        val security = getSecurityRepository(appContext)
        val notifications = WcmpNotifications(appContext)
        AccessibilityForegroundMonitor.events.collect { event ->
            if (event is PhoneEvent.AppRemoved) notifications.hideNewApp(event.packageName)
            if (event !is PhoneEvent.AppInstalled) return@collect
            if (!security.notifiesNewApps.first() || !security.autoProtectionEnabled.first()) return@collect
            val name = openableAppName(appContext, event.packageName) ?: return@collect
            notifications.showNewApp(event.packageName, name)
        }
    }

    /** Locks an app that was just installed. Runs to its end even if whoever asked is gone by then. */
    fun lockNewApp(context: Context, packageName: String): Job {
        val appContext = context.applicationContext
        return sharedSupervisorScope.launch {
            val apps = getProtectedAppsRepository(appContext)
            // WCMP's own list may not have it yet
            apps.refreshInstalledApps()
            apps.setProtected(packageName, true)
            val name = apps.observeProtectedAppsOnly().first().find { it.packageName == packageName }?.name
            val notifications = WcmpNotifications(appContext)
            if (name != null) notifications.showNewAppLocked(packageName, name) else notifications.hideNewApp(packageName)
        }
    }

    /** A pause in locking. Lost when the process ends, and then apps are locked again. */
    val lockPause = LockPause(
        sharedSupervisorScope,
        elapsed = SystemClock::elapsedRealtime,
        onOver = AccessibilityForegroundMonitor::checkAgain
    )

    /** Whether WCMP itself is unlocked. Lost when the process ends, so it always starts locked. */
    val wcmpLock = WcmpLock(now = SystemClock::elapsedRealtime)
}

/** The saved photos can't be looked at before the first unlock, so this goes by what was noted about them. */
private class KeysBeforeUnlock(
    private val before: BeforeUnlock,
    private val keys: EvidenceKeyManager = DefaultEvidenceKeyManager()
) : EvidenceKeyManager by keys {
    override fun keyForNewPhoto(newestUsed: Int) = keys.keyForNewPhoto(maxOf(newestUsed, before.newestKey))
}
