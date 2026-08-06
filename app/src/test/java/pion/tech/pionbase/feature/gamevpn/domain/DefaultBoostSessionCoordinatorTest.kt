package pion.tech.pionbase.feature.gamevpn.domain

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import pion.tech.pionbase.feature.gamevpn.model.BoostSession
import pion.tech.pionbase.feature.gamevpn.model.BoostState
import pion.tech.pionbase.feature.gamevpn.model.CreateSessionRequest
import pion.tech.pionbase.feature.gamevpn.model.EdgeNode
import pion.tech.pionbase.feature.gamevpn.model.FailureReason
import pion.tech.pionbase.feature.gamevpn.model.GameApp
import pion.tech.pionbase.feature.gamevpn.model.NetworkMetrics
import pion.tech.pionbase.feature.gamevpn.model.HandoverAttempt
import pion.tech.pionbase.feature.gamevpn.model.PhysicalNetwork
import pion.tech.pionbase.feature.gamevpn.model.ProbeProtocol
import pion.tech.pionbase.feature.gamevpn.model.ProbeTarget
import pion.tech.pionbase.feature.gamevpn.model.SessionStatus
import pion.tech.pionbase.feature.gamevpn.model.TunnelState
import pion.tech.pionbase.feature.gamevpn.model.TunnelStatistics
import pion.tech.pionbase.feature.gamevpn.model.WireGuardSessionConfig
import java.util.Base64

class DefaultBoostSessionCoordinatorTest {
    @Test fun `happy flow reaches connected after permission and measurements`() = runTest {
        val fixture = Fixture()
        fixture.coordinator.measureAndRecommend(fixture.game)
        fixture.coordinator.connect(fixture.game, fixture.node)
        assertEquals(BoostState.RequestingVpnPermission(fixture.node), fixture.coordinator.state.value)
        fixture.coordinator.onPermissionResult(true)
        assert(fixture.coordinator.state.value is BoostState.Connected)
    }

    @Test fun `permission denial fails without creating a session`() = runTest {
        val fixture = Fixture()
        fixture.coordinator.measureAndRecommend(fixture.game)
        fixture.coordinator.connect(fixture.game, fixture.node)
        fixture.coordinator.onPermissionResult(false)
        assertEquals(BoostState.Failed(FailureReason.PERMISSION_DENIED), fixture.coordinator.state.value)
        assertEquals(0, fixture.sessionProvider.created)
    }

    @Test fun `expired backend session is rejected`() = runTest {
        val fixture = Fixture(expired = true)
        fixture.coordinator.measureAndRecommend(fixture.game)
        fixture.coordinator.connect(fixture.game, fixture.node)
        fixture.coordinator.onPermissionResult(true)
        assertEquals(BoostState.Failed(FailureReason.INVALID_CONFIGURATION), fixture.coordinator.state.value)
        assertEquals(listOf("id"), fixture.sessionProvider.revoked)
    }

    @Test fun `handshake failure revokes created backend session`() = runTest {
        val fixture = Fixture(connectTunnel = false)
        fixture.coordinator.measureAndRecommend(fixture.game)
        fixture.coordinator.connect(fixture.game, fixture.node)
        fixture.coordinator.onPermissionResult(true)
        assertEquals(BoostState.Failed(FailureReason.HANDSHAKE_TIMEOUT), fixture.coordinator.state.value)
        assertEquals(listOf("id"), fixture.sessionProvider.revoked)
    }

    @Test fun `probe cancellation propagates`() = runTest {
        val fixture = Fixture(cancelProbe = true)
        try {
            fixture.coordinator.measureAndRecommend(fixture.game)
            fail("Expected CancellationException")
        } catch (_: CancellationException) {
            Unit
        }
    }

    private class Fixture(
        expired: Boolean = false,
        cancelProbe: Boolean = false,
        connectTunnel: Boolean = true,
    ) {
        val game = GameApp("game", "Game", "com.game", true)
        val target = ProbeTarget("sg", ProbeProtocol.UDP, "127.0.0.1", 7)
        val node = EdgeNode("sg", "Singapore", "Singapore", "SG", "127.0.0.1", 51820, listOf(target), .2)
        val repository = FakeRepository(game, node)
        val sessionProvider = FakeSessionProvider(expired)
        val tunnel = FakeTunnel(connectTunnel)
        val probe = object : NetworkProbe {
            override suspend fun measure(target: ProbeTarget, configuration: ProbeConfiguration): NetworkMetrics {
                if (cancelProbe) throw CancellationException("cancel")
                return NetworkMetrics("sg", 10, 10, 40.0, 2.0, 0.0, "wifi", 1)
            }
        }
        val coordinator = DefaultBoostSessionCoordinator(repository, sessionProvider, probe, tunnel, FakeKeys())
    }

    private class FakeRepository(private val game: GameApp, private val node: EdgeNode) : GameVpnRepository {
        override suspend fun getGames() = listOf(game)
        override suspend fun getNodes() = listOf(node)
        override suspend fun reportProbe(measurements: List<NetworkMetrics>) = Unit
        override suspend fun saveSession(session: BoostSession) = Unit
        override suspend fun getSessionHistory() = emptyList<BoostSession>()
        override suspend fun savePendingRevoke(sessionId: String) = Unit
        override suspend fun consumePendingRevokes() = emptyList<String>()
    }

    private class FakeSessionProvider(private val expired: Boolean) : TunnelSessionProvider {
        var created = 0
        val revoked = mutableListOf<String>()
        override suspend fun createSession(request: CreateSessionRequest): WireGuardSessionConfig {
            created++
            return WireGuardSessionConfig(
                "id", Base64.getEncoder().encodeToString(ByteArray(32)), "vpn.example.com", 51820,
                listOf("10.0.0.2/32"), listOf("0.0.0.0/0"), listOf("1.1.1.1"), request.gamePackageName,
                if (expired) 1 else System.currentTimeMillis() + 60_000,
            )
        }
        override suspend fun status(sessionId: String) = SessionStatus(true, Long.MAX_VALUE)
        override suspend fun revoke(sessionId: String) { revoked += sessionId }
    }

    private class FakeTunnel(private val connectTunnel: Boolean) : TunnelController {
        private val mutableState = MutableStateFlow<TunnelState>(TunnelState.Disconnected)
        override val state = mutableState.asStateFlow()
        override val statistics = MutableStateFlow(TunnelStatistics()).asStateFlow()
        override val physicalNetwork = MutableStateFlow<PhysicalNetwork?>(null).asStateFlow()
        override val handoverDiagnostics =
            MutableStateFlow<List<HandoverAttempt>>(emptyList()).asStateFlow()
        override suspend fun connect(
            config: WireGuardSessionConfig,
            recoveryTarget: ProbeTarget,
            diagnosticsEnabled: Boolean,
        ) {
            mutableState.value = if (connectTunnel) {
                TunnelState.Connected(config.sessionId, 2)
            } else {
                TunnelState.Failed(FailureReason.HANDSHAKE_TIMEOUT)
            }
        }
        override suspend fun onPhysicalNetworkChanged(
            previous: PhysicalNetwork?,
            current: PhysicalNetwork?,
            allowCellularHandover: Boolean,
        ) = Unit
        override suspend fun onNoNetworkTimeout() = Unit
        override suspend fun forceLocalRecovery() = Unit
        override suspend fun disconnect() { mutableState.value = TunnelState.Disconnected }
    }

    private class FakeKeys : TunnelKeyExchange {
        override fun createPublicKey(): String = Base64.getEncoder().encodeToString(ByteArray(32))
        override fun clear() = Unit
    }
}
