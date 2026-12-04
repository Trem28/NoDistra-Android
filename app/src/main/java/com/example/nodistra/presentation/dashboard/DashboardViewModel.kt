package com.example.nodistra.presentation.dashboard

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.nodistra.data.local.StorageManager
import com.example.nodistra.data.service.AccessibilityServiceStatus
import com.example.nodistra.data.service.UsageStatsHelper
import com.example.nodistra.domain.engine.BlockEngine
import com.example.nodistra.domain.model.BlockState
import com.example.nodistra.domain.model.UserProfile
import com.example.nodistra.service.AppBlockerAccessibilityService
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DashboardUiState(
    val profile: UserProfile? = null,
    val blockState: BlockState? = null,
    val dailyUsageSeconds: Long? = null,
    val usageByAppSeconds: List<Long> = emptyList(),
    val restrictedApps: List<String> = emptyList(),
    val hasUsageAccess: Boolean = false,
    val isAccessibilityServiceEnabled: Boolean = false,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null
) {
    val isBlocked: Boolean
        get() = blockState?.let {
            it.isActive && it.unlockTime > Instant.now()
        } == true

    val plannedUsageSeconds: Long
        get() = (profile?.plannedDistractingUsageMinutes ?: 0) * 60L

    val remainingSeconds: Long?
        get() = dailyUsageSeconds?.let {
            (plannedUsageSeconds - it).coerceAtLeast(0)
        }

    val progress: Float
        get() {
            val usage = dailyUsageSeconds ?: return 0f
            if (plannedUsageSeconds <= 0) return 0f
            return (usage.toFloat() / plannedUsageSeconds).coerceIn(0f, 1f)
        }
}

class DashboardViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    init {
        StorageManager.initialize(appContext)
        reload()

        viewModelScope.launch {
            while (isActive) {
                delay(30_000)
                reload()
            }
        }
    }

    fun reload() {
        if (_uiState.value.isRefreshing) return

        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, errorMessage = null) }

            try {
                val result = withContext(Dispatchers.IO) {
                    val storage = StorageManager.shared
                    val profile = storage.loadUserProfile()
                    val usageHelper = UsageStatsHelper(appContext)
                    val usageAccess = usageHelper.hasUsageAccess()
                    val usage = if (usageAccess && profile != null) {
                        usageHelper.getDailyUsage(profile)
                    } else {
                        null
                    }
                    BlockEngine.reevaluate(usedSecondsToday = usage?.totalSeconds)
                    val blockState = storage.loadBlockState()

                    DashboardData(
                        profile = profile,
                        blockState = blockState,
                        dailyUsageSeconds = usage?.totalSeconds,
                        usageByAppSeconds = usage?.apps
                            ?.take(MAX_CHART_BARS)
                            ?.map { it.durationSeconds }
                            .orEmpty(),
                        restrictedApps = profile?.selectedPackageNames
                            ?.sorted()
                            ?.map(::getApplicationLabel)
                            .orEmpty(),
                        hasUsageAccess = usageAccess,
                        isAccessibilityServiceEnabled =
                            isAccessibilityServiceEnabled()
                    )
                }

                _uiState.value = DashboardUiState(
                    profile = result.profile,
                    blockState = result.blockState,
                    dailyUsageSeconds = result.dailyUsageSeconds,
                    usageByAppSeconds = result.usageByAppSeconds,
                    restrictedApps = result.restrictedApps,
                    hasUsageAccess = result.hasUsageAccess,
                    isAccessibilityServiceEnabled =
                        result.isAccessibilityServiceEnabled
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        isRefreshing = false,
                        errorMessage = error.localizedMessage
                            ?: "No se pudo actualizar el panel."
                    )
                }
            }
        }
    }

    fun openUsageAccessSettings() {
        openSettings(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    fun openAccessibilitySettings() {
        openSettings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun getApplicationLabel(packageName: String): String {
        return try {
            val applicationInfo = appContext.packageManager
                .getApplicationInfo(packageName, 0)
            appContext.packageManager.getApplicationLabel(applicationInfo).toString()
        } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
            packageName
        }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        return AccessibilityServiceStatus.isEnabled(
            appContext,
            AppBlockerAccessibilityService::class.java
        )
    }

    private fun openSettings(intent: Intent) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
        } catch (error: Exception) {
            _uiState.update {
                it.copy(
                    errorMessage = error.localizedMessage
                        ?: "No se pudo abrir la configuración del sistema."
                )
            }
        }
    }

    private data class DashboardData(
        val profile: UserProfile?,
        val blockState: BlockState?,
        val dailyUsageSeconds: Long?,
        val usageByAppSeconds: List<Long>,
        val restrictedApps: List<String>,
        val hasUsageAccess: Boolean,
        val isAccessibilityServiceEnabled: Boolean
    )

    private companion object {
        const val MAX_CHART_BARS = 12
    }
}