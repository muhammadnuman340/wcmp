package com.numan.wcmp

import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import com.numan.wcmp.core.access.PhoneAccess
import com.numan.wcmp.core.evidence.CameraScreen
import com.numan.wcmp.core.security.AndroidWcmpAuthenticator
import com.numan.wcmp.core.security.DeviceAuth
import com.numan.wcmp.core.security.secureWindow
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.domain.protection.AuthenticationResult
import com.numan.wcmp.feature.applock.AppLockScreen
import com.numan.wcmp.feature.applock.LockPrompt
import com.numan.wcmp.feature.welcome.WelcomeScreen
import com.numan.wcmp.ui.WcmpShell
import com.numan.wcmp.ui.WcmpThemeFromSettings
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** WCMP itself, behind the same lock as the apps it protects. */
class MainActivity : FragmentActivity() {

    private val lock = WcmpRepositoryProvider.wcmpLock
    private var prompt by mutableStateOf(LockPrompt.WAITING)
    private var authJob: Job? = null
    private var hasAsked = false

    /** When the phone's question last opened. */
    private var askedAt = 0L
    private var hiddenAt: Long? = null

    /** A question was called off, and may still be on the screen. */
    private var hasClosedQuestion = false
    private var opensActivity by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        secureWindow()
        CameraScreen.add(this) // For the test photo in Settings
        enableEdgeToEdge()
        // Not again after the phone was turned sideways
        if (savedInstanceState == null) readRequest(intent)
        setContent {
            val isUnlocked by lock.isUnlocked.collectAsStateWithLifecycle()
            val settings = remember { WcmpRepositoryProvider.getSecurityRepository(this) }
            val hasSeenWelcome by settings.welcomeSeen.collectAsStateWithLifecycle(null)
            WcmpThemeFromSettings(alwaysDark = !isUnlocked || hasSeenWelcome == false) {
                // Unlocking again brings back the same tab, search and scroll position
                val savedPlaces = rememberSaveableStateHolder()
                if (isUnlocked && hasSeenWelcome == false) {
                    WelcomeScreen(onDone = { lifecycleScope.launch { settings.setWelcomeSeen() } })
                } else if (isUnlocked) {
                    if (hasSeenWelcome == null) return@WcmpThemeFromSettings
                    savedPlaces.SaveableStateProvider("shell") {
                        WcmpShell(opensActivity, onOpenedActivity = { opensActivity = false })
                    }
                } else {
                    AppLockScreen(
                        appName = stringResource(R.string.app_name),
                        prompt = prompt,
                        onUnlock = ::onUnlockTapped,
                        onLeave = { moveTaskToBack(true) },
                        onOpenSettings = { PhoneAccess.openScreenLockSettings(this) }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readRequest(intent)
    }

    /** Only says what to show once WCMP is unlocked. It never unlocks anything. */
    private fun readRequest(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_OPENS_ACTIVITY, false)) opensActivity = true
    }

    override fun onStart() {
        super.onStart()
        // An answer to a question from long ago must not open WCMP now
        val hiddenFor = hiddenAt?.let { SystemClock.elapsedRealtime() - it } ?: 0
        hiddenAt = null
        if (hiddenFor > OLD_QUESTION_MILLIS) forgetQuestion()
        lock.onReturn()
        // With no PIN or fingerprint on the phone there is nothing to check against.
        // Home then asks the user to set one before anything can be locked.
        if (!DeviceAuth.hasScreenLock(this)) lock.unlock()
        forgetPhotosIfLocked()
    }

    override fun onResume() {
        super.onResume()
        if (!lock.isUnlocked.value && !hasAsked) askToUnlock()
    }

    override fun onStop() {
        super.onStop()
        // Android 10 checks the PIN on a screen of its own, which stops this one for a moment
        if (authJob?.isActive != true) hasAsked = false
        if (isChangingConfigurations) return
        hiddenAt = SystemClock.elapsedRealtime()
        if (getSystemService(PowerManager::class.java).isInteractive) {
            lock.onLeave()
        } else {
            lock.lock()
            // Unless that is on a screen of Android's own, which has to be gone before WCMP can ask again
            if (!DeviceAuth.asksOnItsOwnScreen(this)) forgetQuestion()
        }
        forgetPhotosIfLocked()
    }

    private fun forgetQuestion() {
        if (authJob?.isActive != true) return
        authJob?.cancel()
        hasAsked = false
        hasClosedQuestion = true
    }

    /** Always brings the question, whatever became of the last one. */
    private fun onUnlockTapped() {
        val isLost = askedAt != 0L &&
            SystemClock.elapsedRealtime() - askedAt > AndroidWcmpAuthenticator.LONGEST_DRAW_MILLIS
        if (isLost) forgetQuestion()
        askToUnlock()
    }

    private fun askToUnlock() {
        if (authJob?.isActive == true) return
        hasAsked = true
        askedAt = 0
        prompt = LockPrompt.WAITING
        authJob = lifecycleScope.launch {
            withResumed {}
            if (hasClosedQuestion) {
                // The phone first has to take that one off the screen
                delay(200)
                hasClosedQuestion = false
            }
            val result = AndroidWcmpAuthenticator(
                activity = this@MainActivity,
                title = getString(R.string.unlock_app, getString(R.string.app_name)),
                subtitle = getString(R.string.unlock_subtitle),
                onAsked = { askedAt = SystemClock.elapsedRealtime() }
            ).authenticate()
            when (result) {
                AuthenticationResult.SUCCESS -> {
                    lock.unlock()
                    // Android's own PIN screen covers this one. If this one doesn't come back, nobody opened WCMP
                    if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) lock.onLeave()
                    // If the screen turns off for a moment, this screen may never hear that it was gone
                    hasAsked = false
                }
                AuthenticationResult.CANCELLED -> {
                    prompt = LockPrompt.WAITING
                    askAgainIfGone()
                }
                AuthenticationResult.FAILED -> prompt = LockPrompt.NO_MATCH
                AuthenticationResult.ERROR,
                AuthenticationResult.UNAVAILABLE -> prompt = LockPrompt.PROBLEM
            }
        }
    }

    /** Whoever closed the question is back here soon. The others went elsewhere, and are asked when they return. */
    private fun askAgainIfGone() = lifecycleScope.launch {
        delay(COMES_BACK_MILLIS)
        val isGone = !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        if (isGone && authJob?.isActive != true) hasAsked = false
    }

    private fun forgetPhotosIfLocked() {
        if (!lock.isUnlocked.value) WcmpRepositoryProvider.getPhotoStore(this).forgetOpenPhotos()
    }

    companion object {
        /** Longer than anyone needs for a PIN. Android 10 hides this screen while it asks for one. */
        private const val OLD_QUESTION_MILLIS = 120_000L
        private const val COMES_BACK_MILLIS = 1_000L
        const val EXTRA_OPENS_ACTIVITY = "EXTRA_OPENS_ACTIVITY"
    }
}
