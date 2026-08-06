package pion.tech.pionbase.feature.gamevpn.presentation

import pion.tech.pionbase.feature.gamevpn.model.BoostState
import pion.tech.pionbase.feature.gamevpn.model.EdgeNode
import pion.tech.pionbase.feature.gamevpn.model.GameApp
import pion.tech.pionbase.feature.gamevpn.model.HandoverAttempt
import pion.tech.pionbase.feature.gamevpn.model.PhysicalNetwork
import pion.tech.pionbase.feature.gamevpn.model.RouteRecommendation

data class GameVpnUiState(
    val games: List<GameApp> = emptyList(),
    val searchQuery: String = "",
    val selectedGame: GameApp? = null,
    val selectedNode: EdgeNode? = null,
    val recommendation: RouteRecommendation? = null,
    val boostState: BoostState = BoostState.Idle,
    val demoData: Boolean = false,
    val allowCellularHandover: Boolean = false,
    val physicalNetwork: PhysicalNetwork? = null,
    val handoverDiagnostics: List<HandoverAttempt> = emptyList(),
) {
    val filteredGames: List<GameApp>
        get() = games.filter {
            searchQuery.isBlank() || it.displayName.contains(searchQuery, ignoreCase = true) ||
                it.packageName.contains(searchQuery, ignoreCase = true)
        }
}

sealed interface GameVpnAction {
    data class Search(val query: String) : GameVpnAction
    data class SelectGame(val game: GameApp) : GameVpnAction
    data object MeasureRoutes : GameVpnAction
    data class SelectNode(val node: EdgeNode) : GameVpnAction
    data object Connect : GameVpnAction
    data class PermissionResult(val granted: Boolean) : GameVpnAction
    data object Disconnect : GameVpnAction
    data object StartGame : GameVpnAction
    data object OpenDetails : GameVpnAction
    data object OpenDiagnostics : GameVpnAction
    data class SetAllowCellularHandover(val allowed: Boolean) : GameVpnAction
    data object ForceLocalRecovery : GameVpnAction
    data object Retry : GameVpnAction
}

sealed interface GameVpnEvent {
    data object NavigateBoostDetail : GameVpnEvent
    data object NavigateServerSelection : GameVpnEvent
    data object RequestVpnPermission : GameVpnEvent
    data object NavigateConnectionDetails : GameVpnEvent
    data object NavigateDiagnostics : GameVpnEvent
    data class LaunchGame(val packageName: String) : GameVpnEvent
    data class ShowMessage(val message: String) : GameVpnEvent
}
