package com.example.nodistra.domain.usecase

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.nodistra.data.local.StorageManager
import com.example.nodistra.domain.engine.BlockEngine
import com.example.nodistra.domain.model.UserProfile
import kotlinx.coroutines.CancellationException
import java.time.LocalTime
import java.util.concurrent.TimeUnit

object MonitoringScheduler {

    const val minimumWindowMinutes = 15L

    private const val DAILY_WORK_NAME = "noDistra.daily"
    private const val SLEEP_WORK_NAME = "noDistra.sleep"

    fun sleepWindowMinutes(sleepTime: LocalTime, wakeTime: LocalTime): Int {
        val sleepMin = sleepTime.hour * 60 + sleepTime.minute
        val wakeMin = wakeTime.hour * 60 + wakeTime.minute

        val diff = wakeMin - sleepMin
        if (diff == 0) return 0
        return if (diff > 0) diff else diff + 24 * 60
    }

    fun start(context: Context, profile: UserProfile) {
        val workManager = WorkManager.getInstance(context.applicationContext)

        val dailyWork = PeriodicWorkRequestBuilder<BlockMonitoringWorker>(
            minimumWindowMinutes,
            TimeUnit.MINUTES
        ).build()

        workManager.enqueueUniquePeriodicWork(
            DAILY_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            dailyWork
        )

        workManager.cancelUniqueWork(SLEEP_WORK_NAME)

        val window = sleepWindowMinutes(profile.sleepTime, profile.wakeTime)
        if (window >= minimumWindowMinutes) {
            val sleepWork = PeriodicWorkRequestBuilder<BlockMonitoringWorker>(
                minimumWindowMinutes,
                TimeUnit.MINUTES
            ).build()

            workManager.enqueueUniquePeriodicWork(
                SLEEP_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                sleepWork
            )
        }
    }

    fun stop(context: Context) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        workManager.cancelUniqueWork(DAILY_WORK_NAME)
        workManager.cancelUniqueWork(SLEEP_WORK_NAME)
    }
}

class BlockMonitoringWorker(
    context: Context,
    workerParameters: WorkerParameters
) : CoroutineWorker(context, workerParameters) {

    override suspend fun doWork(): Result {
        return try {
            StorageManager.initialize(applicationContext)
            BlockEngine.reevaluate()
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.e(TAG, "Falló la reevaluación del bloqueo; se reintentará.", error)
            Result.retry()
        }
    }

    private companion object {
        const val TAG = "BlockMonitoringWorker"
    }
}