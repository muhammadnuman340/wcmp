package com.numan.wcmp.core.monitoring

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.domain.watch.PhoneEvent
import com.numan.wcmp.feature.applock.AppLockActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Reports which app is on screen. Reads package names only, never window content. */
class WcmpAccessibilityService : AccessibilityService() {

    private val ignoredSystemPackages = setOf(
        "com.android.systemui",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
        "android"
    )

    private val simCards = SimCards { SimCards.readSlots(this) }

    private val phoneReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val time = System.currentTimeMillis()
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> AccessibilityForegroundMonitor.onScreenOff()
                Intent.ACTION_USER_PRESENT -> AccessibilityForegroundMonitor.onPhoneUnlocked()
                Intent.ACTION_POWER_CONNECTED -> tell(PhoneEvent.Charger(isConnected = true, time))
                Intent.ACTION_POWER_DISCONNECTED -> tell(PhoneEvent.Charger(isConnected = false, time))
                Intent.ACTION_SHUTDOWN -> tell(PhoneEvent.SwitchedOff(time))
            }
            // Not every phone says that a card changed, so look each time that something happens
            simCards.changes().forEach { isIn -> tell(PhoneEvent.SimCard(isIn, time)) }
        }
    }

    private val appReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // An update removes the old version and installs the new one
            if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            val packageName = intent.data?.schemeSpecificPart ?: return
            val time = System.currentTimeMillis()
            when (intent.action) {
                Intent.ACTION_PACKAGE_ADDED -> tell(PhoneEvent.AppInstalled(packageName, time))
                Intent.ACTION_PACKAGE_REMOVED -> tell(PhoneEvent.AppRemoved(packageName, time))
            }
        }
    }

    private fun tell(event: PhoneEvent) = AccessibilityForegroundMonitor.onPhoneEvent(event)
    private var isReceiverRegistered = false
    private var cover: LockCover? = null
    private var coverScope: CoroutineScope? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (!isReceiverRegistered) {
            // ACTION_USER_PRESENT comes from the phone's own lock screen, which is a separate app. With
            // RECEIVER_NOT_EXPORTED Android never delivers it. Only the phone can send any of these.
            ContextCompat.registerReceiver(
                this,
                phoneReceiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_USER_PRESENT)
                    addAction(Intent.ACTION_POWER_CONNECTED)
                    addAction(Intent.ACTION_POWER_DISCONNECTED)
                    addAction(Intent.ACTION_SHUTDOWN)
                    addAction(SimCards.ACTION_CHANGED)
                },
                ContextCompat.RECEIVER_EXPORTED
            )
            ContextCompat.registerReceiver(
                this,
                appReceiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_PACKAGE_ADDED)
                    addAction(Intent.ACTION_PACKAGE_REMOVED)
                    addDataScheme("package")
                },
                ContextCompat.RECEIVER_EXPORTED
            )
            simCards.changes() // Remembers which cards are in
            isReceiverRegistered = true
        }
        coverLockedApps()
        AccessibilityForegroundMonitor.onServiceConnected()
    }

    private fun coverLockedApps() {
        val controller = WcmpRepositoryProvider.getAppLockController(applicationContext)
        val cover = cover ?: LockCover(this).also { cover = it }
        coverScope?.cancel()
        coverScope = MainScope().also { it.launch { cover.follow(controller.awaitedLock) } }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val packageName = event.packageName?.toString() ?: return
        val className = event.className?.toString()
        if (isIgnored(packageName, className)) return

        // An event without a time would look like one from long ago
        val seenAt = event.eventTime.takeIf { it > 0 } ?: SystemClock.uptimeMillis()
        AccessibilityForegroundMonitor.onForegroundPackageChanged(packageName, seenAt)
    }

    private fun isIgnored(packageName: String, className: String?): Boolean {
        if (packageName in ignoredSystemPackages) return true

        // Many home screens have a page of the Google app beside them, which announces itself each time
        // the home screen opens. The Google app itself comes with the name of one of its own screens
        if (packageName == GOOGLE_APP && className?.startsWith("android.") == true) return true

        // A keyboard opening on top of an app does not mean the user left it
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        if (imm?.enabledInputMethodList?.any { it.packageName == packageName } == true) return true

        // Android 10 asks for the PIN on a screen of its Settings app. If that app is locked too,
        // covering this one would make it impossible to unlock anything
        if (className != null && PIN_SCREEN.containsMatchIn(className)) return true

        // The lock screen and the cover sit on top of the protected app, so they must not end its session
        return packageName == this.packageName &&
            (className == AppLockActivity::class.java.name || className == LockCover.CLASS_NAME)
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        stopMonitoring()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stopMonitoring()
        super.onDestroy()
    }

    private fun stopMonitoring() {
        if (isReceiverRegistered) {
            unregisterReceiver(phoneReceiver)
            unregisterReceiver(appReceiver)
            isReceiverRegistered = false
        }
        coverScope?.cancel()
        cover?.hide()
        AccessibilityForegroundMonitor.onServiceDisconnected()
    }

    private companion object {
        const val GOOGLE_APP = "com.google.android.googlequicksearchbox"

        /** Android has ConfirmLockPassword and ConfirmDeviceCredentialActivity. Phone makers can have their own. */
        val PIN_SCREEN = Regex("""\.\w*Confirm\w*(Lock|Credential|Password|Pattern|Pin)""")
    }
}
