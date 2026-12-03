package com.example.nodistra.domain.engine

import com.example.nodistra.data.local.StorageManager
import com.example.nodistra.domain.model.BlockReason
import com.example.nodistra.domain.model.BlockState
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object BlockTime {

    fun isSleepWindow(now: Instant, sleepTime: LocalTime, wakeTime: LocalTime): Boolean {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = now.toEpochMilli()
        }
        val nowMin = calendar.get(Calendar.HOUR_OF_DAY) * 60 +
                calendar.get(Calendar.MINUTE)
        val sleepMin = sleepTime.hour * 60 + sleepTime.minute
        val wakeMin = wakeTime.hour * 60 + wakeTime.minute

        if (sleepMin == wakeMin) return false
        if (sleepMin < wakeMin) return nowMin >= sleepMin && nowMin < wakeMin
        return nowMin >= sleepMin || nowMin < wakeMin
    }

    fun awakeSecondsPerDay(sleepTime: LocalTime, wakeTime: LocalTime): Long {
        val sleepSeconds = sleepTime.toSecondOfDay().toLong()
        val wakeSeconds = wakeTime.toSecondOfDay().toLong()

        if (sleepSeconds == wakeSeconds) return SECONDS_PER_DAY

        val sleepMinutes = sleepTime.hour * 60 + sleepTime.minute
        val wakeMinutes = wakeTime.hour * 60 + wakeTime.minute

        return if (sleepMinutes < wakeMinutes) {
            SECONDS_PER_DAY - (wakeSeconds - sleepSeconds)
        } else {
            sleepSeconds - wakeSeconds
        }
    }

    fun awakeSecondsElapsed(
        now: Instant,
        sleepTime: LocalTime,
        wakeTime: LocalTime
    ): Long {
        val localTime = now.atZone(ZoneId.systemDefault()).toLocalTime()
        val currentSeconds = localTime.toSecondOfDay().toLong()
        val sleepSeconds = sleepTime.toSecondOfDay().toLong()
        val wakeSeconds = wakeTime.toSecondOfDay().toLong()

        if (sleepSeconds == wakeSeconds) return currentSeconds

        val sleepMinutes = sleepTime.hour * 60 + sleepTime.minute
        val wakeMinutes = wakeTime.hour * 60 + wakeTime.minute

        return if (sleepMinutes > wakeMinutes) {
            (currentSeconds - wakeSeconds).coerceIn(0L, sleepSeconds - wakeSeconds)
        } else {
            currentSeconds.coerceAtMost(sleepSeconds) +
                    (currentSeconds - wakeSeconds).coerceAtLeast(0L)
        }
    }

    fun nextWakeTime(now: Instant, wakeTime: LocalTime): Instant {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = now.toEpochMilli()
            set(Calendar.HOUR_OF_DAY, wakeTime.hour)
            set(Calendar.MINUTE, wakeTime.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        if (now.toEpochMilli() >= calendar.timeInMillis) {
            calendar.add(Calendar.DAY_OF_MONTH, 1)
        }
        return Instant.ofEpochMilli(calendar.timeInMillis)
    }

    fun nextMidnight(after: Instant): Instant {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = after.toEpochMilli()
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_MONTH, 1)
        }
        return Instant.ofEpochMilli(calendar.timeInMillis)
    }

    fun dayKey(date: Instant): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }
        return formatter.format(Date.from(date))
    }

    private const val SECONDS_PER_DAY = 24 * 60 * 60L
}

/**
 * Publishes the selected packages for the AccessibilityService.
 */
object BlockApplier {
    private val _applicationPackageNames = MutableStateFlow<Set<String>>(emptySet())

    val applicationPackageNames: StateFlow<Set<String>> =
        _applicationPackageNames.asStateFlow()

    fun apply(selection: Set<String>) {
        _applicationPackageNames.value = selection.toSet()
    }

    fun clear() {
        _applicationPackageNames.value = emptySet()
    }
}

object BlockEngine {

    suspend fun reevaluate(
        now: Instant = Instant.now(),
        usedSecondsToday: Long? = null
    ) {
        val storage = StorageManager.shared
        val profile = storage.loadUserProfile() ?: run {
            BlockApplier.clear()
            return
        }
        val selection = profile.selectedPackageNames

        // El horario de sueño siempre tiene prioridad: no mantener ni activar bloqueos.
        if (BlockTime.isSleepWindow(now, profile.sleepTime, profile.wakeTime)) {
            BlockApplier.clear()
            storage.saveBlockState(
                BlockState(
                    isActive = false,
                    reason = BlockReason.COOLDOWN,
                    unlockTime = now,
                    message = "Las restricciones están desactivadas durante el horario de sueño."
                )
            )
            return
        }

        // Las llamadas sin UsageStats no recalculan el presupuesto. Conservan un
        // bloqueo aún vigente y dejan que worker/servicio lo reevalúen con datos.
        if (usedSecondsToday == null) {
            val currentState = storage.loadBlockState()
            if (currentState != null && currentState.isActive &&
                currentState.unlockTime.isAfter(now)
            ) {
                BlockApplier.apply(selection)
            } else {
                BlockApplier.clear()
            }
            return
        }

        val usedSeconds = usedSecondsToday.coerceAtLeast(0L)
        val dailyLimitSeconds = profile.dailyLimitMinutes * 60L
        val todayKey = BlockTime.dayKey(now)

        if (usedSeconds >= dailyLimitSeconds) {
            storage.markDailyLimitReached(todayKey)
        }

        if (usedSeconds >= dailyLimitSeconds ||
            storage.dailyLimitReachedDay() == todayKey
        ) {
            BlockApplier.apply(selection)
            storage.saveBlockState(
                BlockState(
                    isActive = true,
                    reason = BlockReason.DAILY_LIMIT,
                    unlockTime = BlockTime.nextMidnight(now),
                    message = "Has alcanzado tu límite diario. El bloqueo termina a medianoche."
                )
            )
            return
        }

        val awakeSecondsPerDay =
            BlockTime.awakeSecondsPerDay(profile.sleepTime, profile.wakeTime)
        val awakeSecondsElapsed =
            BlockTime.awakeSecondsElapsed(now, profile.sleepTime, profile.wakeTime)

        val expectedUsageSeconds =
            dailyLimitSeconds * awakeSecondsElapsed / awakeSecondsPerDay

        if (usedSeconds > expectedUsageSeconds) {
            val deficitSeconds = usedSeconds - expectedUsageSeconds
            val waitSeconds = (
                    deficitSeconds * awakeSecondsPerDay + dailyLimitSeconds - 1
                    ) / dailyLimitSeconds

            BlockApplier.apply(selection)
            storage.saveBlockState(
                BlockState(
                    isActive = true,
                    reason = BlockReason.COOLING_PAUSE,
                    unlockTime = now.plusSeconds(waitSeconds.coerceAtLeast(1L)),
                    message = "Pausa de enfoque: el uso va por delante del ritmo diario permitido."
                )
            )
            return
        }

        BlockApplier.clear()
        storage.saveBlockState(
            BlockState(
                isActive = false,
                reason = BlockReason.COOLDOWN,
                unlockTime = now,
                message = ""
            )
        )
    }
}