package pion.tech.pionbase.feature.gfxtool.data.config.roblox

import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import pion.tech.pionbase.feature.gfxtool.domain.model.ConfigError
import pion.tech.pionbase.feature.gfxtool.domain.model.GameConfig
import pion.tech.pionbase.feature.gfxtool.domain.model.GameId
import pion.tech.pionbase.feature.gfxtool.domain.model.GfxResult
import pion.tech.pionbase.feature.gfxtool.domain.parser.GameConfigTransformer
import javax.inject.Inject

class RobloxConfigTransformer
    @Inject
    constructor(
        moshi: Moshi,
    ) : GameConfigTransformer {
        override val gameId = GameId.ROBLOX

        private val adapter: JsonAdapter<Map<String, Any?>> =
            moshi.adapter(
                Types.newParameterizedType(
                    Map::class.java,
                    String::class.java,
                    Any::class.java,
                ),
            )

        override fun transform(
            original: ByteArray,
            config: GameConfig,
        ): GfxResult<ByteArray> {
            val settings =
                (config as? GameConfig.Roblox)?.settings
                    ?: return GfxResult.Failure(ConfigError.INVALID_VALUE)
            val parsed =
                try {
                    adapter.fromJson(original.toString(Charsets.UTF_8))
                } catch (_: Exception) {
                    null
                } ?: return GfxResult.Failure(ConfigError.CORRUPTED)

            val updated =
                LinkedHashMap(parsed).apply {
                    this["DFIntTaskSchedulerTargetFps"] = settings.fps
                    this["DFIntDebugFRMQualityLevelOverride"] = settings.renderingQuality
                    this["DFIntRenderDistance"] = settings.renderDistance
                }
            return try {
                val json = adapter.indent("  ").toJson(updated)
                if (adapter.fromJson(json) == null) {
                    GfxResult.Failure(ConfigError.VERIFICATION_FAILED)
                } else {
                    GfxResult.Success(json.toByteArray(Charsets.UTF_8))
                }
            } catch (_: Exception) {
                GfxResult.Failure(ConfigError.SERIALIZATION_FAILED)
            }
        }
    }
