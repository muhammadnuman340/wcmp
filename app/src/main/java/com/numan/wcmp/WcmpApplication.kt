package com.numan.wcmp

import android.app.Application
import com.numan.wcmp.core.background.WcmpWorkManager
import com.numan.wcmp.core.problems.Problems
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
        SupervisorJob() + Dispatchers.IO +
            CoroutineExceptionHandler { _, error -> Problems.note("Starting up", error) }
    )

    override fun onCreate() {
        super.onCreate()
        val startedAt = System.currentTimeMillis()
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
