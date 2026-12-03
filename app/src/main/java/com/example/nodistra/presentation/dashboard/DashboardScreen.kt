package com.example.nodistra.presentation.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val DashboardNavy = Color(0xFF0F141C)
private val DashboardSlate = Color(0xFF222B36)
private val DashboardForest = Color(0xFF2D6A4F)
private val DashboardText = Color(0xFFF2F4F2)
private val DashboardMuted = Color(0xFF9AA7B2)
private val DashboardEmerald = Color(0xFF438A68)
private val DashboardAlert = Color(0xFF9C4B50)

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onOpenSettings: () -> Unit = {}
) {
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
            containerColor = DashboardSlate,
            titleContentColor = DashboardText,
            textContentColor = DashboardMuted
        )
    }

    Scaffold(containerColor = DashboardNavy) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(DashboardNavy)
                .padding(horizontal = 16.dp),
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
                        color = DashboardText,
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

            item {
                Spacer(modifier = Modifier.padding(bottom = 8.dp))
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
            containerColor = if (isBlocked) Color(0xFF30252B) else DashboardSlate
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
                color = if (isBlocked) DashboardAlert else DashboardForest,
                modifier = Modifier.padding(2.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (isBlocked) {
                        block?.reason?.let(::blockReasonTitle) ?: "Bloqueo activo"
                    } else {
                        "Todo en equilibrio"
                    },
                    color = DashboardText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (isBlocked && block != null) {
                        "Desbloqueo a las ${formatTime(block.unlockTime)}"
                    } else {
                        "Tus apps seleccionadas están disponibles"
                    },
                    color = DashboardMuted,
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
        colors = CardDefaults.cardColors(containerColor = DashboardSlate),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Uso diario",
                color = DashboardText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            if (!state.hasUsageAccess) {
                Text(
                    "Concede el acceso de uso para mostrar el tiempo disponible.",
                    color = DashboardMuted
                )
            } else if (state.profile == null) {
                Text(
                    "Aún no hay un perfil configurado.",
                    color = DashboardMuted
                )
            } else if (state.dailyUsageSeconds != null) {
                Text(
                    formatDuration(state.dailyUsageSeconds),
                    color = DashboardText,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                UsageBarChart(
                    values = state.usageByAppSeconds,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp)
                )
                Text(
                    "Tiempo de uso de las apps seleccionadas",
                    color = DashboardMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun RulesCard(state: DashboardUiState) {
    val profile = state.profile ?: return

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DashboardSlate),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Tus reglas",
                color = DashboardText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            RuleRow("Límite diario", "${profile.dailyLimitMinutes} min")
            RuleRow(
                "Modo sueño",
                "${profile.sleepTime} – ${profile.wakeTime}"
            )
            RuleRow("Apps seleccionadas", "${profile.selectedPackageNames.size}")

            Text(
                "Apps restringidas",
                color = DashboardText,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 8.dp)
            )

            if (state.restrictedApps.isEmpty()) {
                Text("No hay apps seleccionadas.", color = DashboardMuted)
            } else {
                state.restrictedApps.forEach { appName ->
                    Text("• $appName", color = DashboardMuted)
                }
            }
        }
    }
}

@Composable
private fun UsageBarChart(values: List<Long>, modifier: Modifier = Modifier) {
    val maxValue = values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    Canvas(modifier = modifier) {
        if (values.isEmpty()) return@Canvas

        val gap = 6.dp.toPx()
        val barWidth = ((size.width - gap * (values.size - 1)) / values.size)
            .coerceAtLeast(2.dp.toPx())
        val chartHeight = size.height - 18.dp.toPx()

        values.forEachIndexed { index, value ->
            val fraction = (value.toFloat() / maxValue).coerceIn(0.08f, 1f)
            val left = index * (barWidth + gap)
            val top = chartHeight * (1f - fraction)
            drawRoundRect(
                color = if (index % 3 == 1) DashboardMuted.copy(alpha = 0.42f)
                else DashboardEmerald,
                topLeft = androidx.compose.ui.geometry.Offset(left, top),
                size = androidx.compose.ui.geometry.Size(barWidth, chartHeight - top),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2)
            )
        }
    }
}

@Composable
private fun RuleRow(title: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(title, color = DashboardText)
        Spacer(modifier = Modifier.weight(1f))
        Text(value, color = DashboardMuted)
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
        colors = CardDefaults.cardColors(containerColor = DashboardSlate),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, color = DashboardText, style = MaterialTheme.typography.titleMedium)
            Text(message, color = DashboardMuted)
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(
                    containerColor = DashboardForest,
                    contentColor = DashboardText
                )
            ) {
                Text(actionLabel)
            }
        }
    }
}

private fun blockReasonTitle(reason: com.example.nodistra.domain.model.BlockReason): String =
    when (reason) {
        com.example.nodistra.domain.model.BlockReason.DAILY_LIMIT -> "Límite diario agotado"
        com.example.nodistra.domain.model.BlockReason.SLEEP_MODE -> "Modo sueño"
        com.example.nodistra.domain.model.BlockReason.COOLING_PAUSE,
        com.example.nodistra.domain.model.BlockReason.COOLDOWN -> "Pausa activa"
    }

private fun formatDuration(seconds: Long): String {
    val hours = seconds / 3_600
    val minutes = (seconds % 3_600) / 60
    return if (hours > 0) {
        "%02d:%02d".format(hours, minutes)
    } else {
        "%d min".format(minutes)
    }
}

private fun formatTime(instant: Instant): String =
    DateTimeFormatter.ofPattern("HH:mm")
        .withZone(ZoneId.systemDefault())
        .format(instant)