package com.example.nodistra.presentation.shield

import com.example.nodistra.presentation.format.formatDuration

import com.example.nodistra.ui.theme.NoDistraBackground
import com.example.nodistra.ui.theme.NoDistraMuted
import com.example.nodistra.ui.theme.NoDistraOnBackground
import com.example.nodistra.ui.theme.NoDistraPrimary


import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.nodistra.domain.model.BlockReason
import com.example.nodistra.domain.model.BlockState
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant


@Composable
fun ShieldOverlayScreen(
    blockState: BlockState,
    onReturnToHome: () -> Unit
) {
    var remainingSeconds by remember(blockState.unlockTime) {
        mutableLongStateOf(
            Duration.between(Instant.now(), blockState.unlockTime)
                .seconds
                .coerceAtLeast(0)
        )
    }

    LaunchedEffect(blockState.unlockTime) {
        while (remainingSeconds > 0) {
            delay(1_000)
            remainingSeconds = Duration.between(
                Instant.now(),
                blockState.unlockTime
            ).seconds.coerceAtLeast(0)
        }
    }

    val title = when (blockState.reason) {
        BlockReason.SLEEP_MODE -> "Modo Sueño"
        BlockReason.DAILY_LIMIT -> "Tiempo estimado alcanzado"
        BlockReason.COOLING_PAUSE,
        BlockReason.COOLDOWN -> "Pausa de scrolling"
    }

    val subtitle = when (blockState.reason) {
        BlockReason.SLEEP_MODE ->
            "Es hora de descansar. Vuelve cuando termine tu horario de sueño."
        BlockReason.DAILY_LIMIT ->
            "Has alcanzado el tiempo que planeaste usar estas apps hoy."
        BlockReason.COOLING_PAUSE,
        BlockReason.COOLDOWN ->
            "Tómate una pausa antes de volver a esta aplicación."
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = NoDistraBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = title,
                color = NoDistraOnBackground,
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(16.dp))

            Text(
                text = blockState.message.ifBlank { subtitle },
                color = NoDistraMuted,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )

            if (remainingSeconds > 0) {
                Spacer(Modifier.height(24.dp))
                Text(
                    text = "Se desbloquea en ${formatDuration(remainingSeconds)}",
                    color = NoDistraMuted,
                    style = MaterialTheme.typography.titleMedium
                )
            }

            Spacer(Modifier.height(32.dp))

            Button(
                onClick = onReturnToHome,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = NoDistraPrimary,
                    contentColor = NoDistraOnBackground
                )
            ) {
                Text("Volver a la pantalla de inicio")
            }
        }
    }
}
