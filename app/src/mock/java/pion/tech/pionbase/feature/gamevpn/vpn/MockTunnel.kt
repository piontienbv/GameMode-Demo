package pion.tech.pionbase.feature.gamevpn.vpn

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import pion.tech.pionbase.feature.gamevpn.data.MockScenario
import pion.tech.pionbase.feature.gamevpn.data.MockScenarioRegistry
import pion.tech.pionbase.feature.gamevpn.domain.TunnelController
import pion.tech.pionbase.feature.gamevpn.domain.TunnelKeyExchange
import pion.tech.pionbase.feature.gamevpn.model.TunnelState
import pion.tech.pionbase.feature.gamevpn.model.TunnelStatistics
import pion.tech.pionbase.feature.gamevpn.model.WireGuardSessionConfig
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MockTunnelController @Inject constructor(
    private val scenarios: MockScenarioRegistry,
) : TunnelController {
    private val _state = MutableStateFlow<TunnelState>(TunnelState.Disconnected)
    override val state = _state.asStateFlow()
    private val _statistics = MutableStateFlow(TunnelStatistics())
    override val statistics = _statistics.asStateFlow()

    override suspend fun connect(config: WireGuardSessionConfig, diagnosticsEnabled: Boolean) {
        _state.update { TunnelState.Connecting }
        delay(250)
        if (scenarios.scenario == MockScenario.HANDSHAKE_TIMEOUT) return
        val now = System.currentTimeMillis()
        _statistics.update { TunnelStatistics(4096, 2048, 64_000, 24_000, now, now) }
        _state.update { TunnelState.Connected(config.sessionId, now) }
    }

    override suspend fun disconnect() {
        _state.update { TunnelState.Disconnecting }
        delay(80)
        _statistics.update { TunnelStatistics() }
        _state.update { TunnelState.Disconnected }
    }
}

@Singleton
class MockTunnelKeyExchange @Inject constructor() : TunnelKeyExchange {
    override fun createPublicKey(): String = Base64.getEncoder().encodeToString(ByteArray(32) { 3 })
    override fun clear() = Unit
}
