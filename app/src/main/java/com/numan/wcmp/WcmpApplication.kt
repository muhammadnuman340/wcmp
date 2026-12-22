package com.numan.wcmp

import android.app.Application
import com.numan.wcmp.core.background.WcmpWorkManager
import com.numan.wcmp.core.security.evidence.PhotoStore
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.data.local.preferences.WcmpPreferences
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class WcmpApplication : Application() {

    private val applicationScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }
    )

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            if (WcmpPreferences(applicationContext).autoProtectionEnabled.first()) {
                WcmpRepositoryProvider.getSecurityEngine(applicationContext).start()
            }
        }
        // Carries on if the phone restarted while it was being watched
        applicationScope.launch { WcmpRepositoryProvider.getPhoneWatcher(applicationContext) }
        applicationScope.launch { PhotoStore.deleteLeftovers(cacheDir) }
        applicationScope.launch {
            WcmpWorkManager(this@WcmpApplication).apply {
                scheduleInstalledAppsSync()
                scheduleCleanup()
            }
        }
    }
}
