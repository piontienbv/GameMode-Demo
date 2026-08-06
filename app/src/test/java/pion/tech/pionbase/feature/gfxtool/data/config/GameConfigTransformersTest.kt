package pion.tech.pionbase.feature.gfxtool.data.config

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pion.tech.pionbase.feature.gfxtool.data.config.codm.CodmConfigTransformer
import pion.tech.pionbase.feature.gfxtool.data.config.freefire.FreeFireConfigTransformer
import pion.tech.pionbase.feature.gfxtool.data.config.pubg.PubgConfigTransformer
import pion.tech.pionbase.feature.gfxtool.data.config.roblox.RobloxConfigTransformer
import pion.tech.pionbase.feature.gfxtool.domain.model.ConfigError
import pion.tech.pionbase.feature.gfxtool.domain.model.GameConfig
import pion.tech.pionbase.feature.gfxtool.domain.model.GfxResult
import pion.tech.pionbase.feature.gfxtool.domain.model.OptimizerSettings

class GameConfigTransformersTest {
    @Test
    fun `roblox updates allowlisted flags and preserves unknown values`() {
        val transformer =
            RobloxConfigTransformer(
                Moshi.Builder().add(KotlinJsonAdapterFactory()).build(),
            )
        val input =
            """
            {
              "UnrelatedFlag": "keep-me",
              "DFIntTaskSchedulerTargetFps": 60
            }
            """.trimIndent().toByteArray()

        val result =
            transformer.transform(
                input,
                GameConfig.Roblox(OptimizerSettings(fps = 120, renderDistance = 8)),
            )

        assertTrue(result is GfxResult.Success)
        val json = (result as GfxResult.Success).data.toString(Charsets.UTF_8)
        assertTrue(json.contains("\"UnrelatedFlag\": \"keep-me\""))
        assertTrue(json.contains("\"DFIntTaskSchedulerTargetFps\": 120"))
        assertTrue(json.contains("\"DFIntRenderDistance\": 8"))
    }

    @Test
    fun `roblox rejects malformed json`() {
        val transformer =
            RobloxConfigTransformer(
                Moshi.Builder().add(KotlinJsonAdapterFactory()).build(),
            )

        val result =
            transformer.transform(
                "{not-json".toByteArray(),
                GameConfig.Roblox(OptimizerSettings()),
            )

        assertEquals(ConfigError.CORRUPTED, (result as GfxResult.Failure).error)
    }

    @Test
    fun `free fire preserves comments and updates last duplicate key`() {
        val input =
            """
            ; user comment
            FrameRate=60
            FrameRate = 90
            UnknownKey=unchanged
            """.trimIndent().toByteArray()

        val result =
            FreeFireConfigTransformer().transform(
                input,
                GameConfig.FreeFire(
                    OptimizerSettings(
                        fps = 120,
                        shadowsEnabled = false,
                        resolutionScalePercent = 80,
                    ),
                ),
            )

        val output = (result as GfxResult.Success).data.toString(Charsets.UTF_8)
        assertTrue(output.contains("; user comment"))
        assertTrue(output.contains("UnknownKey=unchanged"))
        assertTrue(output.contains("FrameRate =120"))
        assertTrue(output.contains("Shadows=0"))
    }

    @Test
    fun `codm xml preserves unrelated element and updates graphics tags`() {
        val input =
            """
            <preferences>
              <AccountRegion>VN</AccountRegion>
              <FrameRate>60</FrameRate>
            </preferences>
            """.trimIndent().toByteArray()

        val result =
            CodmConfigTransformer().transform(
                input,
                GameConfig.CallOfDutyMobile(
                    OptimizerSettings(fps = 90, renderingQuality = 1, shadowsEnabled = false),
                ),
            )

        val output = (result as GfxResult.Success).data.toString(Charsets.UTF_8)
        assertTrue(output.contains("<AccountRegion>VN</AccountRegion>"))
        assertTrue(output.contains("<FrameRate>90</FrameRate>"))
        assertTrue(output.contains("<GraphicsQuality>1</GraphicsQuality>"))
        assertTrue(output.contains("<Shadows>0</Shadows>"))
    }

    @Test
    fun `pubg patches verified battle fps to 60 and preserves other bytes`() {
        val input = verifiedPubgFixture(battleFps = 6)

        val result =
            PubgConfigTransformer().transform(
                input,
                GameConfig.Pubg(OptimizerSettings(fps = 60)),
            )

        assertTrue(result is GfxResult.Success)
        val output = (result as GfxResult.Success).data
        assertEquals(5, battleFps(output))
        assertEquals(input.size, output.size)
        assertEquals(1, input.indices.count { input[it] != output[it] })
        assertTrue(input.copyOfRange(0, 4).contentEquals(output.copyOfRange(0, 4)))
    }

    @Test
    fun `pubg patches verified battle fps to 90`() {
        val result =
            PubgConfigTransformer().transform(
                verifiedPubgFixture(battleFps = 5),
                GameConfig.Pubg(OptimizerSettings(fps = 90)),
            )

        assertEquals(6, battleFps((result as GfxResult.Success).data))
    }

    @Test
    fun `pubg refuses unverified 120 fps enum`() {
        val result =
            PubgConfigTransformer().transform(
                verifiedPubgFixture(battleFps = 5),
                GameConfig.Pubg(OptimizerSettings(fps = 120)),
            )

        assertEquals(ConfigError.UNSUPPORTED_VERSION, (result as GfxResult.Failure).error)
    }

    @Test
    fun `pubg refuses malformed active sav header`() {
        val result =
            PubgConfigTransformer().transform(
                ByteArray(512),
                GameConfig.Pubg(OptimizerSettings(fps = 60)),
            )

        assertEquals(ConfigError.CORRUPTED, (result as GfxResult.Failure).error)
    }

    private fun verifiedPubgFixture(battleFps: Int): ByteArray {
        val prefix =
            ByteBuffer
                .allocate(256)
                .order(ByteOrder.LITTLE_ENDIAN)
                .put("GVAS".toByteArray())
                .putInt(2)
                .put("++UE4+Release-4.18\u0000".toByteArray())
                .array()
        return prefix +
            intProperty("BattleFPS", battleFps) +
            byteArrayOf(0x55, 0x66, 0x77)
    }

    private fun intProperty(
        name: String,
        value: Int,
    ): ByteArray {
        val nameBytes = fString(name)
        val typeBytes = fString("IntProperty")
        return ByteBuffer
            .allocate(nameBytes.size + typeBytes.size + Long.SIZE_BYTES + 1 + Int.SIZE_BYTES)
            .order(ByteOrder.LITTLE_ENDIAN)
            .put(nameBytes)
            .put(typeBytes)
            .putLong(Int.SIZE_BYTES.toLong())
            .put(0)
            .putInt(value)
            .array()
    }

    private fun fString(value: String): ByteArray {
        val bytes = value.toByteArray() + byteArrayOf(0)
        return ByteBuffer
            .allocate(Int.SIZE_BYTES + bytes.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(bytes.size)
            .put(bytes)
            .array()
    }

    private fun battleFps(bytes: ByteArray): Int {
        val propertyName = "BattleFPS\u0000".toByteArray()
        val nameOffset = bytes.indexOfSubsequence(propertyName)
        val typeOffset = nameOffset + propertyName.size + Int.SIZE_BYTES
        val valueOffset =
            typeOffset +
                "IntProperty\u0000".toByteArray().size +
                Long.SIZE_BYTES +
                1
        return ByteBuffer
            .wrap(bytes)
            .order(ByteOrder.LITTLE_ENDIAN)
            .getInt(valueOffset)
    }

    private fun ByteArray.indexOfSubsequence(sequence: ByteArray): Int {
        for (offset in 0..size - sequence.size) {
            if (sequence.indices.all { this[offset + it] == sequence[it] }) return offset
        }
        error("Sequence not found")
    }
}
