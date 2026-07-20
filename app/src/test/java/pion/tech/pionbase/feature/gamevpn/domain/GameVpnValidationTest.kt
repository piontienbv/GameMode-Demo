package pion.tech.pionbase.feature.gamevpn.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pion.tech.pionbase.feature.gamevpn.model.WireGuardSessionConfig
import java.util.Base64

class GameVpnValidationTest {
    private val valid = WireGuardSessionConfig(
        "session", Base64.getEncoder().encodeToString(ByteArray(32)), "vpn.example.com", 51820,
        listOf("10.0.0.2/32"), listOf("0.0.0.0/0", "::/0"), listOf("1.1.1.1"), "com.game", 2_000,
    )

    @Test fun `accepts complete unexpired config`() = assertTrue(GameVpnConfigValidator.validate(valid, 1_000))
    @Test fun `rejects expired config`() = assertFalse(GameVpnConfigValidator.validate(valid.copy(expiresAtEpochMs = 999), 1_000))
    @Test fun `rejects malformed key`() = assertFalse(GameVpnConfigValidator.validate(valid.copy(serverPublicKey = "secret"), 1_000))
    @Test fun `byte rate handles deltas and reset`() {
        assertEquals(8_000, ByteRateCalculator.bitsPerSecond(1_000, 2_000, 1_000))
        assertEquals(0, ByteRateCalculator.bitsPerSecond(2_000, 1_000, 1_000))
    }
}
