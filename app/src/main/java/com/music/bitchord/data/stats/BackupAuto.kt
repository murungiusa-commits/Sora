package com.music.bitchord.data.stats

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.music.bitchord.data.settings.AppSettings
import java.util.concurrent.TimeUnit

/**
 * Weekly automatic copies of the full barstoolrev backup into the phone's
 * Downloads folder. Worked through WorkManager so the schedule survives
 * reboots and app updates without a foreground service.
 */
object BackupAuto {
    private const val WORK_NAME = "barstoolrev_weekly_backup"

    fun sync(context: Context, enabled: Boolean) {
        val app = context.applicationContext
        runCatching {
            val work = WorkManager.getInstance(app)
            if (!enabled) {
                work.cancelUniqueWork(WORK_NAME)
            } else {
                val request = PeriodicWorkRequestBuilder<BackupAutoWorker>(7, TimeUnit.DAYS).build()
                work.enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request,
                )
            }
        }
    }
}

class BackupAutoWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!AppSettings.autoBackupEnabled.value) return Result.success()
        val result = Backup.downloadToPhone(applicationContext)
        return if (result.isSuccess) Result.success() else Result.retry()
    }
}
