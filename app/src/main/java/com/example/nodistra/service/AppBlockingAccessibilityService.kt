package com.example.nodistra.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.accessibility.AccessibilityEvent
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.util.Log
import com.example.nodistra.data.local.StorageManager
import com.example.nodistra.domain.engine.BlockApplier
import com.example.nodistra.domain.engine.BlockEngine
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class AppBlockingAccessibilityService : AccessibilityService() {

    private val serviceJob = SupervisorJob()

    private val errorHandler = CoroutineExceptionHandler { _, error ->
        Log.e(TAG, "No se pudo actualizar el estado del bloqueo.", error)
    }

    private val serviceScope =
        CoroutineScope(serviceJob + Dispatchers.Main.immediate + errorHandler)

    private lateinit var windowManager: WindowManager
    private var monitoredPackageNames: Set<String> = emptySet()
    private var foregroundPackageName: String? = null
    private var shieldView: LinearLayout? = null

    override fun onServiceConnected() {
        super.onServiceConnected()

        windowManager = getSystemService(WindowManager::class.java)
        serviceInfo = serviceInfo.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            notificationTimeout = 100
            flags = 0
        }

        StorageManager.initialize(applicationContext)

        serviceScope.launch {
            BlockApplier.applicationPackageNames.collect { packageNames ->
                monitoredPackageNames = packageNames
                updateShield()
            }
        }

        serviceScope.launch {
            BlockEngine.reevaluate()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        foregroundPackageName = event.packageName?.toString()
        updateShield()
    }

    override fun onInterrupt() {
        // El bloqueo permanece activo; la próxima transición de ventana vuelve a evaluarlo.
    }

    override fun onDestroy() {
        removeShield()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun updateShield() {
        val foregroundPackage = foregroundPackageName
        val shouldBlock = foregroundPackage != null &&
                foregroundPackage in monitoredPackageNames

        if (shouldBlock) {
            showShield(foregroundPackage!!)
        } else {
            removeShield()
        }
    }

    private fun showShield(blockedPackage: String) {
        if (shieldView != null) return

        val appName = try {
            packageManager
                .getApplicationInfo(blockedPackage, 0)
                .loadLabel(packageManager)
                .toString()
        } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
            blockedPackage
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            setBackgroundColor(Color.rgb(232, 236, 234))
            isClickable = true
            isFocusable = true

            addView(
                TextView(context).apply {
                    text = "Es momento de hacer una pausa"
                    textSize = 24f
                    setTextColor(Color.rgb(35, 54, 48))
                    gravity = Gravity.CENTER
                },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )

            addView(
                TextView(context).apply {
                    text = "$appName está bloqueada según tu configuración."
                    textSize = 16f
                    setTextColor(Color.rgb(55, 65, 75))
                    gravity = Gravity.CENTER
                    setPadding(0, 24, 0, 32)
                },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )

            addView(
                Button(context).apply {
                    text = "Salir a la pantalla de inicio"
                    setOnClickListener {
                        performGlobalAction(GLOBAL_ACTION_HOME)
                    }
                },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE
        )

        windowManager.addView(layout, layoutParams)
        shieldView = layout
    }

    private fun removeShield() {
        shieldView?.let { view ->
            windowManager.removeView(view)
            shieldView = null
        }
    }

    private companion object {
        const val TAG = "NoDistraAccessibility"
    }
}