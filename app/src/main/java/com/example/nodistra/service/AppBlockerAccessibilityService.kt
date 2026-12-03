package com.example.nodistra.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import com.example.nodistra.data.local.StorageManager
import com.example.nodistra.data.service.UsageStatsHelper
import com.example.nodistra.domain.engine.BlockEngine
import com.example.nodistra.domain.model.BlockState
import com.example.nodistra.presentation.shield.ShieldOverlayScreen
import com.example.nodistra.ui.theme.NoDistraTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant

class AppBlockerAccessibilityService :
    AccessibilityService(),
    LifecycleOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    private val errorHandler = CoroutineExceptionHandler { _, error ->
        Log.e(TAG, "Error procesando el evento de accesibilidad.", error)
    }

    private val serviceScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + errorHandler)

    private lateinit var windowManager: WindowManager
    private var foregroundPackageName: String? = null
    private var shieldView: ComposeView? = null
    private var eventJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()

        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        windowManager = getSystemService(WindowManager::class.java)
        serviceInfo = serviceInfo.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            notificationTimeout = 100
            flags = 0
        }

        StorageManager.initialize(applicationContext)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val packageName = event.packageName?.toString() ?: return

        // El overlay pertenece a NoDistra. No debe interpretarse como navegación
        // fuera de la aplicación que se está bloqueando.
        if (packageName == applicationContext.packageName && shieldView != null) return

        foregroundPackageName = packageName
        eventJob?.cancel()
        eventJob = serviceScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val storage = StorageManager.shared
                    val profile = storage.loadUserProfile()
                        ?: return@withContext null
                    val usageHelper = UsageStatsHelper(applicationContext)

                    val usedSecondsToday = if (usageHelper.hasUsageAccess()) {
                        usageHelper.getDailyUsage(profile).totalSeconds
                    } else {
                        null
                    }

                    val now = Instant.now()
                    BlockEngine.reevaluate(
                        now = now,
                        usedSecondsToday = usedSecondsToday
                    )

                    val blockState = storage.loadBlockState()
                    val appName = try {
                        val appInfo = packageManager.getApplicationInfo(packageName, 0)
                        packageManager.getApplicationLabel(appInfo).toString()
                    } catch (_: PackageManager.NameNotFoundException) {
                        packageName
                    }

                    if (
                        packageName in profile.selectedPackageNames &&
                        blockState != null &&
                        blockState.isActive &&
                        blockState.unlockTime.isAfter(now)
                    ) {
                        blockState to appName
                    } else {
                        null
                    }
                }

                if (foregroundPackageName != packageName) return@launch

                if (result != null) {
                    showShield(result.first, result.second)
                } else {
                    removeShield()
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e(TAG, "No se pudo comprobar el bloqueo activo.", error)
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        eventJob?.cancel()
        removeShield()
        serviceScope.cancel()

        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)

        super.onDestroy()
    }

    private fun showShield(blockState: BlockState, appName: String) {
        if (!Settings.canDrawOverlays(this)) {
            Log.w(TAG, "Falta el permiso de superposición de pantalla.")
            removeShield()
            return
        }

        val existingView = shieldView
        if (existingView != null) {
            existingView.setContent {
                NoDistraTheme {
                    ShieldOverlayScreen(
                        blockState = blockState,
                        onReturnToHome = {
                            performGlobalAction(GLOBAL_ACTION_HOME)
                        }
                    )
                }
            }
            return
        }

        val composeView = ComposeView(this).apply {
            setViewCompositionStrategy(
                ViewCompositionStrategy.DisposeOnDetachedFromWindow
            )
            setViewTreeLifecycleOwner(this@AppBlockerAccessibilityService)
            contentDescription = "Bloqueo de $appName"
            setContent {
                NoDistraTheme {
                    ShieldOverlayScreen(
                        blockState = blockState,
                        onReturnToHome = {
                            performGlobalAction(GLOBAL_ACTION_HOME)
                        }
                    )
                }
            }
        }

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            title = "NoDistraShield"
        }

        try {
            windowManager.addView(composeView, layoutParams)
            shieldView = composeView
        } catch (error: SecurityException) {
            composeView.disposeComposition()
            Log.e(TAG, "Android rechazó mostrar el overlay.", error)
        } catch (error: WindowManager.BadTokenException) {
            composeView.disposeComposition()
            Log.e(TAG, "No se pudo adjuntar la ventana del escudo.", error)
        }
    }

    private fun removeShield() {
        val view = shieldView ?: return
        shieldView = null

        try {
            windowManager.removeView(view)
        } catch (error: IllegalArgumentException) {
            Log.w(TAG, "El overlay ya no estaba adjunto.", error)
        } finally {
            view.disposeComposition()
        }
    }

    private companion object {
        const val TAG = "AppBlockerService"
    }
}