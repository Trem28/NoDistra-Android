package com.example.nodistra

import android.app.Application
import android.util.Log
import androidx.work.WorkManager
import com.example.nodistra.data.local.StorageManager
import com.example.nodistra.domain.engine.BlockEngine
import com.example.nodistra.domain.model.AppThemeMode
import com.example.nodistra.domain.usecase.MonitoringScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect

data class AppStartupState(
    val isLoading: Boolean = true,
    val hasProfile: Boolean = false,
    val errorMessage: String? = null
)

class NoDistraApplication : Application() {

    private val applicationScope =
        CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _startupState = MutableStateFlow(AppStartupState())
    val startupState: StateFlow<AppStartupState> = _startupState.asStateFlow()
    private val _themeMode = MutableStateFlow(AppThemeMode.NODISTRA_BLACK)
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    override fun onCreate() {
        super.onCreate()

        try {
            StorageManager.initialize(this)
            observeThemeMode()

            // WorkManager se inicializa automáticamente mediante AndroidX Startup.
            // getInstance obtiene esa instancia para el scheduler de la app.
            WorkManager.getInstance(this)

            refreshStartupState()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.e(TAG, "No se pudo inicializar NoDistra.", error)
            _startupState.value = AppStartupState(
                isLoading = false,
                errorMessage = error.localizedMessage
                    ?: "No se pudo iniciar la aplicación."
            )
        }
    }

    fun refreshStartupState() {
        _startupState.value = AppStartupState(isLoading = true)

        applicationScope.launch {
            try {
                StorageManager.initialize(this@NoDistraApplication)
                val profile = StorageManager.shared.loadUserProfile()

                if (profile != null) {
                    MonitoringScheduler.start(this@NoDistraApplication, profile)
                    BlockEngine.reevaluate()
                }

                _startupState.value = AppStartupState(
                    isLoading = false,
                    hasProfile = profile != null
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e(TAG, "No se pudo cargar el perfil inicial.", error)
                _startupState.value = AppStartupState(
                    isLoading = false,
                    errorMessage = error.localizedMessage
                        ?: "No se pudo cargar la configuración."
                )
            }
        }
    }

    fun onAppForegrounded() {
        if (!_startupState.value.hasProfile) return

        applicationScope.launch {
            try {
                BlockEngine.reevaluate()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e(TAG, "No se pudo reevaluar el estado de bloqueo.", error)
            }
        }
    }

    private fun observeThemeMode() {
        applicationScope.launch {
            try {
                StorageManager.shared.themeMode.collect { mode ->
                    _themeMode.value = mode
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e(TAG, "No se pudo observar el tema guardado.", error)
            }
        }
    }

    private companion object {
        const val TAG = "NoDistraApplication"
    }
}