package com.example.nodistra.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.nodistra.domain.model.BlockReason
import com.example.nodistra.domain.model.BlockState
import com.example.nodistra.domain.model.AppThemeMode
import com.example.nodistra.domain.model.UserProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import java.time.Instant
import java.time.LocalTime
import java.util.Date

private val Context.storageDataStore by preferencesDataStore(
    name = "nodistra_preferences"
)

sealed class StorageError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    data class encodingFailed(val detail: String, val originalCause: Throwable? = null) :
        StorageError("No se pudo codificar el objeto a JSON: $detail", originalCause)

    data class decodingFailed(val detail: String, val originalCause: Throwable? = null) :
        StorageError("No se pudo decodificar el objeto desde JSON: $detail", originalCause)

    object userDefaultsUnavailable :
        StorageError("El almacenamiento local no está disponible.")

    object profileNotFound :
        StorageError("No se encontró un perfil de usuario guardado.")

    object blockStateNotFound :
        StorageError("No se encontró un estado de bloqueo guardado.")

    class saveFailed(cause: Throwable) :
        StorageError("No se pudieron guardar los datos.", cause)

    class loadFailed(cause: Throwable) :
        StorageError("No se pudieron cargar los datos.", cause)

    val errorDescription: String
        get() = message ?: "Error de almacenamiento."
}

@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val id: Int = 0,
    val displayName: String,
    @ColumnInfo(name = "dailyLimitMinutes")
    val plannedDistractingUsageMinutes: Int,
    val sleepTime: String,
    val wakeTime: String,
    val coolingPauseDurationSeconds: Long,
    val selectedPackageNamesJson: String
)

@Entity(tableName = "block_state")
data class BlockStateEntity(
    @PrimaryKey val id: Int = 0,
    val isActive: Boolean,
    val reason: String,
    val unlockTimeEpochMillis: Long,
    val message: String
)

@Dao
interface UserProfileDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(userProfile: UserProfileEntity)

    @Query("SELECT * FROM user_profile WHERE id = 0 LIMIT 1")
    suspend fun load(): UserProfileEntity?

    @Query("DELETE FROM user_profile")
    suspend fun deleteAll()
}

@Dao
interface BlockStateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(blockState: BlockStateEntity)

    @Query("SELECT * FROM block_state WHERE id = 0 LIMIT 1")
    suspend fun load(): BlockStateEntity?

    @Query("DELETE FROM block_state")
    suspend fun deleteAll()
}

@Database(
    entities = [UserProfileEntity::class, BlockStateEntity::class],
    version = 1,
    exportSchema = false
)
abstract class StorageDatabase : RoomDatabase() {
    abstract fun userProfileDao(): UserProfileDao
    abstract fun blockStateDao(): BlockStateDao
}

class StorageManager private constructor(context: Context) {

    private val database = Room.databaseBuilder(
        context.applicationContext,
        StorageDatabase::class.java,
        "nodistra_storage.db"
    ).build()

    private val sharedPreferences = context.applicationContext.storageDataStore
    private val queue = Mutex()

    private object Keys {
        val userProfile = stringPreferencesKey("dd_user_profile")
        val blockState = stringPreferencesKey("dd_block_state")
        val onboardingCompleted = booleanPreferencesKey("dd_onboarding_completed")
        val lastSyncTimestamp = doublePreferencesKey("dd_last_sync_timestamp")
        val dailyLimitDay = stringPreferencesKey("dd_daily_limit_reached_day")
        val themeMode = stringPreferencesKey("dd_theme_mode")
    }

    val themeMode: Flow<AppThemeMode>
        get() = sharedPreferences.data.map { preferences ->
            AppThemeMode.entries.firstOrNull { it.name == preferences[Keys.themeMode] }
                ?: AppThemeMode.NODISTRA_BLACK
        }

    suspend fun saveThemeMode(themeMode: AppThemeMode) {
        queue.withLock {
            try {
                sharedPreferences.edit { preferences ->
                    preferences[Keys.themeMode] = themeMode.name
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                throw StorageError.saveFailed(error)
            }
        }
    }

    suspend fun saveUserProfile(profile: UserProfile) {
        queue.withLock {
            val entity = try {
                profile.toEntity()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                throw StorageError.encodingFailed(
                    error.localizedMessage ?: error.toString(),
                    error
                )
            }

            try {
                database.userProfileDao().save(entity)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                throw StorageError.saveFailed(error)
            }
        }
    }

    suspend fun loadUserProfile(): UserProfile? = queue.withLock {
        val entity = try {
            database.userProfileDao().load()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            throw StorageError.loadFailed(error)
        } ?: return@withLock null

        try {
            entity.toModel()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            throw StorageError.decodingFailed(
                error.localizedMessage ?: error.toString(),
                error
            )
        }
    }

    suspend fun saveBlockState(state: BlockState) {
        queue.withLock {
            val entity = try {
                state.toEntity()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                throw StorageError.encodingFailed(
                    error.localizedMessage ?: error.toString(),
                    error
                )
            }

            try {
                database.blockStateDao().save(entity)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                throw StorageError.saveFailed(error)
            }
        }
    }

    suspend fun loadBlockState(): BlockState? = queue.withLock {
        val entity = try {
            database.blockStateDao().load()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            throw StorageError.loadFailed(error)
        } ?: return@withLock null

        try {
            entity.toModel()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            throw StorageError.decodingFailed(
                error.localizedMessage ?: error.toString(),
                error
            )
        }
    }

    suspend fun isOnboardingCompleted(): Boolean = queue.withLock {
        try {
            sharedPreferences.data.first()[Keys.onboardingCompleted] ?: false
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            throw StorageError.loadFailed(error)
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        queue.withLock {
            try {
                sharedPreferences.edit { preferences ->
                    preferences[Keys.onboardingCompleted] = completed
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                throw StorageError.saveFailed(error)
            }
        }
    }

    suspend fun saveLastSyncTimestamp(date: Date) {
        queue.withLock {
            try {
                sharedPreferences.edit { preferences ->
                    preferences[Keys.lastSyncTimestamp] =
                        date.time / 1_000.0
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                throw StorageError.saveFailed(error)
            }
        }
    }

    suspend fun loadLastSyncTimestamp(): Date? = queue.withLock {
        try {
            val interval = sharedPreferences.data.first()[Keys.lastSyncTimestamp]
                ?: return@withLock null
            Date((interval * 1_000).toLong())
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            throw StorageError.loadFailed(error)
        }
    }

    suspend fun markDailyLimitReached(dayKey: String) {
        queue.withLock {
            try {
                sharedPreferences.edit { preferences ->
                    preferences[Keys.dailyLimitDay] = dayKey
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                throw StorageError.saveFailed(error)
            }
        }
    }

    suspend fun dailyLimitReachedDay(): String? = queue.withLock {
        try {
            sharedPreferences.data.first()[Keys.dailyLimitDay]
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            throw StorageError.loadFailed(error)
        }
    }

    suspend fun resetAllData() {
        queue.withLock {
            try {
                database.userProfileDao().deleteAll()
                database.blockStateDao().deleteAll()
                sharedPreferences.edit { preferences ->
                    preferences.remove(Keys.userProfile)
                    preferences.remove(Keys.blockState)
                    preferences.remove(Keys.onboardingCompleted)
                    preferences.remove(Keys.lastSyncTimestamp)
                    preferences.remove(Keys.dailyLimitDay)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                throw StorageError.saveFailed(error)
            }
        }
    }

    private fun UserProfile.toEntity(): UserProfileEntity {
        val selectedPackageNamesJson = JSONArray().apply {
            selectedPackageNames.forEach(::put)
        }.toString()

        return UserProfileEntity(
            displayName = displayName,
            plannedDistractingUsageMinutes = plannedDistractingUsageMinutes,
            sleepTime = sleepTime.toString(),
            wakeTime = wakeTime.toString(),
            coolingPauseDurationSeconds = coolingPauseDurationSeconds,
            selectedPackageNamesJson = selectedPackageNamesJson
        )
    }

    private fun UserProfileEntity.toModel(): UserProfile {
        val packages = JSONArray(selectedPackageNamesJson)
        val selectedPackageNames = buildSet {
            for (index in 0 until packages.length()) {
                add(packages.getString(index))
            }
        }

        return UserProfile(
            displayName = displayName,
            plannedDistractingUsageMinutes = plannedDistractingUsageMinutes,
            sleepTime = LocalTime.parse(sleepTime),
            wakeTime = LocalTime.parse(wakeTime),
            coolingPauseDurationSeconds = coolingPauseDurationSeconds,
            selectedPackageNames = selectedPackageNames
        )
    }

    private fun BlockState.toEntity() = BlockStateEntity(
        isActive = isActive,
        reason = reason.name,
        unlockTimeEpochMillis = unlockTime.toEpochMilli(),
        message = message
    )

    private fun BlockStateEntity.toModel() = BlockState(
        isActive = isActive,
        reason = BlockReason.valueOf(reason),
        unlockTime = Instant.ofEpochMilli(unlockTimeEpochMillis),
        message = message
    )

    companion object {
        @Volatile
        private var instance: StorageManager? = null

        val shared: StorageManager
            get() = instance ?: throw StorageError.userDefaultsUnavailable

        fun initialize(context: Context): StorageManager =
            instance ?: synchronized(this) {
                instance ?: StorageManager(context.applicationContext)
                    .also { instance = it }
            }
    }
}