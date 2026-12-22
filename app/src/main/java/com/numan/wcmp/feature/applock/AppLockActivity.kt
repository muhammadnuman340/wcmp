package com.numan.wcmp.feature.applock

import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import com.numan.wcmp.R
import com.numan.wcmp.core.access.PhoneAccess
import com.numan.wcmp.core.apps.DeviceImageSource
import com.numan.wcmp.core.security.AndroidWcmpAuthenticator
import com.numan.wcmp.core.security.DeviceAuth
import com.numan.wcmp.core.security.secureWindow
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.domain.protection.AuthenticationResult
import com.numan.wcmp.ui.WcmpThemeFromSettings
import com.numan.wcmp.ui.components.LocalImageSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Covers a locked app until the owner unlocks it. */
class AppLockActivity : FragmentActivity() {

    private var lockedPackage by mutableStateOf("")
    private var lockedName by mutableStateOf("")
    private var prompt by mutableStateOf(LockPrompt.WAITING)
    private var authJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        secureWindow()
        enableEdgeToEdge()

        // Android 16 no longer calls onBackPressed for back gestures. Without this callback,
        // going back would close the lock screen and reveal the locked app.
        onBackPressedDispatcher.addCallback(this) { leave() }

        if (!readTarget(intent)) return finish()

        val images = DeviceImageSource(applicationContext, WcmpRepositoryProvider.getPhotoStore(this))
        setContent {
            WcmpThemeFromSettings(alwaysDark = true) {
                CompositionLocalProvider(LocalImageSource provides images) {
                    AppLockScreen(
                        appName = lockedName,
                        packageName = lockedPackage,
                        prompt = prompt,
                        onUnlock = ::askToUnlock,
                        onLeave = ::leave,
                        onOpenSettings = { PhoneAccess.openScreenLockSettings(this) }
                    )
                }
            }
        }
    }

    /** A second locked app was opened while this screen was still up. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val previous = lockedPackage
        if (!readTarget(intent)) return
        if (lockedPackage != previous) {
            authJob?.cancel()
            prompt = LockPrompt.WAITING
        }
    }

    override fun onResume() {
        super.onResume()
        // The user may have just set a screen lock in Android settings
        if (prompt == LockPrompt.NO_SCREEN_LOCK && DeviceAuth.isAvailable(this)) {
            prompt = LockPrompt.WAITING
        }
        if (prompt == LockPrompt.WAITING) askToUnlock()
    }

    private fun readTarget(intent: Intent): Boolean {
        val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME) ?: return false
        lockedPackage = packageName
        lockedName = intent.getStringExtra(EXTRA_APPLICATION_NAME) ?: packageName
        return true
    }

    private fun askToUnlock() {
        if (authJob?.isActive == true) return
        val target = lockedPackage
        prompt = LockPrompt.WAITING
        authJob = lifecycleScope.launch {
            // The phone ignores the request, without telling us, unless this screen is in front
            withResumed {}
            val result = AndroidWcmpAuthenticator(
                activity = this@AppLockActivity,
                title = getString(R.string.unlock_app, lockedName),
                subtitle = getString(R.string.unlock_subtitle)
            ).authenticate()

            // The phone going to sleep also ends the check, but nobody walked away
            if (result == AuthenticationResult.CANCELLED && !isScreenOn()) return@launch

            report(target, result)
            when (result) {
                AuthenticationResult.SUCCESS -> finish()
                AuthenticationResult.CANCELLED -> goHome()
                AuthenticationResult.FAILED -> prompt = LockPrompt.NO_MATCH
                AuthenticationResult.ERROR -> prompt = LockPrompt.PROBLEM
                AuthenticationResult.UNAVAILABLE -> prompt = LockPrompt.NO_SCREEN_LOCK
            }
        }
    }

    private fun leave() {
        val wasAsking = authJob?.isActive == true
        authJob?.cancel()
        // After a failed try there is already an entry for this visit
        if (wasAsking || prompt == LockPrompt.WAITING) {
            report(lockedPackage, AuthenticationResult.CANCELLED)
        }
        goHome()
    }

    private fun report(packageName: String, result: AuthenticationResult) {
        WcmpRepositoryProvider.getAppLockController(applicationContext)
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
        const val EXTRA_PACKAGE_NAME = "EXTRA_PACKAGE_NAME"
        const val EXTRA_APPLICATION_NAME = "EXTRA_APPLICATION_NAME"
    }
}
