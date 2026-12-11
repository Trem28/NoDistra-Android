package com.example.nodistra.presentation.report

import com.example.nodistra.presentation.format.formatCompactDuration
import com.example.nodistra.presentation.format.formatDuration
import com.example.nodistra.presentation.components.AppIcon

import com.example.nodistra.ui.theme.NoDistraBackground
import com.example.nodistra.ui.theme.NoDistraMuted
import com.example.nodistra.ui.theme.NoDistraOnBackground
import com.example.nodistra.ui.theme.NoDistraPrimary
import com.example.nodistra.ui.theme.NoDistraSurface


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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver



@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeeklyReportScreen(viewModel: WeeklyReportViewModel) {
    val state by viewModel.uiState.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    var titleVisible by remember { mutableStateOf(true) }
    val titleScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (consumed.y < -4f) titleVisible = false
                if (consumed.y > 4f) titleVisible = true
                return Offset.Zero
            }
        }
    }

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
            containerColor = NoDistraSurface,
            titleContentColor = NoDistraOnBackground,
            textContentColor = NoDistraMuted
        )
    }

    Scaffold(
        modifier = Modifier.nestedScroll(titleScrollConnection),
        containerColor = NoDistraBackground,
        topBar = {
            androidx.compose.animation.AnimatedVisibility(
                visible = titleVisible,
                enter = androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.fadeOut()
            ) {
                TopAppBar(
                title = {
                    Text(
                        text = "Semana",
                        color = NoDistraOnBackground,
                        style = MaterialTheme.typography.headlineMedium
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = NoDistraBackground,
                    scrolledContainerColor = NoDistraBackground
                ),
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(NoDistraBackground)
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (state.isLoading && state.profile == null && !state.hasUsageAccess) {
                Text("Cargando reporte…", color = NoDistraMuted)
            } else if (!state.hasUsageAccess) {
                ReportCard(title = "Acceso de uso necesario") {
                    Text(
                        "Habilita el acceso a datos de uso en Ajustes para consultar la actividad de las apps seleccionadas.",
                        color = NoDistraMuted
                    )
                    Button(
                        onClick = viewModel::openUsageAccessSettings,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NoDistraPrimary,
                            contentColor = NoDistraOnBackground
                        )
                    ) {
                        Text("Abrir ajustes")
                    }
                }
            } else if (state.profile == null) {
                ReportCard(title = "No hay perfil configurado") {
                    Text(
                        "Completa la configuración inicial para generar el reporte de tus apps seleccionadas.",
                        color = NoDistraMuted
                    )
                }
            } else {
                ReportCard(title = "Esta semana") {
                    WeeklyUsageChart(
                        days = state.days,
                        maxDailyUsageSeconds = state.maximumDailyUsageSeconds
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SummaryCard(
                        title = "Uso de apps",
                        value = formatDuration(state.totalUsageSeconds),
                        modifier = Modifier.weight(1f)
                    )
                    SummaryCard(
                        title = "Tiempo restante de la meta",
                        value = formatDuration(state.remainingWeeklyBudgetSeconds),
                        modifier = Modifier.weight(1f)
                    )
                }

                ReportCard(title = "Uso por app") {
                    if (state.apps.isEmpty()) {
                        Text(
                            "No hay uso registrado para las apps seleccionadas durante esta semana.",
                            color = NoDistraMuted
                        )
                    } else {
                        state.apps.forEach { app ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    app.appName,
                                    modifier = Modifier.weight(1f),
                                    color = NoDistraOnBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    formatDuration(app.usageSeconds),
                                    color = NoDistraMuted
                                )
                                AppIcon(app.packageName, app.appName)
                            }
                        }
                    }
                }

            }
        }
    }
}

@Composable
private fun WeeklyUsageChart(
    days: List<WeeklyUsageDay>,
    maxDailyUsageSeconds: Long
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(182.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        val chartDays = if (days.size == 7) days else emptyList()
        if (chartDays.isEmpty()) {
            Text(
                "Aún no hay datos semanales disponibles.",
                color = NoDistraMuted,
                modifier = Modifier.align(Alignment.CenterVertically)
            )
        }

        chartDays.forEach { day ->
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
                    color = NoDistraMuted,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(126.dp)
                        .padding(vertical = 6.dp)
                        .background(NoDistraBackground, RoundedCornerShape(7.dp)),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    if (day.usageSeconds > 0L) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(fraction.coerceAtLeast(0.06f))
                                .background(NoDistraPrimary, RoundedCornerShape(7.dp))
                        )
                    }
                }
                Text(
                    day.dayLabel,
                    color = NoDistraMuted,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun SummaryCard(
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = NoDistraSurface),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, color = NoDistraMuted, style = MaterialTheme.typography.labelMedium)
            Text(
                value,
                color = NoDistraOnBackground,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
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
        colors = CardDefaults.cardColors(containerColor = NoDistraSurface),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, color = NoDistraOnBackground, style = MaterialTheme.typography.titleLarge)
            content(this)
        }
    }
}
