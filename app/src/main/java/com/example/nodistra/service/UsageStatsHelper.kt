package com.example.nodistra.data.service

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.app.usage.UsageEvents
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import com.example.nodistra.domain.model.UserProfile
import java.time.LocalDate
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppUsage(
    val packageName: String,
    val appName: String,
    val durationSeconds: Long
)

data class DailyUsageTotals(
    val totalSeconds: Long,
    val appSeconds: List<Long>
)

data class DayUsage(
    val date: LocalDate,
    val durationSeconds: Long
)

data class UsageSummary(
    val totalSeconds: Long = 0,
    val days: List<DayUsage> = emptyList(),
    val apps: List<AppUsage> = emptyList(),
    val plannedUsageMinutes: Int? = null
)

class UsageAccessNotGrantedException :
    IllegalStateException("Debes habilitar el acceso a datos de uso en Ajustes.")

class UsageStatsHelper(context: Context) {

    private val appContext = context.applicationContext

    fun hasUsageAccess(): Boolean {
        val appOpsManager = appContext.getSystemService(AppOpsManager::class.java)
            ?: return false

        return appOpsManager.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            appContext.packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    suspend fun getDailyUsage(
        profile: UserProfile,
        date: LocalDate = LocalDate.now()
    ): UsageSummary = withContext(Dispatchers.IO) {
        requireUsageAccess()

        val usageByPackage = queryUsageForDay(
            selectedPackageNames = profile.selectedPackageNames,
            date = date
        )

        val totalMillis = usageByPackage.values.sum()

        UsageSummary(
            totalSeconds = totalMillis / MILLIS_PER_SECOND,
            days = listOf(
                DayUsage(
                    date = date,
                    durationSeconds = totalMillis / MILLIS_PER_SECOND
                )
            ),
            apps = toAppUsageList(usageByPackage),
            plannedUsageMinutes = profile.plannedDistractingUsageMinutes
        )
    }

    suspend fun getDailyUsageSeconds(
        profile: UserProfile,
        date: LocalDate = LocalDate.now()
    ): Long = withContext(Dispatchers.IO) {
        requireUsageAccess()
        queryUsageForDay(
            selectedPackageNames = profile.selectedPackageNames,
            date = date
        ).values.sum() / MILLIS_PER_SECOND
    }

    suspend fun getDailyUsageTotals(
        profile: UserProfile,
        date: LocalDate = LocalDate.now()
    ): DailyUsageTotals = withContext(Dispatchers.IO) {
        requireUsageAccess()
        val usageByPackage = queryUsageForDay(
            selectedPackageNames = profile.selectedPackageNames,
            date = date
        )
        DailyUsageTotals(
            totalSeconds = usageByPackage.values.sum() / MILLIS_PER_SECOND,
            appSeconds = usageByPackage.values
                .sortedDescending()
                .take(MAX_DASHBOARD_APPS)
                .map { it / MILLIS_PER_SECOND }
        )
    }

    suspend fun getWeeklyUsage(
        profile: UserProfile,
        endDate: LocalDate = LocalDate.now()
    ): UsageSummary = withContext(Dispatchers.IO) {
        requireUsageAccess()

        val startDate = endDate.minusDays(6)
        val weeklyUsageByPackage = mutableMapOf<String, Long>()
        val dailyUsage = mutableListOf<DayUsage>()

        var date = startDate
        while (!date.isAfter(endDate)) {
            val usageByPackage = queryUsageForDay(
                selectedPackageNames = profile.selectedPackageNames,
                date = date
            )

            val totalMillisForDay = usageByPackage.values.sum()
            dailyUsage += DayUsage(
                date = date,
                durationSeconds = totalMillisForDay / MILLIS_PER_SECOND
            )

            usageByPackage.forEach { (packageName, durationMillis) ->
                weeklyUsageByPackage[packageName] =
                    (weeklyUsageByPackage[packageName] ?: 0L) + durationMillis
            }

            date = date.plusDays(1)
        }

        val totalMillis = weeklyUsageByPackage.values.sum()

        UsageSummary(
            totalSeconds = totalMillis / MILLIS_PER_SECOND,
            days = dailyUsage,
            apps = toAppUsageList(weeklyUsageByPackage),
            plannedUsageMinutes = profile.plannedDistractingUsageMinutes
        )
    }

    private fun requireUsageAccess() {
        if (!hasUsageAccess()) {
            throw UsageAccessNotGrantedException()
        }
    }

    private fun queryUsageForDay(
        selectedPackageNames: Set<String>,
        date: LocalDate
    ): Map<String, Long> {
        if (selectedPackageNames.isEmpty()) return emptyMap()
        val packageManager = appContext.packageManager
        val monitorablePackages = selectedPackageNames.filterTo(mutableSetOf()) { packageName ->
            MonitorableAppFilter.isMonitorable(packageManager, packageName)
        }
        if (monitorablePackages.isEmpty()) return emptyMap()

        val usageStatsManager =
            appContext.getSystemService(UsageStatsManager::class.java)
                ?: throw IllegalStateException("UsageStatsManager no está disponible.")

        val startCalendar = Calendar.getInstance(TimeZone.getDefault()).apply {
            clear()
            set(date.year, date.monthValue - 1, date.dayOfMonth, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val endCalendar = (startCalendar.clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, 1)
        }

        val startMillis = startCalendar.timeInMillis
        val endMillis = minOf(endCalendar.timeInMillis, System.currentTimeMillis())
        if (endMillis <= startMillis) return emptyMap()

        val eventsStartMillis = (startMillis - MILLIS_PER_DAY).coerceAtLeast(0L)
        val events = usageStatsManager.queryEvents(eventsStartMillis, endMillis)
            ?: return emptyMap()
        val relevantEvents = mutableListOf<UsageEventSample>()
        val event = UsageEvents.Event()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val packageName = event.packageName ?: continue
            if (packageName !in monitorablePackages) continue

            val isForegroundEvent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
            } else {
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            }
            val isBackgroundEvent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                event.eventType == UsageEvents.Event.ACTIVITY_PAUSED ||
                        event.eventType == UsageEvents.Event.ACTIVITY_STOPPED
            } else {
                event.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND
            }

            if (isForegroundEvent || isBackgroundEvent) {
                relevantEvents += UsageEventSample(
                    packageName = packageName,
                    timestampMillis = event.timeStamp,
                    isForeground = isForegroundEvent
                )
            }
        }

        return UsageEventAggregator.aggregate(
            events = relevantEvents,
            periodStartMillis = startMillis,
            periodEndMillis = endMillis
        )
    }

    private fun toAppUsageList(
        usageByPackage: Map<String, Long>
    ): List<AppUsage> =
        usageByPackage.map { (packageName, durationMillis) ->
            val appInfo = try {
                appContext.packageManager.getApplicationInfo(packageName, 0)
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }

            val appName = appInfo?.let {
                appContext.packageManager.getApplicationLabel(it).toString()
            } ?: packageName

            AppUsage(
                packageName = packageName,
                appName = appName,
                durationSeconds = durationMillis / MILLIS_PER_SECOND
            )
        }.sortedByDescending(AppUsage::durationSeconds)

    private companion object {
        const val MAX_DASHBOARD_APPS = 12
        const val MILLIS_PER_SECOND = 1_000L
        const val MILLIS_PER_DAY = 24 * 60 * 60 * 1_000L
    }
}