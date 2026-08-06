package pion.tech.pionbase.feature.gfxtool.domain.usecase

import pion.tech.pionbase.feature.gfxtool.domain.model.GameConfig

class GfxRiskPolicy {
    fun requiresAcknowledgement(config: GameConfig): Boolean =
        when (config) {
            is GameConfig.FreeFire -> config.settings.fps >= 120
            is GameConfig.Pubg -> config.settings.fps >= 120
            is GameConfig.CallOfDutyMobile -> config.settings.fps >= 120
            is GameConfig.Roblox -> false
        }
}
