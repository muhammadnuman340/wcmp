package com.numan.wcmp.core.monitoring

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.graphics.PixelFormat
import android.os.PowerManager
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.numan.wcmp.R
import com.numan.wcmp.core.problems.Problems
import com.numan.wcmp.domain.protection.AppLockController
import com.numan.wcmp.domain.protection.AwaitedLock
import com.numan.wcmp.ui.theme.Ground
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

/**
 * Hides a locked app for as long as its lock screen has to wait.
 *
 * For five seconds after someone pressed Home, Android 10 and 11 don't let an app open a screen by itself.
 * Coming back through the recent apps in that time, a locked app could be read. An accessibility service may
 * draw over it at any time.
 */
class LockCover(
    private val service: AccessibilityService,
    private val windows: WindowManager = service.getSystemService(WindowManager::class.java)
) {
    private val power = service.getSystemService(PowerManager::class.java)
    private val keyguard = service.getSystemService(KeyguardManager::class.java)

    /** What is on the screen right now. */
    internal var view: TextView? = null
        private set

    val isShown: Boolean get() = view != null

    /** Runs for as long as the service does. */
    suspend fun follow(awaitedLock: Flow<AwaitedLock?>) = awaitedLock.collectLatest { app ->
        if (app == null) {
            // The lock screen has drawn itself, but that still has to reach the display
            delay(LOCK_APPEARS_MILLIS)
            hide()
        } else {
            delay(LOCK_OPENS_MILLIS)
            coverUntilTooLong(app.appName ?: app.packageName)
        }
    }

    private suspend fun coverUntilTooLong(appName: String) {
        var canCover = true
        var waited = 0L
        while (waited < LONGEST_WAIT_MILLIS) {
            // It would also be on top of the phone's own lock screen, and nobody could unlock the phone
            val isInUse = power.isInteractive && !keyguard.isKeyguardLocked
            if (!isInUse) hide() else if (canCover) canCover = show(appName)
            delay(LOOK_AGAIN_MILLIS)
            if (isInUse) waited += LOOK_AGAIN_MILLIS
        }
        // The cover must never stay. Without a lock screen by now, the app has to go
        Problems.note("Opening the lock screen", NOT_OPENED)
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        delay(HOME_OPENS_MILLIS)
        hide()
    }

    /** @return false when Android doesn't allow it. */
    private fun show(appName: String): Boolean {
        val words = service.getString(R.string.lock_title, appName)
        view?.let {
            if (it.text != words) it.text = words
            return true
        }
        val cover = CoverView(service).apply { text = words }
        val params = WindowManager.LayoutParams(
            MATCH_PARENT, MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Takes every touch, but leaves the keyboard and the phone's own buttons alone
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.OPAQUE
        )
        return try {
            windows.addView(cover, params)
            view = cover
            true
        } catch (e: RuntimeException) {
            Problems.note("Covering a locked app", e)
            false
        }
    }

    fun hide() {
        val cover = view ?: return
        view = null
        try {
            windows.removeViewImmediate(cover)
        } catch (e: RuntimeException) {
            Problems.note("Uncovering a locked app", e)
        }
    }

    /** Looks like the lock screen that comes after it. */
    @SuppressLint("ViewConstructor") // Never comes from a layout file
    private class CoverView(context: Context) : TextView(context) {
        init {
            val side = (28 * resources.displayMetrics.density).toInt()
            setPadding(side, 0, side, 0)
            setBackgroundColor(Ground.toArgb())
            setTextColor(android.graphics.Color.WHITE)
            typeface = resources.getFont(R.font.archivo_bold)
            textSize = 26f
            gravity = Gravity.CENTER
        }

        /** So that the service doesn't take it for an app. */
        override fun getAccessibilityClassName(): CharSequence = CLASS_NAME
    }

    companion object {
        val CLASS_NAME: String = LockCover::class.java.name

        /** The lock screen normally opens faster than this, and then nobody sees the cover. */
        private const val LOCK_OPENS_MILLIS = 300L
        private const val LOCK_APPEARS_MILLIS = 150L
        private const val LOOK_AGAIN_MILLIS = 100L

        /** Android makes the lock screen wait for five seconds at most. */
        private const val LONGEST_WAIT_MILLIS = 6_000L
        private const val HOME_OPENS_MILLIS = 500L

        // Shown in Settings under Problems. It doesn't name the app, because it can be copied and sent
        private const val NOT_OPENED = "Android didn't open it over a locked app, so WCMP went to the home " +
            "screen. Some phones have a setting for this, such as \"Display pop-up windows while running in " +
            "the background\"."
    }
}

/** Says when one of WCMP's own screens hides what is behind it. Call once, when it is created. */
fun AppLockController.follow(screen: ComponentActivity) =
    screen.lifecycle.addObserver(object : DefaultLifecycleObserver {
        override fun onResume(owner: LifecycleOwner) {
            // Not before it has drawn itself. Until then, the app behind it can still be seen
            screen.window.decorView.post {
                if (screen.lifecycle.currentState == Lifecycle.State.RESUMED) onWcmpInFront(true)
            }
        }

        override fun onPause(owner: LifecycleOwner) = onWcmpInFront(false)
    })
