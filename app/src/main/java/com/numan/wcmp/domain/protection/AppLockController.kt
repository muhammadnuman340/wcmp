package com.numan.wcmp.domain.protection

import com.numan.wcmp.data.local.database.entity.SecurityEventEntity
import com.numan.wcmp.data.repository.SecurityRepository
import com.numan.wcmp.domain.evidence.EvidenceCaptureCoordinator
import com.numan.wcmp.domain.evidence.EvidenceCaptureRequest
import com.numan.wcmp.domain.evidence.EvidenceCaptureResult
import com.numan.wcmp.domain.evidence.EvidenceTrigger
import com.numan.wcmp.domain.evidence.EvidenceType
import com.numan.wcmp.domain.evidence.PhotoProblem
import com.numan.wcmp.domain.security.ForegroundApp
import com.numan.wcmp.domain.security.SecuritySessionManager
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A locked app that is in front while its lock screen is not. */
data class AwaitedLock(val packageName: String, val appName: String?)

class AppLockController(
    private val policy: AppLockPolicy,
    private val securityRepository: SecurityRepository,
    private val presenter: AppLockPresenter,
    private val evidenceCoordinator: EvidenceCaptureCoordinator,
    private val coroutineScope: CoroutineScope,
    private val sessionManager: SecuritySessionManager? = null,
    /** How long an app stays open to come back to after leaving it. */
    private val relockAfterMillis: () -> Long = { 0L },
    /** Whether the owner wants locked apps to open without asking for now. */
    private val isPaused: () -> Boolean = { false },
    private val onUnlocked: (packageName: String) -> Unit = {},
    /** Someone did not get in. Called once it is saved, with its photo if there is one. */
    private val onFailedTry: suspend (appName: String?) -> Unit = {},
    // Not the clock on the wall, which someone could turn back
    private val now: () -> Long = ForegroundApp::now
) {
    private val _state = MutableStateFlow(AppLockState.WAITING_FOR_PROTECTED_APP)
    val state: StateFlow<AppLockState> = _state.asStateFlow()

    private val _leftWhileAsked = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** Someone opened a locked app and went to this one instead of answering. */
    val leftWhileAsked: SharedFlow<String> = _leftWhileAsked.asSharedFlow()

    // Several can come before a busy screen looks at the first
    private val _elsewhere = MutableSharedFlow<String>(
        extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    /** What came in front instead of a locked app, such as the home screen. Known before a slow phone says so. */
    val elsewhere: SharedFlow<String> = _elsewhere.asSharedFlow()

    private val _awaitedLock = MutableStateFlow<AwaitedLock?>(null)

    /** Normally over in an instant, but Android can make the lock screen wait. */
    val awaitedLock: StateFlow<AwaitedLock?> = _awaitedLock.asStateFlow()

    /** When the app in [awaitedLock] last came in front. */
    @Volatile
    private var awaitedSince = 0L

    @Volatile
    private var isWcmpInFront = false

    private val sessionMutex = Mutex()

    /** Until when each unlocked app may be opened without asking. */
    private val unlockedUntil = ConcurrentHashMap<String, Long>()

    fun isUnlocked(packageName: String): Boolean = unlockedUntil[packageName]?.let { now() < it } == true

    /** Whether this app opens without asking right now. */
    fun isOpen(packageName: String): Boolean = isPaused() || isUnlocked(packageName)

    private val appLabels = ConcurrentHashMap<String, String>()

    /** @return finishes when the app is covered, or was found to be open. */
    fun onProtectedAppAccessed(app: ForegroundApp): Job {
        app.applicationName?.let { appLabels[app.packageName] = it }
        return coroutineScope.launch {
            sessionMutex.withLock {
                val isAppLockEnabled = securityRepository.autoProtectionEnabled.first()
                val decision = policy.requiresAuthentication(
                    packageName = app.packageName,
                    isProtected = true,
                    isAppLockEnabled = isAppLockEnabled && !isPaused(),
                    currentSession = if (isUnlocked(app.packageName)) AppLockSession(app.packageName) else null
                )
                when (decision) {
                    AppLockDecision.Allow -> {
                        // Back in time, so the countdown stops until it is left again
                        if (isUnlocked(app.packageName)) unlockedUntil[app.packageName] = WHILE_OPEN
                        _state.value = AppLockState.UNLOCKED
                    }
                    AppLockDecision.RequireAuthentication -> {
                        _state.value = AppLockState.LOCK_REQUIRED
                        if (!isWcmpInFront) {
                            awaitedSince = app.seenAt
                            _awaitedLock.value = AwaitedLock(app.packageName, app.applicationName)
                        }
                        presenter.presentLockScreen(app.packageName, app.applicationName)
                    }
                    AppLockDecision.Ignore -> {
                        // Do nothing
                    }
                }
            }
        }
    }

    /** WCMP's own screens say so. They cover whatever is behind them. */
    fun onWcmpInFront(isInFront: Boolean) {
        isWcmpInFront = isInFront
        if (isInFront) _awaitedLock.value = null
    }

    /**
     * Something else is on the screen, so no unlocked app is open any more. That includes one that was
     * unlocked when the phone had already gone elsewhere: it was never seen being opened, or left.
     *
     * @param inFront the app that is there now, or null when the screen turned off.
     */
    fun onProtectedAppsLeft(inFront: ForegroundApp?) {
        // An app that opens from the list of recent apps can be there before the home screen has said its last
        // word. Nobody opens an app and leaves it this fast, so it is still the app that has to be covered.
        // What counts is when Android said so. A busy phone can tell WCMP about both at once
        val isLate = inFront != null && _awaitedLock.value != null &&
            inFront.seenAt - awaitedSince < FASTEST_LEAVING_MILLIS
        if (isLate) return
        _awaitedLock.value = null
        if (inFront != null) {
            _elsewhere.tryEmit(inFront.packageName)
            if (_state.value == AppLockState.LOCK_REQUIRED) _leftWhileAsked.tryEmit(inFront.packageName)
        }
        for ((packageName, until) in unlockedUntil) {
            if (until != WHILE_OPEN) continue
            val delay = relockAfterMillis()
            if (delay > 0) unlockedUntil[packageName] = now() + delay else unlockedUntil.remove(packageName)
            _state.value = AppLockState.WAITING_FOR_PROTECTED_APP
        }
    }

    /** Every app asks again, whatever delay was chosen. Called when the screen turns off. */
    fun lockAll() {
        _awaitedLock.value = null
        unlockedUntil.clear()
        _state.value = AppLockState.WAITING_FOR_PROTECTED_APP
    }

    /**
     * Records how a try ended. The try is saved first, with the time it happened, and its photo is
     * added after. That way it is on record even if the camera fails or Android stops WCMP.
     *
     * @return finishes when everything is saved. The camera needs the lock screen to stay until then.
     */
    fun onAuthenticationCompleted(packageName: String, result: AuthenticationResult): Job {
        val time = System.currentTimeMillis()
        if (result == AuthenticationResult.SUCCESS) {
            // Set before the lock screen closes. Otherwise the app coming back would be locked again.
            unlockedUntil[packageName] = WHILE_OPEN
            _awaitedLock.value = null
            _state.value = AppLockState.UNLOCKED
            onUnlocked(packageName)
        }
        return coroutineScope.launch {
            when (result) {
                AuthenticationResult.SUCCESS -> Unit
                AuthenticationResult.FAILED, AuthenticationResult.CANCELLED -> _state.value = AppLockState.DENIED
                AuthenticationResult.UNAVAILABLE, AuthenticationResult.ERROR -> _state.value = AppLockState.ERROR
            }
            val entry = entryFor(packageName, result, time, sessionManager?.currentSession?.value?.sessionId)
            // If the entry can't be saved, the photo is still worth having
            val saving = runCatching { securityRepository.insertSecurityEvent(entry) }
            sessionManager?.recordEvent()

            when (result) {
                AuthenticationResult.FAILED -> addPhoto(entry, EvidenceTrigger.AUTHENTICATION_FAILED)
                AuthenticationResult.CANCELLED -> addPhoto(entry, EvidenceTrigger.AUTHENTICATION_CANCELLED)
                else -> Unit
            }
            saving.getOrThrow()
        }
    }

    /**
     * Someone left while they were being asked, and WCMP only finds out now that the app is opened
     * again. There is no photo, because whoever is there now may be somebody else.
     */
    fun onLeftUnseen(packageName: String, time: Long) {
        coroutineScope.launch {
            val entry = entryFor(packageName, AuthenticationResult.CANCELLED, time, sessionId = null)
                .copy(photoProblem = PhotoProblem.SCREEN_GONE.name)
            securityRepository.insertSecurityEvent(entry)
            onFailedTry(entry.applicationLabel)
        }
    }

    private suspend fun addPhoto(entry: SecurityEventEntity, trigger: EvidenceTrigger) {
        val result = evidenceCoordinator.requestCapture(
            EvidenceCaptureRequest(
                trigger = trigger,
                preferredType = EvidenceType.FRONT_CAMERA_PHOTO,
                relatedEventId = entry.id,
                sessionId = entry.sessionId
            )
        )
        if (result is EvidenceCaptureResult.Success) sessionManager?.recordEvidence()
        securityRepository.setPhotoResult(entry.id, result.photoProblem())
        onFailedTry(entry.applicationLabel)
    }

    private fun entryFor(packageName: String, result: AuthenticationResult, time: Long, sessionId: String?) =
        SecurityEventEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            type = when (result) {
                AuthenticationResult.SUCCESS -> "AUTHENTICATION_SUCCESS"
                AuthenticationResult.FAILED -> "AUTHENTICATION_FAILED"
                AuthenticationResult.CANCELLED -> "AUTHENTICATION_CANCELLED"
                AuthenticationResult.UNAVAILABLE, AuthenticationResult.ERROR -> "AUTHENTICATION_ERROR"
            },
            severity = when (result) {
                AuthenticationResult.SUCCESS -> "INFO"
                AuthenticationResult.FAILED -> "HIGH"
                else -> "MEDIUM"
            },
            title = when (result) {
                AuthenticationResult.SUCCESS -> "App Unlocked"
                AuthenticationResult.FAILED -> "Authentication Failed"
                AuthenticationResult.CANCELLED -> "Authentication Cancelled"
                AuthenticationResult.UNAVAILABLE, AuthenticationResult.ERROR -> "Authentication Error"
            },
            description = when (result) {
                AuthenticationResult.SUCCESS -> "Authentication successful for $packageName"
                AuthenticationResult.FAILED -> "Failed to unlock $packageName"
                AuthenticationResult.CANCELLED -> "User cancelled unlock for $packageName"
                AuthenticationResult.UNAVAILABLE, AuthenticationResult.ERROR ->
                    "Authentication error ($result) for $packageName"
            },
            trigger = "Biometric / Device Credential",
            packageName = packageName,
            applicationLabel = appLabels[packageName],
            timestamp = time,
            evidenceCount = 0,
            duration = 0L,
            status = result.name,
            photoProblem = when (result) {
                AuthenticationResult.FAILED, AuthenticationResult.CANCELLED -> PhotoProblem.PENDING.name
                else -> null
            }
        )

    private companion object {
        const val WHILE_OPEN = Long.MAX_VALUE

        /** Seen on virtual phones: the home screen was up to 0.2 seconds late. */
        const val FASTEST_LEAVING_MILLIS = 500L
    }
}
