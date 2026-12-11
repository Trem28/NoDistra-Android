package com.example.nodistra.presentation.onboarding

import com.example.nodistra.ui.theme.NoDistraBackground
import com.example.nodistra.ui.theme.NoDistraMuted
import com.example.nodistra.ui.theme.NoDistraOnBackground
import com.example.nodistra.ui.theme.NoDistraPrimary
import com.example.nodistra.ui.theme.NoDistraSurface
import com.example.nodistra.presentation.components.AppIcon


import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.LocalTime
import androidx.compose.foundation.layout.ColumnScope


@Composable
fun OnboardingScreen(
    viewModel: OnboardingViewModel,
    onComplete: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
                viewModel.refreshApps()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.completed) {
        if (state.completed) onComplete()
    }

    if (state.errorMessage != null) {
        AlertDialog(
            onDismissRequest = viewModel::clearError,
            title = { Text("No se pudo guardar") },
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(NoDistraBackground)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.currentStep == 0) {
                        LeafMark()
                    }
                    Text(
                        text = "Paso ${state.currentStep + 1} de 3",
                        color = NoDistraMuted,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                LinearProgressIndicator(
                    progress = { (state.currentStep + 1) / 3f },
                    modifier = Modifier.fillMaxWidth(),
                    color = NoDistraPrimary,
                    trackColor = NoDistraSurface
                )
            }

            when (state.currentStep) {
                0 -> ScheduleStep(
                    state = state,
                    onSleepTimeChange = viewModel::setSleepTime,
                    onWakeTimeChange = viewModel::setWakeTime
                )
                1 -> LimitStep(
                    state = state,
                    onLimitChange = viewModel::adjustPlannedUsage
                )
                else -> AppSelectionStep(
                    state = state,
                    onToggleApp = viewModel::toggleApp,
                    onUsageSettings = viewModel::openUsageAccessSettings,
                    onAccessibilitySettings = viewModel::openAccessibilitySettings
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (state.currentStep > 0) {
                    OutlinedButton(
                        onClick = { viewModel.setCurrentStep(state.currentStep - 1) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Atrás")
                    }
                }

                Button(
                    onClick = {
                        if (state.currentStep < 2) {
                            viewModel.setCurrentStep(state.currentStep + 1)
                        } else {
                            viewModel.finishOnboarding()
                        }
                    },
                    enabled = !state.isSaving,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NoDistraPrimary,
                        contentColor = NoDistraOnBackground
                    )
                ) {
                    Text(
                        when {
                            state.isSaving -> "Guardando…"
                            state.currentStep < 2 -> "Continuar"
                            else -> "Finalizar"
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.ScheduleStep(
    state: OnboardingUiState,
    onSleepTimeChange: (LocalTime) -> Unit,
    onWakeTimeChange: (LocalTime) -> Unit
) {
    Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Text(
            "Configura tu descanso",
            color = NoDistraOnBackground,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            "Establece tu horario de sueño para mantener tus límites alineados con tu rutina.",
            color = NoDistraMuted
        )
        TimeCard(
            title = "Hora de dormir",
            time = state.sleepTime,
            onTimeChange = onSleepTimeChange
        )
        TimeCard(
            title = "Hora de despertar",
            time = state.wakeTime,
            onTimeChange = onWakeTimeChange
        )
    }
}

@Composable
private fun LeafMark() {
    val leafColor = NoDistraPrimary
    val stemColor = NoDistraBackground

    Canvas(modifier = Modifier.size(18.dp)) {
        rotate(-35f) {
            drawOval(
                color = leafColor,
                topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.22f, size.height * 0.08f),
                size = androidx.compose.ui.geometry.Size(size.width * 0.62f, size.height * 0.72f)
            )
        }
        drawLine(
            color = stemColor,
            start = androidx.compose.ui.geometry.Offset(size.width * 0.34f, size.height * 0.78f),
            end = androidx.compose.ui.geometry.Offset(size.width * 0.72f, size.height * 0.35f),
            strokeWidth = 1.2.dp.toPx()
        )
    }
}

@Composable
private fun TimeCard(
    title: String,
    time: LocalTime,
    onTimeChange: (LocalTime) -> Unit
) {
    val context = LocalContext.current

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = NoDistraSurface),
        shape = RoundedCornerShape(20.dp),
        onClick = {
            TimePickerDialog(
                context,
                { _, hour, minute -> onTimeChange(LocalTime.of(hour, minute)) },
                time.hour,
                time.minute,
                true
            ).show()
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    title.uppercase(),
                    color = NoDistraMuted,
                    style = MaterialTheme.typography.labelMedium,
                    letterSpacing = 1.sp
                )
                Text(
                    time.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")),
                    color = NoDistraOnBackground,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Medium
                )
            }
            Text(
                "CAMBIAR",
                color = NoDistraPrimary,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun ColumnScope.LimitStep(
    state: OnboardingUiState,
    onLimitChange: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Text(
            "¿Cuánto tiempo planeas usar apps distractoras?",
            color = NoDistraOnBackground,
            style = MaterialTheme.typography.headlineMedium
        )
        Text(
            "Indica tu tiempo total estimado al día. Se comparte entre las apps seleccionadas y se distribuye a lo largo de tus horas despierto, según el horario de sueño.",
            color = NoDistraMuted
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = NoDistraSurface),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    formatPlannedUsage(state.plannedUsageMinutes),
                    color = NoDistraPrimary,
                    style = MaterialTheme.typography.displaySmall
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = { onLimitChange(-15) }) {
                        Text("−15")
                    }
                    OutlinedButton(onClick = { onLimitChange(15) }) {
                        Text("+15")
                    }
                }
            }
        }
        Text("Puedes elegir entre 15 minutos y 8 horas.", color = NoDistraMuted)
    }
}

private fun formatPlannedUsage(minutes: Int): String {
    val hours = minutes / 60
    val remainingMinutes = minutes % 60
    return when {
        hours == 0 -> "$remainingMinutes min"
        remainingMinutes == 0 -> "$hours h"
        else -> "$hours h $remainingMinutes min"
    }
}

@Composable
private fun ColumnScope.AppSelectionStep(
    state: OnboardingUiState,
    onToggleApp: (String) -> Unit,
    onUsageSettings: () -> Unit,
    onAccessibilitySettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            "Elige las apps a monitorear",
            color = NoDistraOnBackground,
            style = MaterialTheme.typography.headlineMedium
        )
        Text(
            "Selecciona apps de ocio. La selección se guarda localmente en este dispositivo.",
            color = NoDistraMuted
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = NoDistraSurface),
            shape = RoundedCornerShape(16.dp)
        ) {
            if (state.apps.isEmpty()) {
                Text(
                    "No se encontraron apps con icono en el launcher.",
                    color = NoDistraMuted,
                    modifier = Modifier.padding(16.dp)
                )
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                    state.apps
                        .groupBy { it.categoryOrder to it.category }
                        .toSortedMap(
                            compareBy<Pair<Int, String>> { it.first }.thenBy { it.second }
                        )
                        .forEach { (categoryKey, apps) ->
                            item(key = "category_${categoryKey.first}") {
                                Text(
                                    categoryKey.second,
                                    modifier = Modifier.padding(
                                        start = 16.dp,
                                        top = 14.dp,
                                        bottom = 6.dp
                                    ),
                                    color = NoDistraMuted,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            items(apps, key = { it.packageName }) { app ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = app.packageName in state.selectedPackageNames,
                                        onCheckedChange = { onToggleApp(app.packageName) }
                                    )
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            app.name,
                                            modifier = Modifier.weight(1f, fill = false),
                                            color = NoDistraOnBackground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        AppIcon(app.packageName, app.name)
                                    }
                                    if (app.recommended) {
                                        Text(
                                            "Recomendada",
                                            color = NoDistraPrimary,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                        }
                }
            }
        }

        Text("Accesos necesarios para las funciones de Android", color = NoDistraOnBackground,
            style = MaterialTheme.typography.titleMedium)

        PermissionCard(
            title = "Acceso a datos de uso",
            granted = state.hasUsageAccess,
            buttonText = "Abrir ajustes de uso",
            onClick = onUsageSettings
        )
        PermissionCard(
            title = "Servicio de accesibilidad",
            granted = state.isAccessibilityServiceEnabled,
            buttonText = "Abrir ajustes de accesibilidad",
            onClick = onAccessibilitySettings
        )
    }
}

@Composable
private fun PermissionCard(
    title: String,
    granted: Boolean,
    buttonText: String,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = NoDistraSurface),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "$title: ${if (granted) "Activado" else "Pendiente"}",
                color = if (granted) NoDistraPrimary else NoDistraOnBackground
            )
            OutlinedButton(onClick = onClick) {
                Text(buttonText)
            }
        }
    }
}