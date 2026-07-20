package pion.tech.pionbase.feature.gamebooster.data

import android.app.NotificationManager
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

data class GameModeSettings(
    val isGameModeActive: Boolean = false,
    val isDndEnabled: Boolean = false,
    val isCallBlockingEnabled: Boolean = false,
    val previousInterruptionFilter: Int? = null,
)

interface GameModeRepository {
    val settings: Flow<GameModeSettings>

    suspend fun currentSettings(): GameModeSettings

    suspend fun setDndEnabled(enabled: Boolean)

    suspend fun setCallBlockingEnabled(enabled: Boolean)

    suspend fun setGameModeActive(active: Boolean)
}

@Singleton
class GameModeRepositoryImpl
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
        @ApplicationContext context: Context,
    ) : GameModeRepository {
        private val notificationManager =
            context.getSystemService(NotificationManager::class.java)

        override val settings: Flow<GameModeSettings> =
            dataStore.data
                .map(::toSettings)
                .catch { emit(GameModeSettings()) }

        override suspend fun currentSettings(): GameModeSettings = settings.first()

        override suspend fun setDndEnabled(enabled: Boolean) {
            val current = currentSettings()
            if (enabled == current.isDndEnabled) return

            if (current.isGameModeActive && enabled) {
                check(notificationManager.isNotificationPolicyAccessGranted) {
                    "Notification policy access is not granted"
                }
                val previousFilter = notificationManager.currentInterruptionFilter
                try {
                    notificationManager.setInterruptionFilter(
                        NotificationManager.INTERRUPTION_FILTER_PRIORITY,
                    )
                    dataStore.edit {
                        it[IS_DND_ENABLED] = true
                        it[PREVIOUS_INTERRUPTION_FILTER] = previousFilter
                    }
                } catch (error: Exception) {
                    runCatching {
                        notificationManager.setInterruptionFilter(previousFilter)
                    }
                    throw error
                }
            } else {
                if (current.isGameModeActive && !enabled &&
                    notificationManager.isNotificationPolicyAccessGranted
                ) {
                    notificationManager.setInterruptionFilter(
                        current.previousInterruptionFilter
                            ?: NotificationManager.INTERRUPTION_FILTER_ALL,
                    )
                }
                dataStore.edit {
                    it[IS_DND_ENABLED] = enabled
                    if (!enabled) it.remove(PREVIOUS_INTERRUPTION_FILTER)
                }
            }
        }

        override suspend fun setCallBlockingEnabled(enabled: Boolean) {
            dataStore.edit { it[IS_CALL_BLOCKING_ENABLED] = enabled }
        }

        override suspend fun setGameModeActive(active: Boolean) {
            val current = currentSettings()
            if (active == current.isGameModeActive) return

            if (active && current.isDndEnabled) {
                check(notificationManager.isNotificationPolicyAccessGranted) {
                    "Notification policy access is not granted"
                }
                val previousFilter = notificationManager.currentInterruptionFilter
                try {
                    notificationManager.setInterruptionFilter(
                        NotificationManager.INTERRUPTION_FILTER_PRIORITY,
                    )
                    dataStore.edit {
                        it[PREVIOUS_INTERRUPTION_FILTER] = previousFilter
                        it[IS_GAME_MODE_ACTIVE] = true
                    }
                } catch (error: Exception) {
                    runCatching {
                        notificationManager.setInterruptionFilter(previousFilter)
                    }
                    throw error
                }
            } else {
                if (!active && current.isDndEnabled &&
                    notificationManager.isNotificationPolicyAccessGranted
                ) {
                    notificationManager.setInterruptionFilter(
                        current.previousInterruptionFilter
                            ?: NotificationManager.INTERRUPTION_FILTER_ALL,
                    )
                }
                dataStore.edit {
                    it[IS_GAME_MODE_ACTIVE] = active
                    if (!active) it.remove(PREVIOUS_INTERRUPTION_FILTER)
                }
            }
        }

        private fun toSettings(preferences: Preferences) =
            GameModeSettings(
                isGameModeActive = preferences[IS_GAME_MODE_ACTIVE] ?: false,
                isDndEnabled = preferences[IS_DND_ENABLED] ?: false,
                isCallBlockingEnabled = preferences[IS_CALL_BLOCKING_ENABLED] ?: false,
                previousInterruptionFilter = preferences[PREVIOUS_INTERRUPTION_FILTER],
            )

        private companion object {
            val IS_GAME_MODE_ACTIVE = booleanPreferencesKey("game_mode_active")
            val IS_DND_ENABLED = booleanPreferencesKey("game_mode_dnd_enabled")
            val IS_CALL_BLOCKING_ENABLED = booleanPreferencesKey("game_mode_call_blocking_enabled")
            val PREVIOUS_INTERRUPTION_FILTER = intPreferencesKey("game_mode_previous_filter")
        }
    }
