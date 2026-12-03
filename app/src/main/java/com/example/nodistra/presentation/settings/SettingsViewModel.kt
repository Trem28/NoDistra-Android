package com.example.nodistra.presentation.settings

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.nodistra.data.local.StorageManager
import com.example.nodistra.data.service.ThirdPartyAppFilter
import com.example.nodistra.domain.engine.BlockEngine
import com.example.nodistra.domain.model.UserProfile
import com.example.nodistra.domain.usecase.MonitoringScheduler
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
    val name: String
)

data class SettingsUiState(
    val profile: UserProfile? = null,
    val dailyLimitMinutes: Int = 60,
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
    private val saveMutex = Mutex()

    init {
        StorageManager.initialize(appContext)
        load()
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
                        dailyLimitMinutes =
                            result.profile?.dailyLimitMinutes ?: current.dailyLimitMinutes,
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

    fun setDailyLimitMinutes(minutes: Int) {
        _uiState.update {
            it.copy(dailyLimitMinutes = minutes.coerceIn(5, 480))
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
                    dailyLimitMinutes = currentState.dailyLimitMinutes,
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

    private fun showMessage(message: String, isError: Boolean) {
        _uiState.update {
            it.copy(message = message, messageIsError = isError)
        }
    }

    private fun loadInstalledApps(): List<SettingsApp> {
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        return appContext.packageManager
            .queryIntentActivities(launcherIntent, PackageManager.MATCH_DEFAULT_ONLY)
            .mapNotNull { resolveInfo ->
                val activityInfo = resolveInfo.activityInfo ?: return@mapNotNull null
                val packageName = activityInfo.packageName
                if (
                    packageName == appContext.packageName ||
                    !ThirdPartyAppFilter.isThirdParty(appContext.packageManager, packageName)
                ) {
                    return@mapNotNull null
                }

                SettingsApp(
                    packageName = packageName,
                    name = resolveInfo.loadLabel(appContext.packageManager).toString()
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.name.lowercase() }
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