package pion.tech.pionbase.feature.gamevpn.domain

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import pion.tech.pionbase.feature.gamevpn.model.BoostSession
import pion.tech.pionbase.feature.gamevpn.model.BoostState
import pion.tech.pionbase.feature.gamevpn.model.CreateSessionRequest
import pion.tech.pionbase.feature.gamevpn.model.EdgeNode
import pion.tech.pionbase.feature.gamevpn.model.FailureReason
import pion.tech.pionbase.feature.gamevpn.model.GameApp
import pion.tech.pionbase.feature.gamevpn.model.NetworkMetrics
import pion.tech.pionbase.feature.gamevpn.model.RouteRecommendation
import pion.tech.pionbase.feature.gamevpn.model.TunnelState
import java.util.UUID
import javax.inject.Inject

class DefaultBoostSessionCoordinator @Inject constructor(
    private val repository: GameVpnRepository,
    private val sessionProvider: TunnelSessionProvider,
    private val networkProbe: NetworkProbe,
    private val tunnelController: TunnelController,
    private val keyExchange: TunnelKeyExchange,
) : BoostSessionCoordinator {
    private val _state = MutableStateFlow<BoostState>(BoostState.Idle)
    override val state = _state.asStateFlow()

    private var selectedGame: GameApp? = null
    private var selectedNode: EdgeNode? = null
    private var directMetrics: Map<String, NetworkMetrics> = emptyMap()
    private var currentSession: BoostSession? = null

    override suspend fun measureAndRecommend(game: GameApp): RouteRecommendation {
        selectedGame = game
        _state.update { BoostState.MeasuringDirect }
        return try {
            val nodes = repository.getNodes()
            val measurements = coroutineScope {
                nodes.map { node ->
                    async {
                        val target = node.probeTargets.first()
                        RouteScorer.score(node, networkProbe.measure(target))
                    }
                }.map { it.await() }
            }
            directMetrics = measurements.associate { it.node.id to it.metrics }
            repository.reportProbe(measurements.map { it.metrics })
            RouteScorer.recommend(measurements).also { _state.update { BoostState.SelectingServer } }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            _state.update { BoostState.Failed(FailureReason.NO_INTERNET) }
            RouteRecommendation(null, emptyList())
        }
    }

    override suspend fun connect(game: GameApp, node: EdgeNode) {
        selectedGame = game
        selectedNode = node
        _state.update { BoostState.RequestingVpnPermission(node) }
    }

    override suspend fun onPermissionResult(granted: Boolean) {
        val game = selectedGame ?: return fail(FailureReason.UNKNOWN)
        val node = selectedNode ?: return fail(FailureReason.UNKNOWN)
        if (!granted) return fail(FailureReason.PERMISSION_DENIED)
        var createdSessionId: String? = null
        try {
            _state.update { BoostState.CreatingSession }
            val publicKey = keyExchange.createPublicKey()
            val config = sessionProvider.createSession(CreateSessionRequest(game.packageName, node.id, publicKey))
            createdSessionId = config.sessionId
            if (!GameVpnConfigValidator.validate(config, System.currentTimeMillis())) {
                revokeOrQueue(config.sessionId)
                keyExchange.clear()
                return fail(FailureReason.INVALID_CONFIGURATION)
            }
            _state.update { BoostState.Connecting }
            tunnelController.connect(
                config = config,
                recoveryTarget = node.probeTargets.first(),
                diagnosticsEnabled = true,
            )
            _state.update { BoostState.WaitingForHandshake }
            val connected = withTimeoutOrNull(15_000) {
                tunnelController.state.filterIsInstance<TunnelState.Connected>().first()
            }
            if (connected == null) {
                tunnelController.disconnect()
                keyExchange.clear()
                revokeOrQueue(config.sessionId)
                return fail(FailureReason.HANDSHAKE_TIMEOUT)
            }
            _state.update { BoostState.MeasuringTunnel }
            val before = directMetrics[node.id]
            val after = networkProbe.measure(node.probeTargets.first())
            val comparison = before?.let { ComparisonEvaluator.evaluate(it, after) }
            val session = BoostSession(
                id = config.sessionId,
                game = game,
                node = node,
                startedAtEpochMs = connected.connectedAtEpochMs,
                before = before,
                after = after,
                verdict = comparison?.verdict,
            )
            currentSession = session
            createdSessionId = null
            _state.update { BoostState.Connected(session, comparison) }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            keyExchange.clear()
            createdSessionId?.let { revokeOrQueue(it) }
            fail(FailureReason.BACKEND_ERROR)
        }
    }

    override suspend fun disconnect() {
        val session = currentSession
        _state.update { BoostState.Disconnecting }
        tunnelController.disconnect()
        keyExchange.clear()
        if (session != null) {
            var pending = false
            try {
                sessionProvider.revoke(session.id)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                pending = true
                repository.savePendingRevoke(session.id)
            }
            repository.saveSession(session.copy(endedAtEpochMs = System.currentTimeMillis(), pendingRevoke = pending))
        }
        currentSession = null
        _state.update { BoostState.Idle }
    }

    override suspend fun observeTunnelState() {
        tunnelController.state.collect { tunnelState ->
            when (tunnelState) {
                is TunnelState.Reconnecting -> _state.update { BoostState.Reconnecting }
                is TunnelState.Failed -> {
                    _state.update { BoostState.Failed(tunnelState.reason) }
                    finalizeFailedSession()
                }
                is TunnelState.Connected -> if (_state.value is BoostState.Reconnecting) {
                    currentSession?.let { session ->
                        val comparison = session.before?.let { before -> session.after?.let { after -> ComparisonEvaluator.evaluate(before, after) } }
                        _state.update { BoostState.Connected(session, comparison) }
                    }
                }
                else -> Unit
            }
        }
    }

    private fun fail(reason: FailureReason) {
        _state.update { BoostState.Failed(reason) }
    }

    private suspend fun revokeOrQueue(sessionId: String) {
        try {
            sessionProvider.revoke(sessionId)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            repository.savePendingRevoke(sessionId)
        }
    }

    private suspend fun finalizeFailedSession() {
        val session = currentSession ?: return
        var pending = false
        try {
            sessionProvider.revoke(session.id)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            pending = true
            repository.savePendingRevoke(session.id)
        }
        repository.saveSession(
            session.copy(
                endedAtEpochMs = System.currentTimeMillis(),
                pendingRevoke = pending,
            ),
        )
        currentSession = null
        keyExchange.clear()
    }
}
