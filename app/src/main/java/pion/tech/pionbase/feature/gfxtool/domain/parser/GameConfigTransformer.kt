package pion.tech.pionbase.feature.gfxtool.domain.parser

import pion.tech.pionbase.feature.gfxtool.domain.model.ConfigError
import pion.tech.pionbase.feature.gfxtool.domain.model.GameConfig
import pion.tech.pionbase.feature.gfxtool.domain.model.GameId
import pion.tech.pionbase.feature.gfxtool.domain.model.GfxResult

interface GameConfigTransformer {
    val gameId: GameId

    fun transform(
        original: ByteArray,
        config: GameConfig,
    ): GfxResult<ByteArray>
}

class GameConfigManager(
    transformers: Set<GameConfigTransformer>,
) {
    private val transformersByGame = transformers.associateBy(GameConfigTransformer::gameId)

    fun transform(
        gameId: GameId,
        original: ByteArray,
        config: GameConfig,
    ): GfxResult<ByteArray> {
        val transformer =
            transformersByGame[gameId]
                ?: return GfxResult.Failure(ConfigError.UNSUPPORTED_FORMAT)
        return transformer.transform(original, config)
    }
}

