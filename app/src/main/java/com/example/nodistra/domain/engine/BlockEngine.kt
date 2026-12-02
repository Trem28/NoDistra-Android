package com.example.nodistra.domain.engine

import com.example.nodistra.data.local.StorageManager
import com.example.nodistra.domain.model.BlockReason
import com.example.nodistra.domain.model.BlockState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalTime
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object BlockTime {

    fun isSleepWindow(now: Instant, sleepTime: LocalTime, wakeTime: LocalTime): Boolean {
        val nowCalendar = Calendar.getInstance().apply { timeInMillis = now.toEpochMilli() }
        val nowMin = nowCalendar.get(Calendar.HOUR_OF_DAY) * 60 +
            nowCalendar.get(Calendar.MINUTE)
        val sleepMin = sleepTime.hour * 60 + sleepTime.minute
        val wakeMin = wakeTime.hour * 60 + wakeTime.minute

        if (sleepMin == wakeMin) return false
        if (sleepMin < wakeMin) return nowMin >= sleepMin && nowMin < wakeMin
        return nowMin >= sleepMin || nowMin < wakeMin
    }

    fun nextWakeTime(now: Instant, wakeTime: LocalTime): Instant {
        val nowMillis = now.toEpochMilli()
        val calendar = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, wakeTime.hour)
            set(Calendar.MINUTE, wakeTime.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val candidate = calendar.timeInMillis

        if (nowMillis >= candidate) {
            calendar.add(Calendar.DAY_OF_MONTH, 1)
            return Instant.ofEpochMilli(calendar.timeInMillis)
        }
        return Instant.ofEpochMilli(candidate)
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
}

/**
 * Publishes the selected packages for the Android AccessibilityService to enforce.
 * Android has no ManagedSettingsStore equivalent; the service must observe this state.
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

    suspend fun reevaluate(now: Instant = Instant.now()) {
        val storage = StorageManager.shared
        val profile = storage.loadUserProfile() ?: return
        val selection = profile.selectedPackageNames

        if (BlockTime.isSleepWindow(now, profile.sleepTime, profile.wakeTime)) {
            BlockApplier.apply(selection)
            save(
                BlockState(
                    isActive = true,
                    reason = BlockReason.SLEEP_MODE,
                    unlockTime = BlockTime.nextWakeTime(now, profile.wakeTime),
                    message = "Modo Sueño activo. Descansa y vuelve por la mañana."
                )
            )
            return
        }

        if (storage.dailyLimitReachedDay() == BlockTime.dayKey(now)) {
            BlockApplier.apply(selection)
            save(
                BlockState(
                    isActive = true,
                    reason = BlockReason.DAILY_LIMIT,
                    unlockTime = BlockTime.nextMidnight(now),
                    message = "Has agotado tu límite diario. Nos vemos mañana."
                )
            )
            return
        }

        BlockApplier.clear()
        save(
            BlockState(
                isActive = false,
                reason = BlockReason.COOLDOWN,
                unlockTime = now,
                message = ""
            )
        )
    }

    private suspend fun save(state: BlockState) {
        StorageManager.shared.saveBlockState(state)
    }
}
