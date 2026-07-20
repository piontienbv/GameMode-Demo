package pion.tech.pionbase.feature.gamebooster.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pion.tech.pionbase.feature.gamebooster.data.GameModeSettings

class CallScreeningPolicyTest {
    @Test
    fun `rejects incoming call when game mode and call blocking are enabled`() {
        val settings =
            GameModeSettings(
                isGameModeActive = true,
                isCallBlockingEnabled = true,
            )

        assertTrue(shouldRejectIncomingCall(settings, isIncoming = true))
    }

    @Test
    fun `allows call when game mode is disabled`() {
        val settings = GameModeSettings(isCallBlockingEnabled = true)

        assertFalse(shouldRejectIncomingCall(settings, isIncoming = true))
    }

    @Test
    fun `allows call when call blocking is disabled`() {
        val settings = GameModeSettings(isGameModeActive = true)

        assertFalse(shouldRejectIncomingCall(settings, isIncoming = true))
    }

    @Test
    fun `allows outgoing call and missing settings`() {
        val settings =
            GameModeSettings(
                isGameModeActive = true,
                isCallBlockingEnabled = true,
            )

        assertFalse(shouldRejectIncomingCall(settings, isIncoming = false))
        assertFalse(shouldRejectIncomingCall(settings = null, isIncoming = true))
    }
}
