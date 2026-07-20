package pion.tech.pionbase.feature.gamebooster

sealed interface BoostIntent {
    data class StartBoost(val whitelist: List<String>) : BoostIntent
}

sealed interface BoostState {
    data object Idle : BoostState
    data object Boosting : BoostState
    data class Success(val freedRamMb: Long) : BoostState
}
