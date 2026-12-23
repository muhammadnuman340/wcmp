package com.numan.wcmp.feature.applock

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import com.numan.wcmp.R
import com.numan.wcmp.core.access.PhoneAccess
import com.numan.wcmp.core.apps.DeviceImageSource
import com.numan.wcmp.core.evidence.AndroidCameraCaptureStrategy
import com.numan.wcmp.core.evidence.CameraScreen
import com.numan.wcmp.core.monitoring.follow
import com.numan.wcmp.core.security.AndroidWcmpAuthenticator
import com.numan.wcmp.core.security.DeviceAuth
import com.numan.wcmp.core.security.secureWindow
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.domain.protection.AuthenticationResult
import com.numan.wcmp.ui.WcmpThemeFromSettings
import com.numan.wcmp.ui.components.LocalImageSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Covers a locked app until the owner unlocks it. */
class AppLockActivity : FragmentActivity() {

    private var lockedPackage by mutableStateOf("")
    private var lockedName by mutableStateOf("")
    private var prompt by mutableStateOf(LockPrompt.WAITING)
    private var authJob: Job? = null

    /** The last try being saved, with its photo. The camera only works while this screen is up. */
    private var saving: Job? = null
    private var leaving: Job? = null

    /** When this screen was last hidden, until it is back. What was going on then belongs to an earlier visit. */
    private var hiddenAt: Long? = null

    /** When the locked app was opened. */
    private var openedAt = 0L

    /** When the phone's question last opened. */
    private var askedAt = 0L

    /** That they went elsewhere from the PIN screen that is still open. */
    private var isLeavingSaved = false

    /** A question was called off, and may still be on the screen. */
    private var hasClosedQuestion = false

    /** They went to another app after being asked. This screen itself can hear of that much later. */
    private var isElsewhere = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        secureWindow()
        CameraScreen.add(this)
        enableEdgeToEdge()

        // Android 16 no longer calls onBackPressed for back gestures. Without this callback,
        // going back would close the lock screen and reveal the locked app.
        onBackPressedDispatcher.addCallback(this) { leave() }

        if (!readTarget(intent)) return finish()

        val controller = WcmpRepositoryProvider.getAppLockController(applicationContext)
        controller.follow(this)
        lifecycleScope.launch { controller.leftWhileAsked.collect(::onLeftPinScreen) }
        lifecycleScope.launch { controller.elsewhere.collect { if (it != packageName) isElsewhere = true } }

        val images = DeviceImageSource(applicationContext, WcmpRepositoryProvider.getPhotoStore(this))
        setContent {
            val isTakingPhoto by CameraScreen.isTakingPhoto.collectAsStateWithLifecycle()
            WcmpThemeFromSettings(alwaysDark = true) {
                CompositionLocalProvider(LocalImageSource provides images) {
                    AppLockScreen(
                        appName = lockedName,
                        packageName = lockedPackage,
                        prompt = prompt,
                        isTakingPhoto = isTakingPhoto,
                        onUnlock = ::onUnlockTapped,
                        onLeave = ::leave,
                        onOpenSettings = { PhoneAccess.openScreenLockSettings(this) }
                    )
                }
            }
        }
    }

    /**
     * A locked app was opened: another one while this screen was up, or any after it was hidden.
     * The same app opening one more window while this screen is up is not a new visit.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val previous = lockedPackage
        if (!readTarget(intent)) return
        val isSameApp = lockedPackage == previous
        if (isSameApp && authJob?.isActive == true && hasJustCoveredPin()) {
            startOver()
            askToUnlock()
            return
        }
        val hiddenAt = hiddenAt
        val isBackDuringPhoto = isElsewhere && leaving?.isActive == true
        if (hiddenAt == null && isSameApp && !isBackDuringPhoto) return

        // They left while they were being asked, and nobody has written that down yet
        if (hiddenAt != null && authJob?.isActive == true && !isLeavingSaved) {
            WcmpRepositoryProvider.getAppLockController(applicationContext).onLeftUnseen(previous, hiddenAt)
        }
        startOver()
    }

    /**
     * Android 10 asks for the PIN on a screen of its own. An app that draws its first window late
     * brings this screen back over that one, which nobody asked for. Going home and opening the
     * app again takes a person longer. Newer phones show the question on top of this screen.
     */
    private fun hasJustCoveredPin() = Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q &&
        SystemClock.elapsedRealtime() - askedAt < JUST_ASKED_MILLIS

    /**
     * Someone went elsewhere from Android's own PIN screen, which doesn't say so. This only writes it down.
     * The question stays, because a phone maker's PIN screen could look like another app from here.
     */
    private fun onLeftPinScreen(inFront: String) {
        if (!DeviceAuth.asksOnItsOwnScreen(this) || authJob?.isActive != true || askedAt == 0L) return
        if (isLeavingSaved || inFront == DeviceAuth.pinScreenPackage(this)) return
        isLeavingSaved = true
        report(lockedPackage, AuthenticationResult.CANCELLED)
    }

    /** Nothing from an earlier visit may open the app, or send someone away. */
    private fun startOver() {
        isLeavingSaved = false
        if (authJob?.isActive == true) hasClosedQuestion = true
        authJob?.cancel()
        leaving?.cancel()
        prompt = LockPrompt.WAITING
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        hiddenAt = System.currentTimeMillis()
        // Android's own PIN screen covers this one, and still waits for the PIN when the phone is back in use
        if (DeviceAuth.asksOnItsOwnScreen(this)) return
        if (!isScreenOn() && (authJob?.isActive == true || leaving?.isActive == true)) startOver()
    }

    override fun onResume() {
        super.onResume()
        hiddenAt = null
        // The user may have just set a screen lock in Android settings
        if (prompt == LockPrompt.NO_SCREEN_LOCK && DeviceAuth.isAvailable(this)) {
            prompt = LockPrompt.WAITING
        }
        if (prompt == LockPrompt.WAITING) askToUnlock()
    }

    private fun readTarget(intent: Intent): Boolean {
        val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME) ?: return false
        if (packageName != lockedPackage || hiddenAt != null) openedAt = SystemClock.elapsedRealtime()
        lockedPackage = packageName
        lockedName = intent.getStringExtra(EXTRA_APPLICATION_NAME) ?: packageName
        return true
    }

    /** Always brings the question, whatever became of the last one. */
    private fun onUnlockTapped() {
        val isLost = askedAt != 0L &&
            SystemClock.elapsedRealtime() - askedAt > AndroidWcmpAuthenticator.LONGEST_DRAW_MILLIS
        if (authJob?.isActive == true && isLost) startOver()
        askToUnlock()
    }

    private fun askToUnlock() {
        if (authJob?.isActive == true || leaving?.isActive == true) return
        val target = lockedPackage
        prompt = LockPrompt.WAITING
        askedAt = 0
        isElsewhere = false
        authJob = lifecycleScope.launch {
            if (hasClosedQuestion) {
                // The phone first has to take that one off the screen
                withResumed {}
                delay(200)
                hasClosedQuestion = false
            }
            if (DeviceAuth.asksOnItsOwnScreen(this@AppLockActivity)) {
                // The locked app still has to draw its first window, which brings this screen back over
                // the phone's PIN screen. That one stays behind, and would ask for the PIN a second time
                delay(openedAt + APP_DRAWS_MILLIS - SystemClock.elapsedRealtime())
            }
            val result = AndroidWcmpAuthenticator(
                activity = this@AppLockActivity,
                title = getString(R.string.unlock_app, lockedName),
                subtitle = getString(R.string.unlock_subtitle),
                maxMisreads = WcmpRepositoryProvider.photoAfter,
                onAsked = { askedAt = SystemClock.elapsedRealtime() }
            ).authenticate()

            // The phone going to sleep also ends the check, but nobody walked away
            if (result == AuthenticationResult.CANCELLED && !isScreenOn()) return@launch

            report(target, result)
            when (result) {
                AuthenticationResult.SUCCESS -> finish()
                AuthenticationResult.CANCELLED -> goHomeOnceSaved()
                AuthenticationResult.FAILED -> prompt = LockPrompt.NO_MATCH
                AuthenticationResult.ERROR -> prompt = LockPrompt.PROBLEM
                AuthenticationResult.UNAVAILABLE -> prompt = LockPrompt.NO_SCREEN_LOCK
            }
        }
    }

    private fun leave() {
        if (leaving?.isActive == true) return
        val wasAsking = authJob?.isActive == true
        authJob?.cancel()
        // After a failed try there is already an entry for this visit
        if (wasAsking || prompt == LockPrompt.WAITING) {
            report(lockedPackage, AuthenticationResult.CANCELLED)
        }
        goHomeOnceSaved()
    }

    /** Keeps the app covered until the photo is taken, then leaves. */
    private fun goHomeOnceSaved() {
        leaving = lifecycleScope.launch {
            // Usually over before anyone could read it, when there is no photo to take
            val notice = launch {
                delay(200)
                prompt = LockPrompt.LEAVING
            }
            withTimeoutOrNull(AndroidCameraCaptureStrategy.LONGEST_WAIT_MILLIS) { saving?.join() }
            notice.cancel()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                goHome()
            } else {
                // They have gone somewhere else, or the screen is off. Closing now could uncover the
                // app, so this screen stays and asks again when it is back.
                prompt = LockPrompt.WAITING
            }
        }
    }

    private fun report(packageName: String, result: AuthenticationResult) {
        saving = WcmpRepositoryProvider.getAppLockController(applicationContext)
            .onAuthenticationCompleted(packageName, result)
    }

    private fun isScreenOn() = getSystemService(PowerManager::class.java).isInteractive

    private fun goHome() {
        startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finish()
    }

    companion object {
        private const val JUST_ASKED_MILLIS = 2_000L
        private const val APP_DRAWS_MILLIS = 1_500L
        const val EXTRA_PACKAGE_NAME = "EXTRA_PACKAGE_NAME"
        const val EXTRA_APPLICATION_NAME = "EXTRA_APPLICATION_NAME"
    }
}
