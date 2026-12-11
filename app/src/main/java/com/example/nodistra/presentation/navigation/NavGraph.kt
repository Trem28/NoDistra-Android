package com.example.nodistra.presentation.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.example.nodistra.presentation.dashboard.DashboardScreen
import com.example.nodistra.presentation.dashboard.DashboardViewModel
import com.example.nodistra.presentation.report.WeeklyReportScreen
import com.example.nodistra.presentation.report.WeeklyReportViewModel
import com.example.nodistra.presentation.settings.SettingsScreen
import com.example.nodistra.presentation.settings.SettingsViewModel

internal sealed class MainDestination(
    val route: String,
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    data object Dashboard : MainDestination("dashboard", "Inicio", Icons.Filled.Home)
    data object Report : MainDestination("weekly_report", "Semana", Icons.Filled.DateRange)
    data object Settings : MainDestination("settings", "Ajustes", Icons.Filled.Settings)
}

internal val mainDestinations = listOf(
    MainDestination.Dashboard,
    MainDestination.Report,
    MainDestination.Settings
)

@Composable
fun NavGraph(
    navController: NavHostController,
    modifier: Modifier = Modifier,
    dockTopPx: Int = 0,
    screenHeightPx: Int = 0
) {
    NavHost(
        navController = navController,
        startDestination = MainDestination.Dashboard.route,
        modifier = modifier,
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { EnterTransition.None },
        popExitTransition = { ExitTransition.None }
    ) {
        composable(MainDestination.Dashboard.route) {
            val viewModel: DashboardViewModel = viewModel()
            DashboardScreen(
                viewModel = viewModel,
                dockTopPx = dockTopPx,
                screenHeightPx = screenHeightPx
            )
        }

        composable(MainDestination.Report.route) {
            val viewModel: WeeklyReportViewModel = viewModel()
            WeeklyReportScreen(viewModel = viewModel)
        }

        composable(MainDestination.Settings.route) {
            val viewModel: SettingsViewModel = viewModel()
            SettingsScreen(viewModel = viewModel)
        }
    }
}