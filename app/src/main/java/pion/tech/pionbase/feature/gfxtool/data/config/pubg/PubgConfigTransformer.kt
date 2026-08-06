package pion.tech.pionbase.feature.gfxtool.data.config.pubg

import java.nio.ByteBuffer
import java.nio.ByteOrder
import pion.tech.pionbase.feature.gfxtool.domain.model.ConfigError
import pion.tech.pionbase.feature.gfxtool.domain.model.GameConfig
import pion.tech.pionbase.feature.gfxtool.domain.model.GameId
import pion.tech.pionbase.feature.gfxtool.domain.model.GfxResult
import pion.tech.pionbase.feature.gfxtool.domain.parser.GameConfigTransformer
import javax.inject.Inject

/**
 * Patches the verified PUBG Mobile VNG UE4.18 GVAS layout in place.
 *
 * Unknown layouts and unverified FPS enum values are deliberately rejected so
 * a game update cannot turn this into a blind byte replacement.
 */
class PubgConfigTransformer
    @Inject
    constructor() : GameConfigTransformer {
        override val gameId = GameId.PUBG_MOBILE

        override fun transform(
            original: ByteArray,
            config: GameConfig,
        ): GfxResult<ByteArray> {
            if (original.isEmpty()) {
                return GfxResult.Failure(ConfigError.EMPTY_FILE)
            }
            if (config !is GameConfig.Pubg) {
                return GfxResult.Failure(ConfigError.UNSUPPORTED_FORMAT)
            }
            if (!hasVerifiedHeader(original)) {
                return GfxResult.Failure(ConfigError.CORRUPTED)
            }

            val battleFpsValue =
                when (config.settings.fps) {
                    60 -> BATTLE_FPS_60
                    90 -> BATTLE_FPS_90
                    else -> return GfxResult.Failure(ConfigError.UNSUPPORTED_VERSION)
                }
            val valueOffsets = findIntPropertyValueOffsets(original, BATTLE_FPS_PROPERTY)
            if (valueOffsets.size != 1) {
                return GfxResult.Failure(ConfigError.UNSUPPORTED_VERSION)
            }

            val output = original.copyOf()
            ByteBuffer
                .wrap(output)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putInt(valueOffsets.single(), battleFpsValue)

            val verifiedOffsets = findIntPropertyValueOffsets(output, BATTLE_FPS_PROPERTY)
            val writtenValue =
                verifiedOffsets
                    .singleOrNull()
                    ?.let { offset ->
                        ByteBuffer
                            .wrap(output)
                            .order(ByteOrder.LITTLE_ENDIAN)
                            .getInt(offset)
                    }
            return if (writtenValue == battleFpsValue) {
                GfxResult.Success(output)
            } else {
                GfxResult.Failure(ConfigError.VERIFICATION_FAILED)
            }
        }

        private fun hasVerifiedHeader(bytes: ByteArray): Boolean {
            if (bytes.size < MINIMUM_VERIFIED_SIZE) return false
            if (!bytes.startsWith(GVAS_MAGIC)) return false
            val saveVersion =
                ByteBuffer
                    .wrap(bytes)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .getInt(GVAS_VERSION_OFFSET)
            return saveVersion == VERIFIED_GVAS_VERSION &&
                bytes.containsSequence(VERIFIED_ENGINE_VERSION)
        }

        private fun findIntPropertyValueOffsets(
            bytes: ByteArray,
            propertyName: String,
        ): List<Int> {
            val marker = intPropertyMarker(propertyName)
            val offsets = mutableListOf<Int>()
            for (index in 0..bytes.size - marker.size - Int.SIZE_BYTES) {
                if (bytes.matchesAt(index, marker)) {
                    offsets += index + marker.size
                }
            }
            return offsets
        }

        private fun intPropertyMarker(propertyName: String): ByteArray {
            val name = propertyName.toFStringBytes()
            val type = INT_PROPERTY_TYPE.toFStringBytes()
            return ByteBuffer
                .allocate(name.size + type.size + Long.SIZE_BYTES + 1)
                .order(ByteOrder.LITTLE_ENDIAN)
                .put(name)
                .put(type)
                .putLong(Int.SIZE_BYTES.toLong())
                .put(0)
                .array()
        }

        private fun String.toFStringBytes(): ByteArray {
            val value = toByteArray(Charsets.US_ASCII) + byteArrayOf(0)
            return ByteBuffer
                .allocate(Int.SIZE_BYTES + value.size)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putInt(value.size)
                .put(value)
                .array()
        }

        private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
            size >= prefix.size && matchesAt(0, prefix)

        private fun ByteArray.containsSequence(sequence: ByteArray): Boolean {
            if (sequence.isEmpty()) return true
            if (size < sequence.size) return false
            return (0..size - sequence.size).any { matchesAt(it, sequence) }
        }

        private fun ByteArray.matchesAt(
            offset: Int,
            expected: ByteArray,
        ): Boolean {
            if (offset < 0 || offset + expected.size > size) return false
            return expected.indices.all { index -> this[offset + index] == expected[index] }
        }

        private companion object {
            const val BATTLE_FPS_PROPERTY = "BattleFPS"
            const val INT_PROPERTY_TYPE = "IntProperty"
            const val BATTLE_FPS_60 = 5
            const val BATTLE_FPS_90 = 6
            const val GVAS_VERSION_OFFSET = 4
            const val VERIFIED_GVAS_VERSION = 2
            const val MINIMUM_VERIFIED_SIZE = 256

            val GVAS_MAGIC = "GVAS".toByteArray(Charsets.US_ASCII)
            val VERIFIED_ENGINE_VERSION =
                "++UE4+Release-4.18\u0000".toByteArray(Charsets.US_ASCII)
        }
    }
