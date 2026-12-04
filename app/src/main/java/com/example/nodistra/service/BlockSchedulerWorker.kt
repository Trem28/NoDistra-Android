package com.example.nodistra.service

import android.Manifest
import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.nodistra.MainActivity
import com.example.nodistra.data.local.StorageManager
import com.example.nodistra.data.service.MonitorableAppFilter
import com.example.nodistra.domain.engine.BlockEngine
import com.example.nodistra.domain.model.BlockReason
import com.example.nodistra.domain.model.BlockState
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.util.Calendar

class BlockSchedulerWorker(
    appContext: Context,
    workerParameters: WorkerParameters
) : CoroutineWorker(appContext, workerParameters) {

    override suspend fun doWork(): Result {
        return try {
            StorageManager.initialize(applicationContext)
            val storage = StorageManager.shared
            val profile = storage.loadUserProfile() ?: return Result.success()

            val now = Instant.now()
            val wasBlocked = storage.loadBlockState().isActiveAt(now)

            val usedSecondsToday = if (hasUsageAccess()) {
                getSelectedAppsUsageToday(profile.selectedPackageNames, now)
            } else {
                null
            }

            BlockEngine.reevaluate(
                now = now,
                usedSecondsToday = usedSecondsToday
            )

            val currentState = storage.loadBlockState()
            if (!wasBlocked && currentState.isActiveAt(now)) {
                showBlockNotification(currentState)
            }

            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.e(TAG, "Falló la evaluación periódica de bloqueos.", error)
            Result.retry()
        }
    }

    private fun hasUsageAccess(): Boolean {
        val appOpsManager =
            applicationContext.getSystemService(AppOpsManager::class.java)
                ?: return false

        return appOpsManager.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            applicationContext.packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    private fun getSelectedAppsUsageToday(
        selectedPackageNames: Set<String>,
        now: Instant
    ): Long {
        if (selectedPackageNames.isEmpty()) return 0L

        val usageStatsManager =
            applicationContext.getSystemService(UsageStatsManager::class.java)
                ?: throw IllegalStateException("UsageStatsManager no está disponible.")

        val startOfDay = Calendar.getInstance().apply {
            timeInMillis = now.toEpochMilli()
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val usageByPackage = usageStatsManager.queryAndAggregateUsageStats(
            startOfDay,
            now.toEpochMilli()
        )

        return selectedPackageNames
            .filter { packageName ->
                MonitorableAppFilter.isMonitorable(applicationContext.packageManager, packageName)
            }
            .sumOf { packageName ->
                usageByPackage[packageName]?.totalTimeInForeground ?: 0L
            } / 1_000L
    }

    private fun showBlockNotification(blockState: BlockState?) {
        if (blockState == null || !areNotificationsAllowed()) return

        val notificationManager =
            applicationContext.getSystemService(NotificationManager::class.java)
                ?: return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationManager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Estado de bloqueo",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Avisos cuando comienza un bloqueo de NoDistra."
                }
            )
        }

        val openAppIntent = PendingIntent.getActivity(
            applicationContext,
            NOTIFICATION_ID,
            Intent(applicationContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when (blockState.reason) {
            BlockReason.SLEEP_MODE -> "Modo sueño activado"
            BlockReason.DAILY_LIMIT -> "Tiempo estimado de uso alcanzado"
            BlockReason.COOLING_PAUSE,
            BlockReason.COOLDOWN -> "Pausa activa"
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(applicationContext, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(applicationContext)
        }

        notificationManager.notify(
            NOTIFICATION_ID,
            builder
                .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
                .setContentTitle(title)
                .setContentText(blockState.message)
                .setContentIntent(openAppIntent)
                .setAutoCancel(true)
                .build()
        )
    }

    private fun areNotificationsAllowed(): Boolean {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            applicationContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Log.i(TAG, "No se publicó la notificación: falta POST_NOTIFICATIONS.")
            return false
        }

        val notificationManager =
            applicationContext.getSystemService(NotificationManager::class.java)
                ?: return false

        return notificationManager.areNotificationsEnabled()
    }

    private fun BlockState?.isActiveAt(now: Instant): Boolean =
        this?.let { isActive && unlockTime.isAfter(now) } == true

    private companion object {
        const val TAG = "BlockSchedulerWorker"
        const val CHANNEL_ID = "nodistra_block_status"
        const val NOTIFICATION_ID = 1001
    }
}