package com.example.nodistra.presentation.dashboard

import com.example.nodistra.presentation.format.formatDuration
import com.example.nodistra.presentation.components.AppIcon

import com.example.nodistra.ui.theme.NoDistraBackground
import com.example.nodistra.ui.theme.NoDistraError
import com.example.nodistra.ui.theme.NoDistraErrorContainer
import com.example.nodistra.ui.theme.NoDistraMuted
import com.example.nodistra.ui.theme.NoDistraOnBackground
import com.example.nodistra.ui.theme.NoDistraPrimary
import com.example.nodistra.ui.theme.NoDistraSurface


import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter


@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onOpenSettings: () -> Unit = {},
    dockTopPx: Int = 0,
    screenHeightPx: Int = 0
) {
    val state by viewModel.uiState.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current

    LaunchedEffect(lifecycleOwner, viewModel) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(30_000)
                viewModel.reload()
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

    LaunchedEffect(state.errorMessage) {
        if (state.errorMessage != null) {
            // El diálogo se representa directamente a partir del estado.
        }
    }

    if (state.errorMessage != null) {
        AlertDialog(
            onDismissRequest = viewModel::clearError,
            title = { Text("No se pudo actualizar") },
            text = { Text(state.errorMessage.orEmpty()) },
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

    Scaffold(containerColor = NoDistraBackground) { padding ->
        val dockViewportPadding = with(density) {
            if (dockTopPx > 0 && screenHeightPx > 0) {
                (screenHeightPx - dockTopPx).toDp() -
                    padding.calculateBottomPadding()
            } else {
                0.dp
            }
        }.coerceAtLeast(0.dp)

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = dockViewportPadding),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "NoDistra",
                        color = NoDistraOnBackground,
                        style = MaterialTheme.typography.headlineMedium
                    )
                }
            }

            if (!state.hasUsageAccess) {
                item {
                    InfoCard(
                        title = "Acceso de uso pendiente",
                        message = "Habilita el acceso a datos de uso en Ajustes para consultar el tiempo de tus apps seleccionadas.",
                        actionLabel = "Abrir ajustes de uso",
                        onAction = viewModel::openUsageAccessSettings
                    )
                }
            }

            if (!state.isAccessibilityServiceEnabled) {
                item {
                    InfoCard(
                        title = "Servicio de accesibilidad desactivado",
                        message = "Actívalo en Ajustes de Accesibilidad para que NoDistra pueda detectar las apps abiertas y mostrar el escudo.",
                        actionLabel = "Abrir accesibilidad",
                        onAction = viewModel::openAccessibilitySettings
                    )
                }
            }

            item {
                StatusCard(state = state)
            }

            item {
                UsageCard(state = state)
            }

            item {
                RulesCard(state = state)
            }
        }
    }
}

@Composable
private fun StatusCard(state: DashboardUiState) {
    val block = state.blockState
    val isBlocked = state.isBlocked

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isBlocked) NoDistraErrorContainer else NoDistraSurface
        ),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            ShieldMark(
                color = if (isBlocked) NoDistraError else NoDistraPrimary,
                modifier = Modifier.padding(2.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (isBlocked) {
                        block?.reason?.let(::blockReasonTitle) ?: "Bloqueo activo"
                    } else {
                        "Todo en equilibrio"
                    },
                    color = NoDistraOnBackground,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (isBlocked && block != null) {
                        "Desbloqueo a las ${formatTime(block.unlockTime)}"
                    } else {
                        "Tus apps seleccionadas están disponibles"
                    },
                    color = NoDistraMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun ShieldMark(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(34.dp)) {
        val shield = Path().apply {
            moveTo(size.width * 0.5f, size.height * 0.06f)
            lineTo(size.width * 0.88f, size.height * 0.2f)
            lineTo(size.width * 0.83f, size.height * 0.59f)
            quadraticTo(
                size.width * 0.75f,
                size.height * 0.82f,
                size.width * 0.5f,
                size.height * 0.96f
            )
            quadraticTo(
                size.width * 0.25f,
                size.height * 0.82f,
                size.width * 0.17f,
                size.height * 0.59f
            )
            lineTo(size.width * 0.12f, size.height * 0.2f)
            close()
        }
        drawPath(shield, color = color.copy(alpha = 0.22f))
        drawPath(shield, color = color, style = Stroke(width = 2.dp.toPx()))
    }
}

@Composable
private fun UsageCard(state: DashboardUiState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = NoDistraSurface),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Uso diario",
                color = NoDistraOnBackground,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            if (!state.hasUsageAccess) {
                Text(
                    "Concede el acceso de uso para mostrar el tiempo disponible.",
                    color = NoDistraMuted
                )
            } else if (state.profile == null) {
                Text(
                    "Aún no hay un perfil configurado.",
                    color = NoDistraMuted
                )
            } else if (state.dailyUsageSeconds != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    UsageProgressRing(
                        progress = state.progress,
                        modifier = Modifier.size(144.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "Usado hoy",
                            color = NoDistraMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            formatDuration(state.dailyUsageSeconds),
                            color = NoDistraOnBackground,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Meta: ${formatDuration(state.plannedUsageSeconds)}",
                            color = NoDistraMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                        state.remainingSeconds?.let { remaining ->
                            Text(
                                "Restante: ${formatDuration(remaining)}",
                                color = if (remaining == 0L) NoDistraError else NoDistraPrimary,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UsageProgressRing(progress: Float, modifier: Modifier = Modifier) {
    val trackColor = NoDistraMuted.copy(alpha = 0.2f)
    val progressColor = if (progress >= 1f) NoDistraError else NoDistraPrimary

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 12.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = androidx.compose.ui.geometry.Size(
                width = size.width - strokeWidth,
                height = size.height - strokeWidth
            )
            val arcTopLeft = androidx.compose.ui.geometry.Offset(inset, inset)

            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
            drawArc(
                color = progressColor,
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "${(progress.coerceIn(0f, 1f) * 100).toInt()}%",
                color = NoDistraOnBackground,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "de la meta",
                color = NoDistraMuted,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun RulesCard(state: DashboardUiState) {
    val profile = state.profile ?: return

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = NoDistraSurface),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Tus reglas",
                color = NoDistraOnBackground,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            RuleRow("Meta diaria de uso", "${profile.plannedDistractingUsageMinutes} min")
            RuleRow(
                "Modo sueño",
                "${profile.sleepTime} – ${profile.wakeTime}"
            )
            RuleRow("Apps seleccionadas", "${profile.selectedPackageNames.size}")

            Text(
                "Apps restringidas",
                color = NoDistraOnBackground,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 8.dp)
            )

            if (state.restrictedApps.isEmpty()) {
                Text("No hay apps seleccionadas.", color = NoDistraMuted)
            } else {
                state.restrictedApps.forEach { app ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            app.label,
                            modifier = Modifier.weight(1f),
                            color = NoDistraMuted
                        )
                        AppIcon(app.packageName, app.label)
                    }
                }
            }
        }
    }
}

@Composable
private fun RuleRow(title: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(title, color = NoDistraOnBackground)
        Spacer(modifier = Modifier.weight(1f))
        Text(value, color = NoDistraMuted)
    }
}

@Composable
private fun InfoCard(
    title: String,
    message: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = NoDistraSurface),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, color = NoDistraOnBackground, style = MaterialTheme.typography.titleMedium)
            Text(message, color = NoDistraMuted)
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(
                    containerColor = NoDistraPrimary,
                    contentColor = NoDistraOnBackground
                )
            ) {
                Text(actionLabel)
            }
        }
    }
}

private fun blockReasonTitle(reason: com.example.nodistra.domain.model.BlockReason): String =
    when (reason) {
        com.example.nodistra.domain.model.BlockReason.DAILY_LIMIT -> "Tiempo estimado alcanzado"
        com.example.nodistra.domain.model.BlockReason.SLEEP_MODE -> "Modo sueño"
        com.example.nodistra.domain.model.BlockReason.COOLING_PAUSE,
        com.example.nodistra.domain.model.BlockReason.COOLDOWN -> "Pausa activa"
    }

private fun formatTime(instant: Instant): String =
    DateTimeFormatter.ofPattern("HH:mm")
        .withZone(ZoneId.systemDefault())
        .format(instant)