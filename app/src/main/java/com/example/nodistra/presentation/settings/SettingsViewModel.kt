package com.example.nodistra.presentation.settings

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.nodistra.data.local.StorageManager
import com.example.nodistra.data.service.AccessibilityServiceStatus
import com.example.nodistra.data.service.InstalledAppCatalog
import com.example.nodistra.data.service.PackageChangeMonitor
import com.example.nodistra.data.service.UsageStatsHelper
import com.example.nodistra.domain.engine.BlockEngine
import com.example.nodistra.domain.model.AppThemeMode
import com.example.nodistra.domain.model.UserProfile
import com.example.nodistra.domain.usecase.MonitoringScheduler
import com.example.nodistra.service.AppBlockerAccessibilityService
import java.time.Instant
import java.time.LocalTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class SettingsApp(
    val packageName: String,
    val name: String,
    val category: String,
    val categoryOrder: Int,
    val recommended: Boolean
)

data class SettingsUiState(
    val profile: UserProfile? = null,
    val plannedUsageMinutes: Int = 60,
    val sleepTime: LocalTime = LocalTime.of(23, 0),
    val wakeTime: LocalTime = LocalTime.of(7, 0),
    val apps: List<SettingsApp> = emptyList(),
    val selectedPackageNames: Set<String> = emptySet(),
    val isAccessibilityServiceEnabled: Boolean = false,
    val isLocked: Boolean = false,
    val unlockTime: Instant? = null,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val message: String? = null,
    val messageIsError: Boolean = false
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()
    private var autosaveJob: Job? = null
    private var loadJob: Job? = null
    private var appsLoadJob: Job? = null
    private var lockExpiryJob: Job? = null
    private val saveMutex = Mutex()
    private val packageChangeMonitor = PackageChangeMonitor(appContext) {
        refreshApps()
    }

    init {
        StorageManager.initialize(appContext)
        packageChangeMonitor.start()
        load()
    }

    override fun onCleared() {
        packageChangeMonitor.stop()
        super.onCleared()
    }

    fun load() {
        if (loadJob?.isActive == true) return

        loadJob = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val storage = StorageManager.shared
                    val profile = storage.loadUserProfile()
                    val blockState = storage.loadBlockState()
                    val apps = loadInstalledApps()
                    val accessibilityEnabled = isAccessibilityServiceEnabled()

                    LoadResult(profile, blockState, apps, accessibilityEnabled)
                }

                val activeBlock = result.blockState?.takeIf {
                    it.isActive && it.unlockTime > Instant.now()
                }

                _uiState.update { current ->
                    current.copy(
                        profile = result.profile,
                        plannedUsageMinutes =
                            result.profile?.plannedDistractingUsageMinutes
                                ?: current.plannedUsageMinutes,
                        sleepTime = result.profile?.sleepTime ?: current.sleepTime,
                        wakeTime = result.profile?.wakeTime ?: current.wakeTime,
                        selectedPackageNames =
                            result.profile?.selectedPackageNames
                                ?.filterTo(mutableSetOf()) { packageName ->
                                    result.apps.any { it.packageName == packageName }
                                }
                                ?: emptySet(),
                        apps = result.apps,
                        isAccessibilityServiceEnabled = result.isAccessibilityServiceEnabled,
                        isLocked = activeBlock != null,
                        unlockTime = activeBlock?.unlockTime,
                        isLoading = false,
                        message = if (result.profile == null) {
                            "No se encontró un perfil guardado."
                        } else {
                            current.message
                        },
                        messageIsError = result.profile == null
                    )
                }
                updateBlockLock(result.blockState)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        message = error.localizedMessage
                            ?: "No se pudieron cargar los ajustes.",
                        messageIsError = true
                    )
                }
            }
        }
    }

    fun refreshAccessibilityStatus() {
        val enabled = isAccessibilityServiceEnabled()
        _uiState.update { current ->
            if (current.isAccessibilityServiceEnabled == enabled) current
            else current.copy(isAccessibilityServiceEnabled = enabled)
        }
    }

    fun refreshBlockLock() {
        viewModelScope.launch {
            try {
                val blockState = withContext(Dispatchers.IO) {
                    val storage = StorageManager.shared
                    val profile = storage.loadUserProfile()
                    if (profile != null) {
                        val usageHelper = UsageStatsHelper(appContext)
                        val usedSecondsToday = if (usageHelper.hasUsageAccess()) {
                            usageHelper.getDailyUsageSeconds(profile)
                        } else {
                            null
                        }
                        BlockEngine.reevaluate(
                            now = Instant.now(),
                            usedSecondsToday = usedSecondsToday
                        )
                    }
                    storage.loadBlockState()
                }
                updateBlockLock(blockState)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                showMessage(
                    error.localizedMessage ?: "No se pudo actualizar el estado del bloqueo.",
                    isError = true
                )
            }
        }
    }

    private fun updateBlockLock(blockState: com.example.nodistra.domain.model.BlockState?) {
        val now = Instant.now()
        val activeBlock = blockState?.takeIf {
            it.isActive && it.unlockTime.isAfter(now)
        }

        _uiState.update {
            it.copy(
                isLocked = activeBlock != null,
                unlockTime = activeBlock?.unlockTime
            )
        }

        lockExpiryJob?.cancel()
        if (activeBlock != null) {
            val delayMillis = (activeBlock.unlockTime.toEpochMilli() - now.toEpochMilli())
                .coerceAtLeast(0L)
            lockExpiryJob = viewModelScope.launch {
                delay(delayMillis)
                refreshBlockLock()
            }
        }
    }

    fun refreshApps() {
        if (_uiState.value.isLoading) return
        appsLoadJob?.cancel()
        appsLoadJob = viewModelScope.launch(Dispatchers.IO) {
            val apps = loadInstalledApps()
            _uiState.update { it.copy(apps = apps) }
        }
    }

    fun setPlannedUsageMinutes(minutes: Int) {
        _uiState.update {
            it.copy(plannedUsageMinutes = minutes.coerceIn(15, 480))
        }
        scheduleAutosave()
    }

    fun setSleepTime(time: LocalTime) {
        _uiState.update { it.copy(sleepTime = time) }
        scheduleAutosave()
    }

    fun setWakeTime(time: LocalTime) {
        _uiState.update { it.copy(wakeTime = time) }
        scheduleAutosave()
    }

    fun toggleApp(packageName: String) {
        _uiState.update { state ->
            val selected = state.selectedPackageNames.toMutableSet()
            if (!selected.add(packageName)) {
                selected.remove(packageName)
            }
            state.copy(selectedPackageNames = selected)
        }
        scheduleAutosave()
    }

    private fun scheduleAutosave() {
        _uiState.update { it.copy(message = null, messageIsError = false) }
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(AUTOSAVE_DEBOUNCE_MILLIS)
            saveMutex.withLock {
                persistChanges()
            }
        }
    }

    private suspend fun persistChanges() {
        val currentState = _uiState.value
        if (currentState.isSaving || currentState.isLocked) return

        val currentProfile = currentState.profile
        if (currentProfile == null) {
            showMessage("No se encontró un perfil de usuario guardado.", isError = true)
            return
        }

        if (currentState.selectedPackageNames.isEmpty()) {
            showMessage(
                "Elige al menos una app para limitar.",
                isError = true
            )
            return
        }

        val window = MonitoringScheduler.sleepWindowMinutes(
            currentState.sleepTime,
            currentState.wakeTime
        )
        if (window != 0 && window < MonitoringScheduler.minimumWindowMinutes.toInt()) {
            showMessage(
                "La ventana de sueño debe durar al menos 15 minutos.",
                isError = true
            )
            return
        }

        _uiState.update {
            it.copy(isSaving = true, message = null, messageIsError = false)
        }

        try {
            val updatedProfile = withContext(Dispatchers.IO) {
                val storage = StorageManager.shared

                val blockState = storage.loadBlockState()
                val activeBlock = blockState?.takeIf {
                    it.isActive && it.unlockTime > Instant.now()
                }

                if (activeBlock != null) {
                    throw ActiveBlockException(activeBlock.unlockTime)
                }

                val updated = UserProfile(
                    displayName = currentProfile.displayName,
                    plannedDistractingUsageMinutes = currentState.plannedUsageMinutes,
                    sleepTime = currentState.sleepTime,
                    wakeTime = currentState.wakeTime,
                    coolingPauseDurationSeconds =
                        currentProfile.coolingPauseDurationSeconds,
                    selectedPackageNames = currentState.selectedPackageNames
                )

                storage.saveUserProfile(updated)
                MonitoringScheduler.start(appContext, updated)
                BlockEngine.reevaluate()
                updated
            }

            _uiState.update {
                it.copy(
                    profile = updatedProfile,
                    isLocked = false,
                    unlockTime = null,
                    isSaving = false
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: ActiveBlockException) {
            _uiState.update {
                it.copy(
                    isLocked = true,
                    unlockTime = error.unlockTime,
                    isSaving = false,
                    message = "Hay un bloqueo activo. No se pueden modificar los ajustes.",
                    messageIsError = true
                )
            }
        } catch (error: Exception) {
            _uiState.update {
                it.copy(
                    isSaving = false,
                    message = error.localizedMessage
                        ?: "No se pudieron guardar los cambios.",
                    messageIsError = true
                )
            }
        }
    }

    fun openAccessibilitySettings() {
        try {
            appContext.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (error: Exception) {
            showMessage(
                error.localizedMessage ?: "No se pudieron abrir los ajustes de accesibilidad.",
                isError = true
            )
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null, messageIsError = false) }
    }

    fun setThemeMode(themeMode: AppThemeMode) {
        viewModelScope.launch {
            try {
                StorageManager.shared.saveThemeMode(themeMode)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                showMessage(
                    error.localizedMessage ?: "No se pudo guardar el tema.",
                    isError = true
                )
            }
        }
    }

    private fun showMessage(message: String, isError: Boolean) {
        _uiState.update {
            it.copy(message = message, messageIsError = isError)
        }
    }

    private fun loadInstalledApps(): List<SettingsApp> {
        return InstalledAppCatalog.load(appContext).map { installedApp ->
                SettingsApp(
                    packageName = installedApp.packageName,
                    name = installedApp.label,
                    category = installedApp.category.label,
                    categoryOrder = installedApp.category.order,
                    recommended = installedApp.category.recommended
                )
            }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        return AccessibilityServiceStatus.isEnabled(
            appContext,
            AppBlockerAccessibilityService::class.java
        )
    }

    private data class LoadResult(
        val profile: UserProfile?,
        val blockState: com.example.nodistra.domain.model.BlockState?,
        val apps: List<SettingsApp>,
        val isAccessibilityServiceEnabled: Boolean
    )

    private class ActiveBlockException(
        val unlockTime: Instant
    ) : Exception("Hay un bloqueo activo.")

    private companion object {
        const val AUTOSAVE_DEBOUNCE_MILLIS = 500L
    }
}