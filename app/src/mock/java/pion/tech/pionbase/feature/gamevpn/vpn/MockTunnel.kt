package pion.tech.pionbase.feature.gamevpn.vpn

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import pion.tech.pionbase.feature.gamevpn.data.MockScenario
import pion.tech.pionbase.feature.gamevpn.data.MockScenarioRegistry
import pion.tech.pionbase.feature.gamevpn.domain.TunnelController
import pion.tech.pionbase.feature.gamevpn.domain.TunnelKeyExchange
import pion.tech.pionbase.feature.gamevpn.model.FailureReason
import pion.tech.pionbase.feature.gamevpn.model.HandoverAttempt
import pion.tech.pionbase.feature.gamevpn.model.HandoverOutcome
import pion.tech.pionbase.feature.gamevpn.model.NetworkTransport
import pion.tech.pionbase.feature.gamevpn.model.PhysicalNetwork
import pion.tech.pionbase.feature.gamevpn.model.ProbeTarget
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
    private val _physicalNetwork = MutableStateFlow<PhysicalNetwork?>(null)
    override val physicalNetwork = _physicalNetwork.asStateFlow()
    private val _handoverDiagnostics = MutableStateFlow<List<HandoverAttempt>>(emptyList())
    override val handoverDiagnostics = _handoverDiagnostics.asStateFlow()
    private var sessionId: String? = null
    private var connectedAt: Long? = null

    override suspend fun connect(
        config: WireGuardSessionConfig,
        recoveryTarget: ProbeTarget,
        diagnosticsEnabled: Boolean,
    ) {
        _state.update { TunnelState.Connecting }
        delay(250)
        if (scenarios.scenario == MockScenario.HANDSHAKE_TIMEOUT) return
        val now = System.currentTimeMillis()
        sessionId = config.sessionId
        connectedAt = now
        _statistics.update { TunnelStatistics(4096, 2048, 64_000, 24_000, now, now) }
        _state.update { TunnelState.Connected(config.sessionId, now) }
    }

    override suspend fun onPhysicalNetworkChanged(
        previous: PhysicalNetwork?,
        current: PhysicalNetwork?,
        allowCellularHandover: Boolean,
    ) {
        _physicalNetwork.update { current }
        val id = sessionId ?: return
        if (previous?.id == current?.id) return
        val started = System.currentTimeMillis()
        _handoverDiagnostics.update {
            (it + HandoverAttempt(
                from = previous?.transport,
                to = current?.transport,
                startedAtEpochMs = started,
            )).takeLast(20)
        }
        if (current == null) {
            _state.update {
                TunnelState.Reconnecting(id, previous?.transport, null)
            }
            return
        }
        if (previous?.transport == NetworkTransport.WIFI &&
            current.transport == NetworkTransport.CELLULAR &&
            !allowCellularHandover
        ) {
            completeLatest(HandoverOutcome.MOBILE_DATA_BLOCKED)
            _state.update { TunnelState.Failed(FailureReason.MOBILE_DATA_NOT_ALLOWED) }
            return
        }
        _state.update {
            TunnelState.Reconnecting(id, previous?.transport, current.transport)
        }
        delay(250)
        completeLatest(HandoverOutcome.RECOVERED)
        _state.update { TunnelState.Connected(id, connectedAt ?: started) }
    }

    override suspend fun onNoNetworkTimeout() {
        if (_state.value is TunnelState.Reconnecting && physicalNetwork.value == null) {
            completeLatest(HandoverOutcome.NO_INTERNET)
            _state.update { TunnelState.Failed(FailureReason.NO_INTERNET) }
        }
    }

    override suspend fun forceLocalRecovery() {
        val network = physicalNetwork.value ?: return
        onPhysicalNetworkChanged(network, network.copy(id = "${network.id}-recovered"), true)
    }

    override suspend fun disconnect() {
        _state.update { TunnelState.Disconnecting }
        delay(80)
        _statistics.update { TunnelStatistics() }
        sessionId = null
        connectedAt = null
        _state.update { TunnelState.Disconnected }
    }

    private fun completeLatest(outcome: HandoverOutcome) {
        _handoverDiagnostics.update { current ->
            if (current.isEmpty()) current else current.dropLast(1) + current.last().copy(
                completedAtEpochMs = System.currentTimeMillis(),
                outcome = outcome,
            )
        }
    }
}

@Singleton
class MockTunnelKeyExchange @Inject constructor() : TunnelKeyExchange {
    override fun createPublicKey(): String = Base64.getEncoder().encodeToString(ByteArray(32) { 3 })
    override fun clear() = Unit
}
