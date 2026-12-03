package com.example.nodistra.presentation.onboarding

import android.app.Application
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.nodistra.data.local.StorageManager
import com.example.nodistra.data.service.ThirdPartyAppFilter
import com.example.nodistra.domain.engine.BlockEngine
import com.example.nodistra.domain.model.UserProfile
import com.example.nodistra.domain.usecase.MonitoringScheduler
import java.time.LocalTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class OnboardingApp(
    val packageName: String,
    val name: String
)

data class OnboardingUiState(
    val currentStep: Int = 0,
    val sleepTime: LocalTime = LocalTime.of(23, 0),
    val wakeTime: LocalTime = LocalTime.of(7, 0),
    val dailyLimitMinutes: Int = 90,
    val apps: List<OnboardingApp> = emptyList(),
    val selectedPackageNames: Set<String> = emptySet(),
    val hasUsageAccess: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val isAccessibilityServiceEnabled: Boolean = false,
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val completed: Boolean = false
)

class OnboardingViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    init {
        StorageManager.initialize(appContext)
        loadApps()
        refreshPermissions()
    }

    fun setCurrentStep(step: Int) {
        _uiState.update { it.copy(currentStep = step.coerceIn(0, 2)) }
    }

    fun setSleepTime(time: LocalTime) {
        _uiState.update { it.copy(sleepTime = time) }
    }

    fun setWakeTime(time: LocalTime) {
        _uiState.update { it.copy(wakeTime = time) }
    }

    fun adjustDailyLimit(change: Int) {
        _uiState.update {
            it.copy(dailyLimitMinutes = (it.dailyLimitMinutes + change).coerceIn(15, 480))
        }
    }

    fun toggleApp(packageName: String) {
        _uiState.update { state ->
            val selected = state.selectedPackageNames.toMutableSet()
            if (!selected.add(packageName)) {
                selected.remove(packageName)
            }
            state.copy(selectedPackageNames = selected)
        }
    }

    fun refreshPermissions() {
        val appOpsManager = appContext.getSystemService(AppOpsManager::class.java)
        val usageAccess = appOpsManager.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            appContext.packageName
        ) == AppOpsManager.MODE_ALLOWED

        val accessibilityComponent = ComponentName(
            appContext,
            "com.example.nodistra.service.AppBlockerAccessibilityService"
        ).flattenToString()

        val enabledServices = Settings.Secure.getString(
            appContext.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()

        val accessibilityEnabled = enabledServices
            .split(':')
            .any { it.equals(accessibilityComponent, ignoreCase = true) }

        _uiState.update {
            it.copy(
                hasUsageAccess = usageAccess,
                hasOverlayPermission = Settings.canDrawOverlays(appContext),
                isAccessibilityServiceEnabled = accessibilityEnabled
            )
        }
    }

    fun openUsageAccessSettings() {
        openSettings(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    fun openOverlaySettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            android.net.Uri.parse("package:${appContext.packageName}")
        )
        openSettings(intent)
    }

    fun openAccessibilitySettings() {
        openSettings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun finishOnboarding() {
        val state = _uiState.value
        if (state.isSaving) return

        _uiState.update { it.copy(isSaving = true, errorMessage = null) }

        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val profile = UserProfile(
                        dailyLimitMinutes = state.dailyLimitMinutes,
                        sleepTime = state.sleepTime,
                        wakeTime = state.wakeTime,
                        selectedPackageNames = state.selectedPackageNames
                    )

                    val storage = StorageManager.shared
                    storage.saveUserProfile(profile)
                    storage.setOnboardingCompleted(true)
                    MonitoringScheduler.start(appContext, profile)
                    BlockEngine.reevaluate()
                }

                _uiState.update { it.copy(isSaving = false, completed = true) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        errorMessage = error.localizedMessage
                            ?: "No se pudo completar la configuración."
                    )
                }
            }
        }
    }

    private fun loadApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }

            val apps = appContext.packageManager
                .queryIntentActivities(launcherIntent, PackageManager.MATCH_DEFAULT_ONLY)
                .mapNotNull { resolveInfo ->
                    val activityInfo = resolveInfo.activityInfo ?: return@mapNotNull null
                    val packageName = activityInfo.packageName

                    if (packageName == appContext.packageName ||
                        !ThirdPartyAppFilter.isThirdParty(
                            appContext.packageManager,
                            packageName
                        )
                    ) {
                        return@mapNotNull null
                    }

                    OnboardingApp(
                        packageName = packageName,
                        name = resolveInfo.loadLabel(appContext.packageManager).toString()
                    )
                }
                .distinctBy { it.packageName }
                .sortedBy { it.name.lowercase() }

            _uiState.update { it.copy(apps = apps) }
        }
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
}