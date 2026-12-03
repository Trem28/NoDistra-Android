package com.example.nodistra.presentation.dashboard

import android.app.AppOpsManager
import android.app.Application
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Intent
import android.os.Process
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.nodistra.data.local.StorageManager
import com.example.nodistra.domain.engine.BlockEngine
import com.example.nodistra.domain.model.BlockState
import com.example.nodistra.domain.model.UserProfile
import java.time.Instant
import java.util.Calendar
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

    val dailyLimitSeconds: Long
        get() = (profile?.dailyLimitMinutes ?: 0) * 60L

    val remainingSeconds: Long?
        get() = dailyUsageSeconds?.let {
            (dailyLimitSeconds - it).coerceAtLeast(0)
        }

    val progress: Float
        get() {
            val usage = dailyUsageSeconds ?: return 0f
            if (dailyLimitSeconds <= 0) return 0f
            return (usage.toFloat() / dailyLimitSeconds).coerceIn(0f, 1f)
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
                    BlockEngine.reevaluate()

                    val storage = StorageManager.shared
                    val profile = storage.loadUserProfile()
                    val blockState = storage.loadBlockState()
                    val usageAccess = hasUsageAccess()
                    val usageSeconds = if (usageAccess && profile != null) {
                        queryDailyUsageSeconds(profile)
                    } else {
                        null
                    }
                    val usageByApp = if (usageAccess && profile != null) {
                        queryUsageByAppSeconds(profile)
                    } else {
                        emptyList()
                    }

                    DashboardData(
                        profile = profile,
                        blockState = blockState,
                        dailyUsageSeconds = usageSeconds,
                        usageByAppSeconds = usageByApp,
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

    private fun hasUsageAccess(): Boolean {
        val appOpsManager = appContext.getSystemService(AppOpsManager::class.java)
            ?: return false

        return appOpsManager.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            appContext.packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    private fun queryDailyUsageSeconds(profile: UserProfile): Long {
        val usageStatsManager =
            appContext.getSystemService(UsageStatsManager::class.java) ?: return 0L

        val startOfDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val end = System.currentTimeMillis()
        val usageByPackage = usageStatsManager.queryAndAggregateUsageStats(startOfDay, end)

        return profile.selectedPackageNames.sumOf { packageName ->
            usageByPackage[packageName]?.totalTimeInForeground ?: 0L
        } / 1_000L
    }

    private fun queryUsageByAppSeconds(profile: UserProfile): List<Long> {
        val usageStatsManager =
            appContext.getSystemService(UsageStatsManager::class.java) ?: return emptyList()

        val startOfDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val now = System.currentTimeMillis()
        val usageByPackage = usageStatsManager.queryAndAggregateUsageStats(startOfDay, now)
        return profile.selectedPackageNames
            .mapNotNull { packageName ->
                usageByPackage[packageName]?.totalTimeInForeground
            }
            .filter { it > 0L }
            .sortedDescending()
            .take(MAX_CHART_BARS)
            .map { it / 1_000L }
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
        val componentName = ComponentName(
            appContext,
            "com.example.nodistra.service.AppBlockerAccessibilityService"
        ).flattenToString()

        val enabledServices = Settings.Secure.getString(
            appContext.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()

        return enabledServices.split(':')
            .any { it.equals(componentName, ignoreCase = true) }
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