package com.example.nodistra.domain.model

import java.time.Instant
import java.time.LocalTime

sealed class ModelError(message: String) : Exception(message) {
    data object NonPositiveDailyLimit :
        ModelError("El límite diario debe ser mayor a cero.")

    data object PenaltyTooShort :
        ModelError("La penalización es demasiado corta.")

    data object SaveFailed :
        ModelError("No se pudieron guardar los datos.")

    data object LoadFailed :
        ModelError("No se pudieron cargar los datos.")
}

enum class BlockReason {
    COOLING_PAUSE,
    DAILY_LIMIT,
    SLEEP_MODE,
    COOLDOWN
}

data class BlockState(
    val isActive: Boolean,
    val reason: BlockReason,
    val unlockTime: Instant,
    val message: String
)

data class UserProfile(
    val displayName: String = "Usuario",
    val dailyLimitMinutes: Int = 60,
    val sleepTime: LocalTime = LocalTime.of(23, 0),
    val wakeTime: LocalTime = LocalTime.of(7, 0),
    val coolingPauseDurationSeconds: Long = 3_600,
    val selectedPackageNames: Set<String> = emptySet()
) {
    init {
        if (dailyLimitMinutes <= 0) {
            throw ModelError.NonPositiveDailyLimit
        }
        if (coolingPauseDurationSeconds < 3_600) {
            throw ModelError.PenaltyTooShort
        }
    }
}