package com.numan.wcmp.core.background

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.numan.wcmp.core.background.workers.CleanupWorker
import com.numan.wcmp.core.background.workers.InstalledAppsSyncWorker
import java.util.concurrent.TimeUnit

class WcmpWorkManager(context: Context) : WcmpWorkScheduler {

    private val workManager = WorkManager.getInstance(context)

    companion object {
        const val SYNC_WORK_NAME = "WCMP_INSTALLED_APPS_SYNC"
        const val CLEANUP_WORK_NAME = "WCMP_CLEANUP"
    }

    override fun scheduleInstalledAppsSync() {
        // Periodic sync to detect new apps, but not aggressive polling.
        // Once a day is reasonable for background discovery.
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<InstalledAppsSyncWorker>(24, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()

        workManager.enqueueUniquePeriodicWork(
            SYNC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    override fun scheduleCleanup() {
        workManager.enqueueUniquePeriodicWork(
            CLEANUP_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<CleanupWorker>(24, TimeUnit.HOURS).build()
        )
    }
}
