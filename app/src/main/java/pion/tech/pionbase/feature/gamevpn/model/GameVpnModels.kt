package pion.tech.pionbase.feature.gamevpn.model

import java.time.Instant

data class GameApp(
    val id: String,
    val displayName: String,
    val packageName: String,
    val installed: Boolean,
    val selected: Boolean = false,
    val boosting: Boolean = false,
)

enum class NodeAvailability { AVAILABLE, MAINTENANCE, FULL }

data class EdgeNode(
    val id: String,
    val displayName: String,
    val city: String,
    val countryCode: String,
    val host: String,
    val port: Int,
    val probeTargets: List<ProbeTarget>,
    val loadRatio: Double,
    val availability: NodeAvailability = NodeAvailability.AVAILABLE,
)

enum class ProbeProtocol { UDP, HTTPS }

data class ProbeTarget(
    val id: String,
    val protocol: ProbeProtocol,
    val host: String,
    val port: Int,
    val path: String? = null,
)

data class NetworkMetrics(
    val targetId: String,
    val totalSamples: Int,
    val successfulSamples: Int,
    val medianRttMs: Double?,
    val jitterMs: Double?,
    val lossRatio: Double,
    val underlyingNetworkId: String,
    val measuredAtEpochMs: Long,
    val tunnelStable: Boolean = true,
) {
    val isValid: Boolean
        get() = totalSamples > 0 && successfulSamples in 0..totalSamples &&
                lossRatio in 0.0..1.0 && (successfulSamples == 0 || medianRttMs != null)
}

data class NodeMeasurement(
    val node: EdgeNode,
    val metrics: NetworkMetrics,
    val score: Double,
    val eligible: Boolean,
    val failureReason: FailureReason? = null,
)

data class RouteRecommendation(
    val recommended: NodeMeasurement?,
    val measurements: List<NodeMeasurement>,
)

/** Private keys are deliberately absent. They live only inside the foreground service. */
data class WireGuardSessionConfig(
    val sessionId: String,
    val serverPublicKey: String,
    val endpointHost: String,
    val endpointPort: Int,
    val clientAddresses: List<String>,
    val allowedIps: List<String>,
    val dnsServers: List<String>,
    val gamePackageName: String,
    val expiresAtEpochMs: Long,
    val persistentKeepaliveSeconds: Int = 25,
)

sealed interface TunnelState {
    data object Disconnected : TunnelState
    data object Preparing : TunnelState
    data object Connecting : TunnelState
    data class Connected(val sessionId: String, val connectedAtEpochMs: Long) : TunnelState
    data class Reconnecting(
        val sessionId: String,
        val from: NetworkTransport? = null,
        val to: NetworkTransport? = null,
        val attempt: Int = 1,
    ) : TunnelState

    data object Disconnecting : TunnelState
    data class Failed(val reason: FailureReason) : TunnelState
}

enum class NetworkTransport { WIFI, CELLULAR, ETHERNET }

data class PhysicalNetwork(
    val id: String,
    val transport: NetworkTransport,
    val validated: Boolean,
    val metered: Boolean,
)

data class PhysicalNetworkState(
    val active: PhysicalNetwork? = null,
    val available: List<PhysicalNetwork> = emptyList(),
    val changedAtEpochMs: Long = 0,
)

enum class HandoverStage { PASSIVE, LOCAL_RESTART }

enum class HandoverOutcome {
    STARTED,
    RECOVERED,
    MOBILE_DATA_BLOCKED,
    NO_INTERNET,
    SESSION_EXPIRED,
    FAILED,
}

data class HandoverAttempt(
    val from: NetworkTransport?,
    val to: NetworkTransport?,
    val startedAtEpochMs: Long,
    val completedAtEpochMs: Long? = null,
    val stage: HandoverStage = HandoverStage.PASSIVE,
    val outcome: HandoverOutcome = HandoverOutcome.STARTED,
    val restartAttempted: Boolean = false,
) {
    val durationMs: Long?
        get() = completedAtEpochMs?.minus(startedAtEpochMs)
}

data class TunnelStatistics(
    val receivedBytes: Long = 0,
    val transmittedBytes: Long = 0,
    val downloadBitsPerSecond: Long = 0,
    val uploadBitsPerSecond: Long = 0,
    val latestHandshakeEpochMs: Long? = null,
    val sampledAtEpochMs: Long = 0,
)

data class BoostSession(
    val id: String,
    val game: GameApp,
    val node: EdgeNode,
    val startedAtEpochMs: Long,
    val endedAtEpochMs: Long? = null,
    val before: NetworkMetrics? = null,
    val after: NetworkMetrics? = null,
    val verdict: NetworkVerdict? = null,
    val pendingRevoke: Boolean = false,
)

data class ComparisonResult(
    val verdict: NetworkVerdict,
    val before: NetworkMetrics,
    val after: NetworkMetrics,
    val rttChangePercent: Double?,
    val jitterChangePercent: Double?,
    val lossChangePercentagePoints: Double,
)

enum class NetworkVerdict { IMPROVED, SLIGHTLY_IMPROVED, SIMILAR, WORSE, INCONCLUSIVE }

enum class FailureReason {
    NO_INTERNET,
    NODE_UNREACHABLE,
    PERMISSION_DENIED,
    HANDSHAKE_TIMEOUT,
    SESSION_EXPIRED,
    MOBILE_DATA_NOT_ALLOWED,
    GAME_NOT_INSTALLED,
    INVALID_CONFIGURATION,
    NETWORK_CHANGED,
    BACKEND_ERROR,
    CANCELLED,
    UNKNOWN,
}

sealed interface BoostState {
    data object Idle : BoostState
    data object MeasuringDirect : BoostState
    data object SelectingServer : BoostState
    data class RequestingVpnPermission(val node: EdgeNode) : BoostState
    data object CreatingSession : BoostState
    data object Connecting : BoostState
    data object WaitingForHandshake : BoostState
    data object MeasuringTunnel : BoostState
    data class Connected(val session: BoostSession, val comparison: ComparisonResult?) : BoostState
    data object Reconnecting : BoostState
    data object Disconnecting : BoostState
    data class Failed(val reason: FailureReason, val recoverable: Boolean = true) : BoostState
}

data class CreateSessionRequest(
    val gamePackageName: String,
    val nodeId: String,
    val clientPublicKey: String,
)

data class SessionStatus(val active: Boolean, val expiresAtEpochMs: Long)

internal fun nowEpochMs(): Long = Instant.now().toEpochMilli()
