package pion.tech.pionbase.feature.gfxtool.domain.model

enum class GameId(
    val packageName: String,
    val displayName: String,
) {
    PUBG_MOBILE("com.vng.pubgmobile", "PUBG Mobile VN"),
    FREE_FIRE("com.dts.freefireth", "Garena Free Fire"),
    CALL_OF_DUTY_MOBILE("com.vng.codmvn", "Call of Duty Mobile VN"),
    ROBLOX("com.roblox.client", "Roblox"),
}

enum class ConfigFormat {
    UNREAL_SAVE,
    INI,
    XML_OR_INI,
    JSON,
}

data class ConfigTarget(
    val gameId: GameId,
    val relativePath: String,
    val format: ConfigFormat,
) {
    init {
        require(relativePath.isNotBlank())
        require(!relativePath.startsWith('/'))
        require(!relativePath.startsWith('\\'))
        require(relativePath.split('/', '\\').none { it == ".." || it.isBlank() })
    }
}

object GameConfigCatalog {
    private val targets =
        mapOf(
            GameId.PUBG_MOBILE to
                ConfigTarget(
                    gameId = GameId.PUBG_MOBILE,
                    relativePath =
                        "files/UE4Game/ShadowTrackerExtra/ShadowTrackerExtra/Saved/SaveGames/Active.sav",
                    format = ConfigFormat.UNREAL_SAVE,
                ),
            GameId.FREE_FIRE to
                ConfigTarget(
                    gameId = GameId.FREE_FIRE,
                    relativePath = "files/config.ini",
                    format = ConfigFormat.INI,
                ),
            GameId.CALL_OF_DUTY_MOBILE to
                ConfigTarget(
                    gameId = GameId.CALL_OF_DUTY_MOBILE,
                    relativePath = "files/config.ini",
                    format = ConfigFormat.XML_OR_INI,
                ),
            GameId.ROBLOX to
                ConfigTarget(
                    gameId = GameId.ROBLOX,
                    relativePath = "files/ClientSettings/ClientAppSettings.json",
                    format = ConfigFormat.JSON,
                ),
        )

    fun targetFor(gameId: GameId): ConfigTarget = checkNotNull(targets[gameId])
}

data class OptimizerSettings(
    val fps: Int = 60,
    val shadowsEnabled: Boolean = true,
    val resolutionScalePercent: Int = 100,
    val renderingQuality: Int = 2,
    val renderDistance: Int = 5,
) {
    init {
        require(fps in setOf(60, 90, 120))
        require(resolutionScalePercent in 50..100)
        require(renderingQuality in 0..3)
        require(renderDistance in 1..10)
    }

    val riskFingerprint: String
        get() = "$fps:$shadowsEnabled:$resolutionScalePercent:$renderingQuality:$renderDistance"
}

sealed interface GameConfig {
    val settings: OptimizerSettings

    data class Pubg(override val settings: OptimizerSettings) : GameConfig

    data class FreeFire(override val settings: OptimizerSettings) : GameConfig

    data class CallOfDutyMobile(override val settings: OptimizerSettings) : GameConfig

    data class Roblox(override val settings: OptimizerSettings) : GameConfig
}

fun GameId.toConfig(settings: OptimizerSettings): GameConfig =
    when (this) {
        GameId.PUBG_MOBILE -> GameConfig.Pubg(settings)
        GameId.FREE_FIRE -> GameConfig.FreeFire(settings)
        GameId.CALL_OF_DUTY_MOBILE -> GameConfig.CallOfDutyMobile(settings)
        GameId.ROBLOX -> GameConfig.Roblox(settings)
    }

