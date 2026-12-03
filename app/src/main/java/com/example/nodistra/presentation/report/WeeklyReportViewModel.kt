package com.example.nodistra.presentation.report

import android.app.AppOpsManager
import android.app.Application
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.nodistra.data.local.StorageManager
import com.example.nodistra.domain.model.UserProfile
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class WeeklyUsageDay(
    val dateLabel: String,
    val dayLabel: String,
    val usageSeconds: Long
)

data class WeeklyAppUsage(
    val packageName: String,
    val appName: String,
    val usageSeconds: Long
)

data class WeeklyReportUiState(
    val profile: UserProfile? = null,
    val days: List<WeeklyUsageDay> = emptyList(),
    val apps: List<WeeklyAppUsage> = emptyList(),
    val hasUsageAccess: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
) {
    val totalUsageSeconds: Long
        get() = days.sumOf { it.usageSeconds }

    val weeklyGoalSeconds: Long
        get() = (profile?.dailyLimitMinutes ?: 0) * 60L * 7L

    val remainingWeeklyBudgetSeconds: Long
        get() = (weeklyGoalSeconds - totalUsageSeconds).coerceAtLeast(0L)

    val weeklyProgress: Float
        get() {
            if (weeklyGoalSeconds <= 0L) return 0f
            return (totalUsageSeconds.toFloat() / weeklyGoalSeconds)
                .coerceIn(0f, 1f)
        }

    val maximumDailyUsageSeconds: Long
        get() = days.maxOfOrNull { it.usageSeconds } ?: 0L
}

class WeeklyReportViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val _uiState = MutableStateFlow(WeeklyReportUiState())
    val uiState: StateFlow<WeeklyReportUiState> = _uiState.asStateFlow()

    init {
        StorageManager.initialize(appContext)
        reload()
    }

    fun reload() {
        if (_uiState.value.isLoading) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }

            try {
                val result = withContext(Dispatchers.IO) {
                    val profile = StorageManager.shared.loadUserProfile()
                    val hasUsageAccess = hasUsageAccess()

                    if (profile == null || !hasUsageAccess) {
                        WeeklyReportUiState(
                            profile = profile,
                            days = emptyList(),
                            apps = emptyList(),
                            hasUsageAccess = hasUsageAccess
                        )
                    } else {
                        val (days, apps) = loadWeeklyUsage(profile)
                        WeeklyReportUiState(
                            profile = profile,
                            days = days,
                            apps = apps,
                            hasUsageAccess = true
                        )
                    }
                }

                _uiState.value = result
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = error.localizedMessage
                            ?: "No se pudo cargar el reporte semanal."
                    )
                }
            }
        }
    }

    fun openUsageAccessSettings() {
        try {
            appContext.startActivity(
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (error: Exception) {
            _uiState.update {
                it.copy(
                    errorMessage = error.localizedMessage
                        ?: "No se pudieron abrir los ajustes de acceso de uso."
                )
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun hasUsageAccess(): Boolean {
        val appOpsManager = appContext.getSystemService(AppOpsManager::class.java)
            ?: return false

        return appOpsManager.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            appContext.packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    private fun loadWeeklyUsage(
        profile: UserProfile
    ): Pair<List<WeeklyUsageDay>, List<WeeklyAppUsage>> {
        val usageStatsManager =
            appContext.getSystemService(UsageStatsManager::class.java)
                ?: throw IllegalStateException("UsageStatsManager no está disponible.")

        val selectedPackages = profile.selectedPackageNames
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_MONTH, -6)
        }

        val dayFormatter = SimpleDateFormat("EEE", Locale.getDefault())
        val dateFormatter = SimpleDateFormat("d MMM", Locale.getDefault())
        val appUsageTotals = mutableMapOf<String, Long>()
        val days = mutableListOf<WeeklyUsageDay>()

        repeat(7) {
            val dayStart = today.timeInMillis
            val nextDay = (today.clone() as Calendar).apply {
                add(Calendar.DAY_OF_MONTH, 1)
            }
            val dayEnd = nextDay.timeInMillis

            val usageByPackage = usageStatsManager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                dayStart,
                dayEnd
            ).orEmpty()
                .asSequence()
                .filter { it.packageName in selectedPackages }
                .groupBy { it.packageName }
                .mapValues { (_, stats) ->
                    stats.sumOf { it.totalTimeInForeground }
                }

            val dailyUsageMillis = usageByPackage.values.sum()

            usageByPackage.forEach { (packageName, usageMillis) ->
                appUsageTotals[packageName] =
                    (appUsageTotals[packageName] ?: 0L) + usageMillis
            }

            days += WeeklyUsageDay(
                dateLabel = dateFormatter.format(today.time),
                dayLabel = dayFormatter.format(today.time)
                    .replaceFirstChar { it.uppercase() },
                usageSeconds = dailyUsageMillis / 1_000L
            )

            today.add(Calendar.DAY_OF_MONTH, 1)
        }

        val apps = appUsageTotals
            .map { (packageName, usageMillis) ->
                WeeklyAppUsage(
                    packageName = packageName,
                    appName = getApplicationLabel(packageName),
                    usageSeconds = usageMillis / 1_000L
                )
            }
            .sortedByDescending { it.usageSeconds }

        return days to apps
    }

    private fun getApplicationLabel(packageName: String): String {
        return try {
            val applicationInfo = appContext.packageManager
                .getApplicationInfo(packageName, 0)
            appContext.packageManager
                .getApplicationLabel(applicationInfo)
                .toString()
        } catch (_: PackageManager.NameNotFoundException) {
            packageName
        }
    }
}