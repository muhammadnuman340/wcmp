package com.numan.wcmp.core.background.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.numan.wcmp.core.problems.Problems
import com.numan.wcmp.data.WcmpRepositoryProvider

/** Deletes old activity once a day, if the owner chose to. */
class CleanupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        WcmpRepositoryProvider.getActivityCleaner(applicationContext).clean()
        Result.success()
    } catch (e: Exception) {
        Problems.note("Deleting old activity", e)
        Result.retry()
    }
}
