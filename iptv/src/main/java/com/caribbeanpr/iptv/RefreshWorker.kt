package com.caribbeanpr.iptv

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.caribbeanpr.core.Core
import java.util.concurrent.TimeUnit

/** Actualización programada de listas y EPG en segundo plano. */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Core.init(applicationContext)
        val repo = IptvRepository.fromCore(applicationContext)
        repo.refreshAll(onlyAuto = true)
        repo.refreshEpg()
        return Result.success()
    }
}

object IptvScheduler {
    private const val WORK_NAME = "caribbeanpr-refresh"

    fun schedule(context: Context, hours: Int) {
        val wm = WorkManager.getInstance(context)
        if (hours <= 0) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(hours.toLong(), TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }
}
