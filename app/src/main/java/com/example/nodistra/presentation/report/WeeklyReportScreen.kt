package com.example.nodistra.presentation.report

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver


private val ReportNavy = Color(0xFF172331)
private val ReportSlate = Color(0xFF354454)
private val ReportForest = Color(0xFF557A62)
private val ReportText = Color(0xFFF2F4F2)
private val ReportMuted = Color(0xFFC1C9CC)

@Composable
fun WeeklyReportScreen(viewModel: WeeklyReportViewModel) {
    val state by viewModel.uiState.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.reload()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    state.errorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::clearError,
            title = { Text("No se pudo cargar el reporte") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = viewModel::clearError) {
                    Text("Entendido")
                }
            },
            containerColor = ReportSlate,
            titleContentColor = ReportText,
            textContentColor = ReportMuted
        )
    }

    Scaffold(
        containerColor = ReportNavy,
        topBar = {
            Text(
                text = "Semana",
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                color = ReportText,
                style = MaterialTheme.typography.headlineMedium
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(ReportNavy)
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (state.isLoading) {
                Text("Cargando reporte…", color = ReportMuted)
            }

            if (!state.hasUsageAccess) {
                ReportCard(title = "Acceso de uso necesario") {
                    Text(
                        "Habilita el acceso a datos de uso en Ajustes para consultar la actividad de las apps seleccionadas.",
                        color = ReportMuted
                    )
                    Button(
                        onClick = viewModel::openUsageAccessSettings,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ReportForest,
                            contentColor = ReportText
                        )
                    ) {
                        Text("Abrir ajustes")
                    }
                }
            } else if (state.profile == null) {
                ReportCard(title = "No hay perfil configurado") {
                    Text(
                        "Completa la configuración inicial para generar el reporte de tus apps seleccionadas.",
                        color = ReportMuted
                    )
                }
            } else {
                ReportCard(title = "Uso total de la semana") {
                    Text(
                        formatDuration(state.totalUsageSeconds),
                        color = ReportForest,
                        style = MaterialTheme.typography.displaySmall
                    )
                    Text(
                        "Meta semanal: ${formatDuration(state.weeklyGoalSeconds)}",
                        color = ReportMuted
                    )
                    LinearProgressIndicator(
                        progress = { state.weeklyProgress },
                        modifier = Modifier.fillMaxWidth(),
                        color = ReportForest,
                        trackColor = ReportNavy
                    )
                    Text(
                        "Margen restante frente a la meta: " +
                                formatDuration(state.remainingWeeklyBudgetSeconds),
                        color = ReportMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                ReportCard(title = "Uso diario") {
                    WeeklyUsageChart(
                        days = state.days,
                        maxDailyUsageSeconds = state.maximumDailyUsageSeconds
                    )
                }

                ReportCard(title = "Uso por app") {
                    if (state.apps.isEmpty()) {
                        Text(
                            "No hay uso registrado para las apps seleccionadas durante esta semana.",
                            color = ReportMuted
                        )
                    } else {
                        state.apps.forEach { app ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(app.appName, color = ReportText)
                                Text(
                                    formatDuration(app.usageSeconds),
                                    color = ReportMuted
                                )
                            }
                        }
                    }
                }

                Text(
                    "El margen restante es la diferencia respecto a tu meta; no es una medición de tiempo ahorrado.",
                    color = ReportMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun WeeklyUsageChart(
    days: List<WeeklyUsageDay>,
    maxDailyUsageSeconds: Long
) {
    if (days.isEmpty()) {
        Text("No hay datos semanales disponibles.", color = ReportMuted)
        return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        days.forEach { day ->
            val fraction = if (maxDailyUsageSeconds <= 0L) {
                0f
            } else {
                (day.usageSeconds.toFloat() / maxDailyUsageSeconds)
                    .coerceIn(0f, 1f)
            }

            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom
            ) {
                Text(
                    formatCompactDuration(day.usageSeconds),
                    color = ReportMuted,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                        .padding(vertical = 4.dp)
                        .background(ReportNavy, RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    if (fraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(fraction)
                                .background(ReportForest, RoundedCornerShape(6.dp))
                        )
                    }
                }
                Text(
                    day.dayLabel,
                    color = ReportText,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
private fun ReportCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = ReportSlate),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, color = ReportText, style = MaterialTheme.typography.titleLarge)
            content(this)
        }
    }
}

private fun formatDuration(seconds: Long): String {
    val hours = seconds / 3_600
    val minutes = (seconds % 3_600) / 60

    return when {
        hours > 0 && minutes > 0 -> "$hours h $minutes min"
        hours > 0 -> "$hours h"
        else -> "$minutes min"
    }
}

private fun formatCompactDuration(seconds: Long): String {
    val hours = seconds / 3_600
    val minutes = (seconds % 3_600) / 60

    return when {
        hours > 0 -> "${hours}h"
        minutes > 0 -> "${minutes}m"
        else -> "0m"
    }
}