package com.numan.wcmp

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.camera.camera2.Camera2Config
import androidx.camera.core.CameraXConfig
import androidx.startup.AppInitializer
import androidx.work.WorkManagerInitializer
import com.numan.wcmp.core.access.PhoneAccess
import com.numan.wcmp.core.background.WcmpWorkManager
import com.numan.wcmp.core.monitoring.PhoneStarts
import com.numan.wcmp.core.problems.Problems
import com.numan.wcmp.core.security.DeviceAuth
import com.numan.wcmp.core.security.evidence.PhotoStore
import com.numan.wcmp.data.BeforeUnlock
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.data.local.preferences.WcmpPreferences
import com.numan.wcmp.domain.watch.PhoneEvent
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class WcmpApplication : Application(), CameraXConfig.Provider {

    private val applicationScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO +
            CoroutineExceptionHandler { _, error -> Problems.note("Starting up", error) }
    )
    private val processStartedAt = System.currentTimeMillis()
    private val hasStarted = AtomicBoolean()

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            WcmpRepositoryProvider.lockPause.onScreenOff()
            // Without a screen lock there is nothing to ask for
            if (!DeviceAuth.hasScreenLock(context)) return
            WcmpRepositoryProvider.wcmpLock.lock()
            WcmpRepositoryProvider.getPhotoStore(context).forgetOpenPhotos()
        }
    }

    private val firstUnlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = startIfUnlocked()
    }

    override fun onCreate() {
        super.onCreate()
        // If even this can't be saved there is nowhere left to say so
        val noteScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> })
        Problems.keepWith { place, detail ->
            val time = System.currentTimeMillis()
            noteScope.launch {
                val isUnlocked = BeforeUnlock.isOver(this@WcmpApplication)
                val notes = if (isUnlocked) WcmpRepositoryProvider.getSecurityRepository(this@WcmpApplication)
                else WcmpRepositoryProvider.getEarlyRepository(this@WcmpApplication)
                notes.addProblem(place, detail, time)
            }
        }
        applicationScope.launch {
            PhotoStore.deleteLeftovers(BeforeUnlock(applicationContext).storage.cacheDir, processStartedAt)
        }
        if (!BeforeUnlock.isOver(this)) {
            registerReceiver(firstUnlockReceiver, IntentFilter(Intent.ACTION_USER_UNLOCKED))
        }
        startIfUnlocked()
    }

    /**
     * Really starts WCMP, once. A wrong PIN right after a restart runs it before the phone was ever unlocked,
     * and none of this can work then, because Android still keeps its files locked.
     */
    fun startIfUnlocked() {
        if (!BeforeUnlock.isOver(this) || hasStarted.getAndSet(true)) return
        // Here and not on a screen, because WCMP may be out of sight by then. For half a minute after
        // leaving it, it would open again without asking. Only the phone itself can send this
        registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
        val security = WcmpRepositoryProvider.getSecurityRepository(this)
        applicationScope.launch { security.markInterruptedPhotos(processStartedAt) }
        applicationScope.launch { WcmpRepositoryProvider.moveEarlyTries(applicationContext) }
        applicationScope.launch { WcmpRepositoryProvider.prepareForRestart(applicationContext) }
        applicationScope.launch { WcmpRepositoryProvider.newProtectionLog(applicationContext).run() }
        applicationScope.launch {
            if (WcmpPreferences(applicationContext).autoProtectionEnabled.first()) {
                WcmpRepositoryProvider.getSecurityEngine(applicationContext).start()
            }
        }
        // Carries on if the phone restarted while it was being watched
        applicationScope.launch {
            val watcher = WcmpRepositoryProvider.getPhoneWatcher(applicationContext)
            PhoneStarts(applicationContext).newStart()?.let { watcher.add(PhoneEvent.SwitchedOn(it)) }
        }
        applicationScope.launch {
            if (PhoneAccess.hearsPhoneLock(applicationContext)) {
                WcmpRepositoryProvider.getPhoneLockLog(applicationContext)
            }
        }
        applicationScope.launch { WcmpRepositoryProvider.offerToLockNewApps(applicationContext) }
        applicationScope.launch { PhotoStore.deleteLeftovers(cacheDir, processStartedAt) }
        applicationScope.launch {
            // Android does this itself, but not yet for an app that already ran before the first unlock
            AppInitializer.getInstance(applicationContext).initializeComponent(WorkManagerInitializer::class.java)
            WcmpWorkManager(this@WcmpApplication).apply {
                scheduleInstalledAppsSync()
                scheduleCleanup()
            }
        }
    }

    /** Without this, the camera library looks for its settings in a place that is closed before the first unlock. */
    override fun getCameraXConfig(): CameraXConfig = Camera2Config.defaultConfig()
}
