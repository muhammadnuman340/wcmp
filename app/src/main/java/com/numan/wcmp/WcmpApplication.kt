package com.numan.wcmp

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import com.numan.wcmp.core.access.PhoneAccess
import com.numan.wcmp.core.background.WcmpWorkManager
import com.numan.wcmp.core.monitoring.PhoneStarts
import com.numan.wcmp.core.problems.Problems
import com.numan.wcmp.core.security.DeviceAuth
import com.numan.wcmp.core.security.evidence.PhotoStore
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.data.local.preferences.WcmpPreferences
import com.numan.wcmp.domain.watch.PhoneEvent
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class WcmpApplication : Application() {

    private val applicationScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO +
            CoroutineExceptionHandler { _, error -> Problems.note("Starting up", error) }
    )

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            WcmpRepositoryProvider.lockPause.onScreenOff()
            // Without a screen lock there is nothing to ask for
            if (!DeviceAuth.hasScreenLock(context)) return
            WcmpRepositoryProvider.wcmpLock.lock()
            WcmpRepositoryProvider.getPhotoStore(context).forgetOpenPhotos()
        }
    }

    override fun onCreate() {
        super.onCreate()
        val startedAt = System.currentTimeMillis()
        // Here and not on a screen, because WCMP may be out of sight by then. For half a minute after
        // leaving it, it would open again without asking. Only the phone itself can send this
        registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
        val security = WcmpRepositoryProvider.getSecurityRepository(this)
        // If even this can't be saved there is nowhere left to say so
        val noteScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> })
        Problems.keepWith { place, detail ->
            val time = System.currentTimeMillis()
            noteScope.launch { security.addProblem(place, detail, time) }
        }
        applicationScope.launch { security.markInterruptedPhotos(startedAt) }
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
        applicationScope.launch { PhotoStore.deleteLeftovers(cacheDir) }
        applicationScope.launch {
            WcmpWorkManager(this@WcmpApplication).apply {
                scheduleInstalledAppsSync()
                scheduleCleanup()
            }
        }
    }
}
