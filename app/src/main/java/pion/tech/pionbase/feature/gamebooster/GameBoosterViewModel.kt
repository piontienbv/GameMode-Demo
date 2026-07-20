package pion.tech.pionbase.feature.gamebooster

import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pion.tech.pionbase.R
import pion.tech.pionbase.feature.gamebooster.data.GameModeRepository
import javax.inject.Inject

@HiltViewModel
class GameBoosterViewModel
    @Inject
    constructor(
        private val repository: GameModeRepository,
        @ApplicationContext private val context: Context,
    ) : ViewModel() {
        private val notificationManager = context.getSystemService(NotificationManager::class.java)
        private val roleManager = context.getSystemService(RoleManager::class.java)

        private val _state = MutableStateFlow(GameBoosterState())
        val state = _state.asStateFlow()

        private val _events = Channel<GameBoosterEvent>(Channel.BUFFERED)
        val events = _events.receiveAsFlow()

        init {
            viewModelScope.launch {
                repository.settings.collect { settings ->
                    _state.update {
                        it.copy(
                            isGameModeActive = settings.isGameModeActive,
                            isDndEnabled = settings.isDndEnabled,
                            isCallBlockingEnabled = settings.isCallBlockingEnabled,
                            isLoading = false,
                        )
                    }
                }
            }
            refreshPermissions()
        }

        fun onIntent(intent: GameBoosterIntent) {
            when (intent) {
                is GameBoosterIntent.SetGameMode -> setGameMode(intent.enabled)
                is GameBoosterIntent.SetDnd -> setDnd(intent.enabled)
                is GameBoosterIntent.SetCallBlocking -> setCallBlocking(intent.enabled)
                GameBoosterIntent.RefreshPermissions -> refreshPermissions()
            }
        }

        private fun setGameMode(enabled: Boolean) {
            viewModelScope.launch {
                runCatching { repository.setGameModeActive(enabled) }
                    .onFailure {
                        _events.send(GameBoosterEvent.ShowMessage(R.string.game_booster_action_failed))
                    }
            }
        }

        private fun setDnd(enabled: Boolean) {
            viewModelScope.launch {
                if (enabled && !hasDndAccess()) {
                    _events.send(GameBoosterEvent.RequestDndAccess)
                    return@launch
                }
                repository.setDndEnabled(enabled)
            }
        }

        private fun setCallBlocking(enabled: Boolean) {
            viewModelScope.launch {
                if (enabled && !hasCallScreeningRole()) {
                    _events.send(GameBoosterEvent.RequestCallScreeningRole)
                    return@launch
                }
                repository.setCallBlockingEnabled(enabled)
            }
        }

        private fun refreshPermissions() {
            viewModelScope.launch {
                val hasDndAccess = hasDndAccess()
                val hasCallRole = hasCallScreeningRole()
                _state.update {
                    it.copy(
                        isDndAccessGranted = hasDndAccess,
                        isCallScreeningRoleHeld = hasCallRole,
                    )
                }
                if (!hasDndAccess && state.value.isDndEnabled) repository.setDndEnabled(false)
                if (!hasCallRole && state.value.isCallBlockingEnabled) {
                    repository.setCallBlockingEnabled(false)
                }
            }
        }

        fun onDndAccessResult() {
            val granted = hasDndAccess()
            refreshPermissions()
            viewModelScope.launch {
                if (granted) {
                    repository.setDndEnabled(true)
                } else {
                    _events.send(GameBoosterEvent.ShowMessage(R.string.game_booster_dnd_denied))
                }
            }
        }

        fun onCallScreeningRoleResult() {
            val granted = hasCallScreeningRole()
            refreshPermissions()
            viewModelScope.launch {
                if (granted) {
                    repository.setCallBlockingEnabled(true)
                } else {
                    _events.send(GameBoosterEvent.ShowMessage(R.string.game_booster_call_role_denied))
                }
            }
        }

        private fun hasDndAccess() = notificationManager.isNotificationPolicyAccessGranted

        private fun hasCallScreeningRole() =
            roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) &&
                roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
    }
