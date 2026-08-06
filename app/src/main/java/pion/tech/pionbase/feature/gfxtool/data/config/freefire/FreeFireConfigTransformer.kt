package pion.tech.pionbase.feature.gfxtool.data.config.freefire

import pion.tech.pionbase.feature.gfxtool.data.config.IniDocument
import pion.tech.pionbase.feature.gfxtool.domain.model.ConfigError
import pion.tech.pionbase.feature.gfxtool.domain.model.GameConfig
import pion.tech.pionbase.feature.gfxtool.domain.model.GameId
import pion.tech.pionbase.feature.gfxtool.domain.model.GfxResult
import pion.tech.pionbase.feature.gfxtool.domain.parser.GameConfigTransformer
import javax.inject.Inject

class FreeFireConfigTransformer
    @Inject
    constructor() : GameConfigTransformer {
        override val gameId = GameId.FREE_FIRE

        override fun transform(
            original: ByteArray,
            config: GameConfig,
        ): GfxResult<ByteArray> {
            val settings =
                (config as? GameConfig.FreeFire)?.settings
                    ?: return GfxResult.Failure(ConfigError.INVALID_VALUE)
            val document =
                IniDocument.parse(original)
                    ?: return GfxResult.Failure(ConfigError.CORRUPTED)
            document.put("FrameRate", settings.fps.toString())
            document.put("ResolutionScale", settings.resolutionScalePercent.toString())
            document.put("Shadows", if (settings.shadowsEnabled) "1" else "0")
            document.put("RenderingQuality", settings.renderingQuality.toString())
            return GfxResult.Success(document.encode())
        }
    }

