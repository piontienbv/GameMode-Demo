package pion.tech.pionbase.feature.gamevpn.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pion.tech.pionbase.BuildConfig
import pion.tech.pionbase.feature.gamevpn.domain.BoostSessionCoordinator
import pion.tech.pionbase.feature.gamevpn.domain.GameVpnRepository
import pion.tech.pionbase.feature.gamevpn.domain.GameVpnPreferences
import pion.tech.pionbase.feature.gamevpn.domain.TunnelController
import pion.tech.pionbase.feature.gamevpn.domain.TunnelSessionProvider
import pion.tech.pionbase.feature.gamevpn.model.BoostState
import javax.inject.Inject

@HiltViewModel
class GameVpnViewModel @Inject constructor(
    private val repository: GameVpnRepository,
    private val coordinator: BoostSessionCoordinator,
    private val sessionProvider: TunnelSessionProvider,
    private val preferences: GameVpnPreferences,
    private val tunnelController: TunnelController,
) : ViewModel() {
    private val _state = MutableStateFlow(GameVpnUiState(demoData = BuildConfig.GAME_VPN_MOCK))
    val state = _state.asStateFlow()

    private val _events = Channel<GameVpnEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        viewModelScope.launch { coordinator.observeTunnelState() }
        viewModelScope.launch {
            coordinator.state.collect { boostState ->
                _state.update { it.copy(boostState = boostState) }
                if (boostState is BoostState.Connected) _events.send(GameVpnEvent.NavigateConnectionDetails)
            }
        }
        viewModelScope.launch {
            preferences.allowCellularHandover.collect { allowed ->
                _state.update { it.copy(allowCellularHandover = allowed) }
            }
        }
        viewModelScope.launch {
            tunnelController.physicalNetwork.collect { network ->
                _state.update { it.copy(physicalNetwork = network) }
            }
        }
        viewModelScope.launch {
            tunnelController.handoverDiagnostics.collect { diagnostics ->
                _state.update { it.copy(handoverDiagnostics = diagnostics) }
            }
        }
        loadGames()
    }

    fun onAction(action: GameVpnAction) {
        when (action) {
            is GameVpnAction.Search -> _state.update { it.copy(searchQuery = action.query) }
            is GameVpnAction.SelectGame -> {
                _state.update { current ->
                    current.copy(
                        selectedGame = action.game,
                        games = current.games.map { it.copy(selected = it.id == action.game.id) },
                    )
                }
                sendEvent(GameVpnEvent.NavigateBoostDetail)
            }
            GameVpnAction.MeasureRoutes -> measureRoutes()
            is GameVpnAction.SelectNode -> _state.update { it.copy(selectedNode = action.node) }
            GameVpnAction.Connect -> requestConnect()
            is GameVpnAction.PermissionResult -> connectAfterPermission(action.granted)
            GameVpnAction.Disconnect -> disconnect()
            GameVpnAction.StartGame -> startGame()
            GameVpnAction.OpenDetails -> sendEvent(GameVpnEvent.NavigateConnectionDetails)
            GameVpnAction.OpenDiagnostics -> sendEvent(GameVpnEvent.NavigateDiagnostics)
            is GameVpnAction.SetAllowCellularHandover ->
                setAllowCellularHandover(action.allowed)
            GameVpnAction.ForceLocalRecovery -> forceLocalRecovery()
            GameVpnAction.Retry -> loadGames()
        }
    }

    private fun loadGames() {
        viewModelScope.launch {
            try {
                retryPendingRevokes()
                _state.update { it.copy(games = repository.getGames()) }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _events.send(GameVpnEvent.ShowMessage("Unable to load games"))
            }
        }
    }

    private suspend fun retryPendingRevokes() {
        repository.consumePendingRevokes().forEach { sessionId ->
            try {
                sessionProvider.revoke(sessionId)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                repository.savePendingRevoke(sessionId)
            }
        }
    }

    private fun measureRoutes() {
        val game = state.value.selectedGame ?: return
        viewModelScope.launch {
            val recommendation = coordinator.measureAndRecommend(game)
            _state.update { it.copy(recommendation = recommendation, selectedNode = recommendation.recommended?.node) }
            if (recommendation.recommended != null) _events.send(GameVpnEvent.NavigateServerSelection)
            else _events.send(GameVpnEvent.ShowMessage("No accelerator is reachable"))
        }
    }

    private fun requestConnect() {
        val game = state.value.selectedGame ?: return
        val node = state.value.selectedNode ?: return
        viewModelScope.launch {
            coordinator.connect(game, node)
            _events.send(GameVpnEvent.RequestVpnPermission)
        }
    }

    private fun connectAfterPermission(granted: Boolean) {
        viewModelScope.launch {
            coordinator.onPermissionResult(granted)
            if (!granted) _events.send(GameVpnEvent.ShowMessage("VPN permission denied"))
        }
    }
    private fun disconnect() {
        viewModelScope.launch { coordinator.disconnect() }
    }

    private fun setAllowCellularHandover(allowed: Boolean) {
        viewModelScope.launch { preferences.setAllowCellularHandover(allowed) }
    }

    private fun forceLocalRecovery() {
        if (!BuildConfig.DEBUG) return
        viewModelScope.launch { tunnelController.forceLocalRecovery() }
    }

    private fun startGame() {
        val game = state.value.selectedGame ?: return
        if (state.value.boostState !is BoostState.Connected) return
        if (game.installed) sendEvent(GameVpnEvent.LaunchGame(game.packageName))
        else sendEvent(GameVpnEvent.ShowMessage("Game is not installed"))
    }

    private fun sendEvent(event: GameVpnEvent) {
        viewModelScope.launch { _events.send(event) }
    }
}
