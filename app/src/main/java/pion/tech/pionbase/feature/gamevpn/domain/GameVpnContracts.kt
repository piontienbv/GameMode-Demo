package pion.tech.pionbase.feature.gamevpn.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import pion.tech.pionbase.feature.gamevpn.model.BoostSession
import pion.tech.pionbase.feature.gamevpn.model.BoostState
import pion.tech.pionbase.feature.gamevpn.model.CreateSessionRequest
import pion.tech.pionbase.feature.gamevpn.model.EdgeNode
import pion.tech.pionbase.feature.gamevpn.model.GameApp
import pion.tech.pionbase.feature.gamevpn.model.HandoverAttempt
import pion.tech.pionbase.feature.gamevpn.model.NetworkMetrics
import pion.tech.pionbase.feature.gamevpn.model.PhysicalNetwork
import pion.tech.pionbase.feature.gamevpn.model.PhysicalNetworkState
import pion.tech.pionbase.feature.gamevpn.model.ProbeTarget
import pion.tech.pionbase.feature.gamevpn.model.RouteRecommendation
import pion.tech.pionbase.feature.gamevpn.model.SessionStatus
import pion.tech.pionbase.feature.gamevpn.model.TunnelState
import pion.tech.pionbase.feature.gamevpn.model.TunnelStatistics
import pion.tech.pionbase.feature.gamevpn.model.WireGuardSessionConfig

interface GameVpnRepository {
    suspend fun getGames(): List<GameApp>
    suspend fun getNodes(): List<EdgeNode>
    suspend fun reportProbe(measurements: List<NetworkMetrics>)
    suspend fun saveSession(session: BoostSession)
    suspend fun getSessionHistory(): List<BoostSession>
    suspend fun savePendingRevoke(sessionId: String)
    suspend fun consumePendingRevokes(): List<String>
}

interface TunnelSessionProvider {
    suspend fun createSession(request: CreateSessionRequest): WireGuardSessionConfig
    suspend fun status(sessionId: String): SessionStatus
    suspend fun revoke(sessionId: String)
}

data class ProbeConfiguration(
    val warmupCount: Int = 2,
    val sampleCount: Int = 10,
    val timeoutMs: Long = 1_000,
)

interface NetworkProbe {
    suspend fun measure(
        target: ProbeTarget,
        configuration: ProbeConfiguration = ProbeConfiguration(),
    ): NetworkMetrics
}

interface TunnelController {
    val state: StateFlow<TunnelState>
    val statistics: Flow<TunnelStatistics>
    val physicalNetwork: StateFlow<PhysicalNetwork?>
    val handoverDiagnostics: StateFlow<List<HandoverAttempt>>
    suspend fun connect(
        config: WireGuardSessionConfig,
        recoveryTarget: ProbeTarget,
        diagnosticsEnabled: Boolean = true,
    )
    suspend fun onPhysicalNetworkChanged(
        previous: PhysicalNetwork?,
        current: PhysicalNetwork?,
        allowCellularHandover: Boolean,
    )
    suspend fun onNoNetworkTimeout()
    suspend fun forceLocalRecovery()
    suspend fun disconnect()
}

interface PhysicalNetworkMonitor {
    val states: Flow<PhysicalNetworkState>
}

interface GameVpnPreferences {
    val allowCellularHandover: Flow<Boolean>
    suspend fun setAllowCellularHandover(allowed: Boolean)
}

interface TunnelKeyExchange {
    /** Creates an ephemeral key pair and returns only the public key. */
    fun createPublicKey(): String
    fun clear()
}

interface BoostSessionCoordinator {
    val state: StateFlow<BoostState>
    suspend fun measureAndRecommend(game: GameApp): RouteRecommendation
    suspend fun connect(game: GameApp, node: EdgeNode)
    suspend fun onPermissionResult(granted: Boolean)
    suspend fun disconnect()
    suspend fun observeTunnelState()
}
