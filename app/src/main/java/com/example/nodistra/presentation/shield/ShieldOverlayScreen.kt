package com.example.nodistra.presentation.shield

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.nodistra.domain.model.BlockReason
import com.example.nodistra.domain.model.BlockState
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant

private val ShieldNavy = Color(0xFF0F141C)
private val ShieldForest = Color(0xFF2D6A4F)
private val ShieldText = Color(0xFFF2F4F2)
private val ShieldMuted = Color(0xFFC1C9CC)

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
        color = ShieldNavy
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
                color = ShieldText,
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(16.dp))

            Text(
                text = blockState.message.ifBlank { subtitle },
                color = ShieldMuted,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )

            if (remainingSeconds > 0) {
                Spacer(Modifier.height(24.dp))
                Text(
                    text = "Se desbloquea en ${formatRemainingTime(remainingSeconds)}",
                    color = ShieldMuted,
                    style = MaterialTheme.typography.titleMedium
                )
            }

            Spacer(Modifier.height(32.dp))

            Button(
                onClick = onReturnToHome,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ShieldForest,
                    contentColor = ShieldText
                )
            ) {
                Text("Volver a la pantalla de inicio")
            }
        }
    }
}

private fun formatRemainingTime(seconds: Long): String {
    val hours = seconds / 3_600
    val minutes = (seconds % 3_600) / 60
    return "${hours}h ${minutes}m"
}