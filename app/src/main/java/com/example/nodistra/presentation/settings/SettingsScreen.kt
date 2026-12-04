package com.example.nodistra.presentation.settings

import android.app.TimePickerDialog
import android.widget.ImageView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.layout.ColumnScope

private val SettingsNavy = Color(0xFF0F141C)
private val SettingsSlate = Color(0xFF222B36)
private val SettingsForest = Color(0xFF2D6A4F)
private val SettingsText = Color(0xFFF2F4F2)
private val SettingsMuted = Color(0xFF9AA7B2)
private val SettingsWarning = Color(0xFFD8B18A)

@Composable
fun SettingsScreen(viewModel: SettingsViewModel) {
    val state by viewModel.uiState.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshAccessibilityStatus()
                viewModel.refreshApps()
                viewModel.refreshBlockLock()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (state.message != null) {
        AlertDialog(
            onDismissRequest = viewModel::clearMessage,
            title = { Text("No se pudieron aplicar los ajustes") },
            text = { Text(state.message.orEmpty()) },
            confirmButton = {
                TextButton(onClick = viewModel::clearMessage) {
                    Text("Entendido")
                }
            },
            containerColor = SettingsSlate,
            titleContentColor = SettingsText,
            textContentColor = SettingsMuted
        )
    }

    Scaffold(
        containerColor = SettingsNavy,
        topBar = {
            Text(
                text = "Ajustes",
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                color = SettingsText,
                style = MaterialTheme.typography.headlineMedium
            )
        }
    ) { padding ->
        if (state.isLoading) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator(color = SettingsForest)
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (state.isLocked) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SettingsSlate),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "Configuración bloqueada",
                                    color = SettingsWarning,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                state.unlockTime?.let {
                                    Text(
                                        "Hay un bloqueo activo. Podrás editar a las ${formatTime(it)}.",
                                        color = SettingsMuted
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    SectionCard(title = "Tiempo estimado de uso") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(
                                enabled = !state.isLocked && !state.isSaving,
                                onClick = {
                                    viewModel.setPlannedUsageMinutes(state.plannedUsageMinutes - 5)
                                }
                            ) {
                                Text("−", style = MaterialTheme.typography.titleLarge)
                            }
                            Text(
                                formatMinutes(state.plannedUsageMinutes),
                                modifier = Modifier.weight(1f),
                                color = SettingsText,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            OutlinedButton(
                                enabled = !state.isLocked && !state.isSaving,
                                onClick = {
                                    viewModel.setPlannedUsageMinutes(state.plannedUsageMinutes + 5)
                                }
                            ) {
                                Text("+", style = MaterialTheme.typography.titleLarge)
                            }
                        }
                        Text(
                            "Meta total compartida entre las apps seleccionadas y distribuida durante tus horas despierto, según tu horario de sueño.",
                            color = SettingsMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                item {
                    SectionCard(title = "Horario de sueño") {
                        TimeSetting(
                            title = "Dormir",
                            time = state.sleepTime,
                            enabled = !state.isLocked && !state.isSaving,
                            onTimeSelected = viewModel::setSleepTime
                        )
                        HorizontalDivider(color = SettingsMuted.copy(alpha = 0.25f))
                        TimeSetting(
                            title = "Despertar",
                            time = state.wakeTime,
                            enabled = !state.isLocked && !state.isSaving,
                            onTimeSelected = viewModel::setWakeTime
                        )
                        Text(
                            "Debe durar al menos 15 minutos. Si las horas son iguales, el modo sueño se desactiva.",
                            color = SettingsMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                item {
                    SectionCard(title = "Aplicaciones bloqueadas") {
                        Text(
                            "${state.selectedPackageNames.size} seleccionadas",
                            color = SettingsMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                if (state.apps.isEmpty()) {
                    item {
                        Text(
                            "No se encontraron aplicaciones instaladas que aparezcan en el launcher.",
                            modifier = Modifier.padding(horizontal = 8.dp),
                            color = SettingsMuted
                        )
                    }
                } else {
                    state.apps
                        .groupBy { it.categoryOrder to it.category }
                        .toSortedMap(
                            compareBy<Pair<Int, String>> { it.first }.thenBy { it.second }
                        )
                        .forEach { (categoryKey, apps) ->
                            item(key = "app_category_${categoryKey.first}") {
                                Text(
                                    categoryKey.second,
                                    modifier = Modifier.padding(
                                        start = 4.dp,
                                        top = 8.dp,
                                        bottom = 2.dp
                                    ),
                                    color = SettingsMuted,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            items(apps, key = { it.packageName }) { app ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = SettingsSlate),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AndroidView(
                                            modifier = Modifier
                                                .padding(end = 12.dp)
                                                .size(36.dp),
                                            factory = { context ->
                                                ImageView(context).apply {
                                                    scaleType = ImageView.ScaleType.FIT_CENTER
                                                    contentDescription = app.name
                                                }
                                            },
                                            update = { imageView ->
                                                imageView.setImageDrawable(
                                                    runCatching {
                                                        imageView.context.packageManager
                                                            .getApplicationIcon(app.packageName)
                                                    }.getOrNull()
                                                )
                                            }
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(app.name, color = SettingsText)
                                            if (app.recommended) {
                                                Text(
                                                    "Recomendada para limitar",
                                                    color = SettingsForest,
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                        }
                                        Checkbox(
                                            checked = app.packageName in state.selectedPackageNames,
                                            onCheckedChange = { viewModel.toggleApp(app.packageName) },
                                            enabled = !state.isLocked && !state.isSaving
                                        )
                                    }
                                }
                            }
                        }
                }

                item {
                    SectionCard(title = "Permiso de Accesibilidad") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                if (state.isAccessibilityServiceEnabled) {
                                    "Servicio de NoDistra"
                                } else {
                                    "Activa el servicio de NoDistra"
                                },
                                color = SettingsText,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                color = if (state.isAccessibilityServiceEnabled) {
                                    SettingsForest.copy(alpha = 0.3f)
                                } else {
                                    SettingsMuted.copy(alpha = 0.15f)
                                },
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    if (state.isAccessibilityServiceEnabled) "✓ Permitido" else "Pendiente",
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    color = if (state.isAccessibilityServiceEnabled) {
                                        Color(0xFF82C995)
                                    } else {
                                        SettingsMuted
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                        if (!state.isAccessibilityServiceEnabled) {
                            OutlinedButton(onClick = viewModel::openAccessibilitySettings) {
                                Text("Abrir ajustes de accesibilidad")
                            }
                        }
                    }
                }

            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SettingsSlate),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(title, color = SettingsText, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun TimeSetting(
    title: String,
    time: LocalTime,
    enabled: Boolean,
    onTimeSelected: (LocalTime) -> Unit
) {
    val context = LocalContext.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = SettingsText, modifier = Modifier.weight(1f))
        OutlinedButton(
            enabled = enabled,
            onClick = {
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        onTimeSelected(LocalTime.of(hour, minute))
                    },
                    time.hour,
                    time.minute,
                    true
                ).show()
            }

        ) {
            Text(time.toString())
        }
    }
}

private fun formatMinutes(minutes: Int): String {
    if (minutes >= 60) {
        val hours = minutes / 60
        val remainingMinutes = minutes % 60
        return if (remainingMinutes == 0) {
            "$hours h"
        } else {
            "$hours h $remainingMinutes min"
        }
    }
    return "$minutes min"
}

private fun formatTime(instant: Instant): String =
    DateTimeFormatter.ofPattern("HH:mm")
        .withZone(ZoneId.systemDefault())
        .format(instant)