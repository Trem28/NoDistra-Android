package com.example.nodistra.domain.usecase

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.nodistra.domain.model.UserProfile
import com.example.nodistra.service.BlockSchedulerWorker
import java.time.LocalTime
import java.util.concurrent.TimeUnit

object MonitoringScheduler {

    const val minimumWindowMinutes = 15L

    private const val WORK_NAME = "noDistra.blockScheduler"
    private const val OLD_DAILY_WORK_NAME = "noDistra.daily"
    private const val OLD_SLEEP_WORK_NAME = "noDistra.sleep"

    fun sleepWindowMinutes(sleepTime: LocalTime, wakeTime: LocalTime): Int {
        val sleepMin = sleepTime.hour * 60 + sleepTime.minute
        val wakeMin = wakeTime.hour * 60 + wakeTime.minute

        val diff = wakeMin - sleepMin
        if (diff == 0) return 0
        return if (diff > 0) diff else diff + 24 * 60
    }

    fun start(context: Context, profile: UserProfile) {
        val workManager = WorkManager.getInstance(context.applicationContext)

        workManager.cancelUniqueWork(OLD_DAILY_WORK_NAME)
        workManager.cancelUniqueWork(OLD_SLEEP_WORK_NAME)

        val request = PeriodicWorkRequestBuilder<BlockSchedulerWorker>(
            minimumWindowMinutes,
            TimeUnit.MINUTES
        ).build()

        workManager.enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun stop(context: Context) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        workManager.cancelUniqueWork(WORK_NAME)
        workManager.cancelUniqueWork(OLD_DAILY_WORK_NAME)
        workManager.cancelUniqueWork(OLD_SLEEP_WORK_NAME)
    }
}