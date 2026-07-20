package pion.tech.pionbase.feature.gamebooster

data class GameBoosterState(
    val isGameModeActive: Boolean = false,
    val isDndEnabled: Boolean = false,
    val isCallBlockingEnabled: Boolean = false,
    val isDndAccessGranted: Boolean = false,
    val isCallScreeningRoleHeld: Boolean = false,
    val isLoading: Boolean = true,
)

sealed interface GameBoosterIntent {
    data class SetGameMode(val enabled: Boolean) : GameBoosterIntent
    data class SetDnd(val enabled: Boolean) : GameBoosterIntent
    data class SetCallBlocking(val enabled: Boolean) : GameBoosterIntent
    data object RefreshPermissions : GameBoosterIntent
}

sealed interface GameBoosterEvent {
    data object RequestDndAccess : GameBoosterEvent
    data object RequestCallScreeningRole : GameBoosterEvent
    data class ShowMessage(val messageRes: Int) : GameBoosterEvent
}
