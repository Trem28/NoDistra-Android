package com.example.nodistra

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.example.nodistra.presentation.navigation.MainScreen
import com.example.nodistra.presentation.onboarding.OnboardingScreen
import com.example.nodistra.presentation.onboarding.OnboardingViewModel
import com.example.nodistra.ui.theme.NoDistraTheme
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.core.view.WindowCompat
import android.os.Build
import android.graphics.Color as AndroidColor

class MainActivity : ComponentActivity() {

    private val noDistraApplication: NoDistraApplication
        get() = application as NoDistraApplication

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        setContent {
            val themeMode by noDistraApplication.themeMode.collectAsState()
            val systemIsDark = isSystemInDarkTheme()
            SideEffect {
                val insetsController = WindowCompat.getInsetsController(
                    window,
                    window.decorView
                )
                val useDarkColors = themeMode.isDark(systemIsDark)
                insetsController.isAppearanceLightStatusBars = !useDarkColors
                insetsController.isAppearanceLightNavigationBars = !useDarkColors
            }

            NoDistraTheme(themeMode) {
                val startupState by noDistraApplication.startupState.collectAsState()

                when {
                    startupState.isLoading -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }

                    startupState.errorMessage != null -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = startupState.errorMessage!!,
                                color = MaterialTheme.colorScheme.error
                            )
                            Button(
                                onClick = noDistraApplication::refreshStartupState
                            ) {
                                Text("Reintentar")
                            }
                        }
                    }

                    startupState.hasProfile -> {
                        MainScreen()
                    }

                    else -> {
                        val onboardingViewModel: OnboardingViewModel = viewModel()
                        OnboardingScreen(
                            viewModel = onboardingViewModel,
                            onComplete = noDistraApplication::refreshStartupState
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        noDistraApplication.onAppForegrounded()
    }
}