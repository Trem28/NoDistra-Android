package com.example.nodistra.presentation.onboarding

import android.app.Application
import android.app.AppOpsManager
import android.content.Intent
import android.os.Process
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.nodistra.data.local.StorageManager
import com.example.nodistra.data.service.AccessibilityServiceStatus
import com.example.nodistra.data.service.InstalledAppCatalog
import com.example.nodistra.data.service.PackageChangeMonitor
import com.example.nodistra.domain.engine.BlockEngine
import com.example.nodistra.domain.model.UserProfile
import com.example.nodistra.domain.usecase.MonitoringScheduler
import com.example.nodistra.service.AppBlockerAccessibilityService
import java.time.LocalTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class OnboardingApp(
    val packageName: String,
    val name: String,
    val category: String,
    val categoryOrder: Int,
    val recommended: Boolean
)

data class OnboardingUiState(
    val currentStep: Int = 0,
    val sleepTime: LocalTime = LocalTime.of(23, 0),
    val wakeTime: LocalTime = LocalTime.of(7, 0),
    val plannedUsageMinutes: Int = 90,
    val apps: List<OnboardingApp> = emptyList(),
    val selectedPackageNames: Set<String> = emptySet(),
    val hasUsageAccess: Boolean = false,
    val isAccessibilityServiceEnabled: Boolean = false,
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val completed: Boolean = false
)

class OnboardingViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()
    private var appsLoadJob: Job? = null
    private val packageChangeMonitor = PackageChangeMonitor(appContext) {
        refreshApps()
    }

    init {
        StorageManager.initialize(appContext)
        packageChangeMonitor.start()
        refreshApps()
        refreshPermissions()
    }

    override fun onCleared() {
        packageChangeMonitor.stop()
        super.onCleared()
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

    fun adjustPlannedUsage(change: Int) {
        _uiState.update {
            it.copy(plannedUsageMinutes = (it.plannedUsageMinutes + change).coerceIn(15, 480))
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

        val accessibilityEnabled = AccessibilityServiceStatus.isEnabled(
            appContext,
            AppBlockerAccessibilityService::class.java
        )

        _uiState.update {
            it.copy(
                hasUsageAccess = usageAccess,
                isAccessibilityServiceEnabled = accessibilityEnabled
            )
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

    fun finishOnboarding() {
        val state = _uiState.value
        if (state.isSaving) return

        _uiState.update { it.copy(isSaving = true, errorMessage = null) }

        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val profile = UserProfile(
                        plannedDistractingUsageMinutes = state.plannedUsageMinutes,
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

    fun refreshApps() {
        appsLoadJob?.cancel()
        appsLoadJob = viewModelScope.launch(Dispatchers.IO) {
            val apps = InstalledAppCatalog.load(appContext).map { installedApp ->
                    OnboardingApp(
                        packageName = installedApp.packageName,
                        name = installedApp.label,
                        category = installedApp.category.label,
                        categoryOrder = installedApp.category.order,
                        recommended = installedApp.category.recommended
                    )
                }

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