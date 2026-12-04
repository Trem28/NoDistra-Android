package com.example.nodistra.service

import android.accessibilityservice.AccessibilityService
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.example.nodistra.data.local.StorageManager
import com.example.nodistra.data.service.MonitorableAppFilter
import com.example.nodistra.data.service.UsageStatsHelper
import com.example.nodistra.domain.engine.BlockEngine
import com.example.nodistra.domain.model.BlockReason
import com.example.nodistra.domain.model.BlockState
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
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class AppBlockerAccessibilityService : AccessibilityService() {

    private val errorHandler = CoroutineExceptionHandler { _, error ->
        Log.e(TAG, "Error procesando el evento de accesibilidad.", error)
    }

    private val serviceScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + errorHandler)

    private lateinit var windowManager: WindowManager
    private var foregroundPackageName: String? = null
    private var shieldedPackageName: String? = null
    private var shieldView: LinearLayout? = null
    private var eventJob: Job? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WindowManager::class.java)
        StorageManager.initialize(applicationContext)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val packageName = event.packageName?.toString() ?: return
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
                    val isSelectedApp =
                        packageName in profile.selectedPackageNames &&
                            MonitorableAppFilter.isMonitorable(packageManager, packageName)

                    if (
                        isSelectedApp &&
                        blockState != null &&
                        blockState.isActive &&
                        blockState.unlockTime.isAfter(now)
                    ) {
                        val appName = try {
                            val appInfo = packageManager.getApplicationInfo(packageName, 0)
                            packageManager.getApplicationLabel(appInfo).toString()
                        } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                            packageName
                        }
                        blockState to appName
                    } else {
                        null
                    }
                }

                if (foregroundPackageName != packageName) return@launch
                if (result != null) {
                    showShield(packageName, result.first, result.second)
                } else {
                    removeShield()
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e(TAG, "No se pudo comprobar el bloqueo activo.", error)
                if (foregroundPackageName == packageName &&
                    shieldedPackageName != packageName
                ) {
                    removeShield()
                }
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        eventJob?.cancel()
        removeShield()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun showShield(packageName: String, blockState: BlockState, appName: String) {
        if (shieldView != null && shieldedPackageName == packageName) return
        removeShield()

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(36), dp(28), dp(36))
            background = GradientDrawable().apply {
                setColor(Color.rgb(15, 20, 28))
            }
            isClickable = true
            isFocusable = true
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(30), dp(24), dp(30))
            background = GradientDrawable().apply {
                setColor(Color.rgb(34, 43, 54))
                cornerRadius = dp(24).toFloat()
            }
        }

        card.addView(
            TextView(this).apply {
                text = "NoDistra"
                setTextColor(Color.rgb(91, 157, 119))
                textSize = 14f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
            },
            centeredLayoutParams()
        )

        card.addView(
            TextView(this).apply {
                text = blockTitle(blockState.reason)
                setTextColor(Color.rgb(242, 244, 242))
                textSize = 26f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
                setPadding(0, dp(18), 0, dp(8))
            },
            centeredLayoutParams()
        )

        card.addView(
            TextView(this).apply {
                text = blockState.message.ifBlank {
                    "El uso de $appName está pausado según tus límites."
                }
                setTextColor(Color.rgb(190, 201, 207))
                textSize = 16f
                gravity = Gravity.CENTER
            },
            centeredLayoutParams()
        )

        card.addView(
            TextView(this).apply {
                text = "Se desbloquea a las ${formatTime(blockState.unlockTime)}"
                setTextColor(Color.rgb(154, 167, 178))
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(0, dp(20), 0, dp(24))
            },
            centeredLayoutParams()
        )

        card.addView(
            Button(this).apply {
                text = "Volver al inicio"
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(Color.rgb(45, 106, 79))
                setOnClickListener {
                    performGlobalAction(GLOBAL_ACTION_HOME)
                }
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        content.addView(
            card,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            title = "NoDistraShield"
        }

        try {
            windowManager.addView(content, layoutParams)
            shieldView = content
            shieldedPackageName = packageName
            Log.i(TAG, "Escudo mostrado para $appName (${blockState.reason}).")
        } catch (error: SecurityException) {
            Log.e(TAG, "Android rechazó mostrar el escudo de accesibilidad.", error)
        } catch (error: WindowManager.BadTokenException) {
            Log.e(TAG, "No se pudo adjuntar la ventana del escudo.", error)
        }
    }

    private fun centeredLayoutParams() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun removeShield() {
        val view = shieldView ?: return
        shieldView = null
        shieldedPackageName = null

        try {
            windowManager.removeView(view)
        } catch (error: RuntimeException) {
            Log.w(TAG, "No se pudo retirar la ventana del escudo.", error)
        }
    }

    private fun blockTitle(reason: BlockReason): String = when (reason) {
        BlockReason.SLEEP_MODE -> "Modo sueño"
        BlockReason.DAILY_LIMIT -> "Tiempo estimado alcanzado"
        BlockReason.COOLING_PAUSE,
        BlockReason.COOLDOWN -> "Pausa activa"
    }

    private fun formatTime(instant: Instant): String =
        DateTimeFormatter.ofPattern("HH:mm")
            .withZone(ZoneId.systemDefault())
            .format(instant)

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val TAG = "AppBlockerService"
    }
}
