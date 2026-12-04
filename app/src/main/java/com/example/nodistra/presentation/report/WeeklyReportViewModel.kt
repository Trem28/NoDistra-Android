package com.example.nodistra.presentation.report

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.nodistra.data.local.StorageManager
import com.example.nodistra.data.service.UsageStatsHelper
import com.example.nodistra.domain.model.UserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.format.TextStyle
import java.util.Locale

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

    val weeklyPlannedUsageSeconds: Long
        get() = (profile?.plannedDistractingUsageMinutes ?: 0) * 60L * 7L

    val remainingWeeklyBudgetSeconds: Long
        get() = (weeklyPlannedUsageSeconds - totalUsageSeconds).coerceAtLeast(0L)

    val weeklyProgress: Float
        get() {
            if (weeklyPlannedUsageSeconds <= 0L) return 0f
            return (totalUsageSeconds.toFloat() / weeklyPlannedUsageSeconds)
                .coerceIn(0f, 1f)
        }

    val maximumDailyUsageSeconds: Long
        get() = days.maxOfOrNull { it.usageSeconds } ?: 0L
}

class WeeklyReportViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val usageStatsHelper by lazy { UsageStatsHelper(appContext) }

    private val _uiState = MutableStateFlow(WeeklyReportUiState(isLoading = true))
    val uiState: StateFlow<WeeklyReportUiState> = _uiState.asStateFlow()
    private var reloadJob: Job? = null

    init {
        StorageManager.initialize(appContext)
    }

    fun reload() {
        if (reloadJob?.isActive == true) return
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }

        reloadJob = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val profile = StorageManager.shared.loadUserProfile()
                    val hasUsageAccess = usageStatsHelper.hasUsageAccess()

                    if (profile == null || !hasUsageAccess) {
                        WeeklyReportUiState(
                            profile = profile,
                            hasUsageAccess = hasUsageAccess
                        )
                    } else {
                        val summary = usageStatsHelper.getWeeklyUsage(profile)

                        WeeklyReportUiState(
                            profile = profile,
                            days = summary.days.map { day ->
                                WeeklyUsageDay(
                                    dateLabel = day.date.toString(),
                                    dayLabel = day.date.dayOfWeek
                                        .getDisplayName(TextStyle.NARROW, Locale.forLanguageTag("es")),
                                    usageSeconds = day.durationSeconds
                                )
                            },
                            apps = summary.apps.map { app ->
                                WeeklyAppUsage(
                                    packageName = app.packageName,
                                    appName = app.appName,
                                    usageSeconds = app.durationSeconds
                                )
                            },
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
}