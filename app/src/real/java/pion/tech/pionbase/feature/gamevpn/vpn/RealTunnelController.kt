package pion.tech.pionbase.feature.gamevpn.vpn

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.wireguard.android.backend.Backend
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import com.wireguard.config.InetEndpoint
import com.wireguard.config.InetNetwork
import com.wireguard.config.Interface
import com.wireguard.config.Peer
import com.wireguard.crypto.Key
import com.wireguard.crypto.KeyPair
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pion.tech.pionbase.feature.gamevpn.domain.ByteRateCalculator
import pion.tech.pionbase.feature.gamevpn.domain.NetworkProbe
import pion.tech.pionbase.feature.gamevpn.domain.ProbeConfiguration
import pion.tech.pionbase.feature.gamevpn.domain.TunnelController
import pion.tech.pionbase.feature.gamevpn.domain.TunnelKeyExchange
import pion.tech.pionbase.feature.gamevpn.model.FailureReason
import pion.tech.pionbase.feature.gamevpn.model.HandoverAttempt
import pion.tech.pionbase.feature.gamevpn.model.HandoverOutcome
import pion.tech.pionbase.feature.gamevpn.model.HandoverStage
import pion.tech.pionbase.feature.gamevpn.model.NetworkTransport
import pion.tech.pionbase.feature.gamevpn.model.PhysicalNetwork
import pion.tech.pionbase.feature.gamevpn.model.ProbeTarget
import pion.tech.pionbase.feature.gamevpn.model.TunnelState
import pion.tech.pionbase.feature.gamevpn.model.TunnelStatistics
import pion.tech.pionbase.feature.gamevpn.model.WireGuardSessionConfig
import pion.tech.pionbase.feature.gamevpn.service.GameVpnForegroundService
import java.net.InetAddress
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds

@Singleton
class RealTunnelController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val networkProbe: NetworkProbe,
) : TunnelController, TunnelKeyExchange {
    private val backend: Backend by lazy { GoBackend(context) }
    private val tunnel = object : Tunnel {
        override fun getName() = "game_vpn"
        override fun onStateChange(newState: Tunnel.State) = Unit
    }
    private val recoveryMutex = Mutex()
    private val _state = MutableStateFlow<TunnelState>(TunnelState.Disconnected)
    override val state = _state.asStateFlow()
    private val _physicalNetwork = MutableStateFlow<PhysicalNetwork?>(null)
    override val physicalNetwork = _physicalNetwork.asStateFlow()
    private val _handoverDiagnostics = MutableStateFlow<List<HandoverAttempt>>(emptyList())
    override val handoverDiagnostics = _handoverDiagnostics.asStateFlow()

    private var keyPair: KeyPair? = null
    private var serverKey: Key? = null
    private var activeSessionConfig: WireGuardSessionConfig? = null
    private var activeWireGuardConfig: Config? = null
    private var recoveryTarget: ProbeTarget? = null
    private var connectedAtEpochMs: Long? = null
    @Volatile private var disconnectRequested = false

    override fun createPublicKey(): String {
        clear()
        return KeyPair().also { keyPair = it }.publicKey.toBase64()
    }

    override suspend fun connect(
        config: WireGuardSessionConfig,
        recoveryTarget: ProbeTarget,
        diagnosticsEnabled: Boolean,
    ) {
        val pair = keyPair ?: throw IllegalStateException("Create the ephemeral public key first")
        disconnectRequested = false
        _state.update { TunnelState.Connecting }
        activeSessionConfig = config
        this.recoveryTarget = recoveryTarget
        try {
            val wgConfig = buildConfig(config, pair, diagnosticsEnabled)
            activeWireGuardConfig = wgConfig
            serverKey = Key.fromBase64(config.serverPublicKey)
            startForegroundStatus(config)
            val connectStartedAt = System.currentTimeMillis()
            val startingRx = withContext(Dispatchers.IO) {
                backend.setState(tunnel, Tunnel.State.UP, wgConfig)
                backend.getStatistics(tunnel).totalRx()
            }
            val confirmed = awaitTunnelTraffic(
                target = recoveryTarget,
                baselineRx = startingRx,
                startedAtEpochMs = connectStartedAt,
                requireFreshHandshake = true,
                timeoutMs = CONNECT_TIMEOUT_MS,
            )
            if (confirmed) {
                connectedAtEpochMs = System.currentTimeMillis()
                _state.update {
                    TunnelState.Connected(config.sessionId, checkNotNull(connectedAtEpochMs))
                }
            } else {
                failAndStop(FailureReason.HANDSHAKE_TIMEOUT)
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            val reason = if (error is PackageManager.NameNotFoundException) {
                FailureReason.GAME_NOT_INSTALLED
            } else {
                FailureReason.BACKEND_ERROR
            }
            failAndStop(reason)
            throw error
        }
    }

    override val statistics: Flow<TunnelStatistics> = flow {
        var previousRx = 0L
        var previousTx = 0L
        var previousAt = System.currentTimeMillis()
        while (true) {
            val snapshot = backend.getStatistics(tunnel)
            val now = System.currentTimeMillis()
            val elapsed = now - previousAt
            val peer = serverKey?.let(snapshot::peer)
            emit(
                TunnelStatistics(
                    receivedBytes = snapshot.totalRx(),
                    transmittedBytes = snapshot.totalTx(),
                    downloadBitsPerSecond = ByteRateCalculator.bitsPerSecond(
                        previousRx,
                        snapshot.totalRx(),
                        elapsed,
                    ),
                    uploadBitsPerSecond = ByteRateCalculator.bitsPerSecond(
                        previousTx,
                        snapshot.totalTx(),
                        elapsed,
                    ),
                    latestHandshakeEpochMs = peer?.latestHandshakeEpochMillis(),
                    sampledAtEpochMs = now,
                ),
            )
            previousRx = snapshot.totalRx()
            previousTx = snapshot.totalTx()
            previousAt = now
            delay(STATISTICS_INTERVAL_MS.milliseconds)
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun onPhysicalNetworkChanged(
        previous: PhysicalNetwork?,
        current: PhysicalNetwork?,
        allowCellularHandover: Boolean,
    ) {
        _physicalNetwork.update { current }
        val activeState = state.value
        if (activeState !is TunnelState.Connected &&
            activeState !is TunnelState.Reconnecting
        ) {
            return
        }
        if (previous?.id == current?.id) return
        val config = activeSessionConfig ?: return
        if (current == null) {
            recordStarted(previous?.transport, null)
            _state.update {
                TunnelState.Reconnecting(
                    sessionId = config.sessionId,
                    from = previous?.transport,
                    to = null,
                )
            }
            return
        }
        if (previous?.transport == NetworkTransport.WIFI &&
            current.transport == NetworkTransport.CELLULAR &&
            !allowCellularHandover
        ) {
            completeLatest(HandoverOutcome.MOBILE_DATA_BLOCKED)
            failAndStop(FailureReason.MOBILE_DATA_NOT_ALLOWED)
            return
        }
        recover(previous?.transport, current.transport, forceRestart = false)
    }

    override suspend fun onNoNetworkTimeout() {
        if (state.value is TunnelState.Reconnecting && physicalNetwork.value == null) {
            completeLatest(HandoverOutcome.NO_INTERNET)
            failAndStop(FailureReason.NO_INTERNET)
        }
    }

    override suspend fun forceLocalRecovery() {
        val transport = physicalNetwork.value?.transport ?: return
        recover(transport, transport, forceRestart = true)
    }

    private suspend fun recover(
        from: NetworkTransport?,
        to: NetworkTransport,
        forceRestart: Boolean,
    ) = recoveryMutex.withLock {
        if (disconnectRequested) return@withLock
        val config = activeSessionConfig ?: return@withLock
        val wgConfig = activeWireGuardConfig ?: return@withLock
        val target = recoveryTarget ?: return@withLock
        if (System.currentTimeMillis() >= config.expiresAtEpochMs) {
            recordStarted(from, to)
            completeLatest(HandoverOutcome.SESSION_EXPIRED)
            failAndStop(FailureReason.SESSION_EXPIRED)
            return@withLock
        }

        val startedAt = System.currentTimeMillis()
        recordStarted(from, to, startedAt)
        _state.update {
            TunnelState.Reconnecting(
                sessionId = config.sessionId,
                from = from,
                to = to,
            )
        }

        val baselineRx = withContext(Dispatchers.IO) {
            backend.getStatistics(tunnel).totalRx()
        }
        if (!forceRestart && awaitTunnelTraffic(
                target = target,
                baselineRx = baselineRx,
                startedAtEpochMs = startedAt,
                requireFreshHandshake = false,
                timeoutMs = PASSIVE_RECOVERY_TIMEOUT_MS,
            )
        ) {
            completeLatest(HandoverOutcome.RECOVERED)
            restoreConnected(config)
            return@withLock
        }
        if (disconnectRequested) return@withLock

        markRestartAttempted()
        val restartStartedAt = System.currentTimeMillis()
        try {
            withContext(Dispatchers.IO) {
                backend.setState(tunnel, Tunnel.State.DOWN, null)
            }
            delay(LOCAL_RESTART_SETTLE_MS)
            if (disconnectRequested) return@withLock
            val restartRx = withContext(Dispatchers.IO) {
                backend.setState(tunnel, Tunnel.State.UP, wgConfig)
                backend.getStatistics(tunnel).totalRx()
            }
            if (awaitTunnelTraffic(
                    target = target,
                    baselineRx = restartRx,
                    startedAtEpochMs = restartStartedAt,
                    requireFreshHandshake = true,
                    timeoutMs = RESTART_RECOVERY_TIMEOUT_MS,
                )
            ) {
                completeLatest(HandoverOutcome.RECOVERED)
                restoreConnected(config)
            } else if (!disconnectRequested) {
                completeLatest(HandoverOutcome.FAILED)
                failAndStop(FailureReason.HANDSHAKE_TIMEOUT)
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            completeLatest(HandoverOutcome.FAILED)
            failAndStop(FailureReason.BACKEND_ERROR)
        }
    }

    private suspend fun awaitTunnelTraffic(
        target: ProbeTarget,
        baselineRx: Long,
        startedAtEpochMs: Long,
        requireFreshHandshake: Boolean,
        timeoutMs: Long,
    ): Boolean = withTimeoutOrNull(timeoutMs.milliseconds) {
        while (!disconnectRequested) {
            val probeSucceeded = try {
                networkProbe.measure(
                    target,
                    ProbeConfiguration(warmupCount = 0, sampleCount = 1, timeoutMs = 1_000),
                ).successfulSamples == 1
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                false
            }
            val snapshot = withContext(Dispatchers.IO) { backend.getStatistics(tunnel) }
            val peer = serverKey?.let(snapshot::peer)
            val freshHandshake = peer?.latestHandshakeEpochMillis()?.let {
                it >= startedAtEpochMs
            } == true
            val receivedTraffic = snapshot.totalRx() > baselineRx
            val tunnelConfirmed = if (requireFreshHandshake) {
                freshHandshake && receivedTraffic
            } else {
                probeSucceeded && receivedTraffic
            }
            if (tunnelConfirmed) {
                return@withTimeoutOrNull true
            }
            delay(RECOVERY_POLL_INTERVAL_MS)
        }
        false
    } == true

    private fun restoreConnected(config: WireGuardSessionConfig) {
        val connectedAt = connectedAtEpochMs ?: System.currentTimeMillis().also {
            connectedAtEpochMs = it
        }
        _state.update { TunnelState.Connected(config.sessionId, connectedAt) }
    }

    override suspend fun disconnect() {
        disconnectRequested = true
        recoveryMutex.withLock {
            _state.update { TunnelState.Disconnecting }
            try {
                withContext(Dispatchers.IO) {
                    backend.setState(tunnel, Tunnel.State.DOWN, null)
                }
            } finally {
                clearRuntime()
                context.stopService(Intent(context, GameVpnForegroundService::class.java))
                _state.update { TunnelState.Disconnected }
            }
        }
    }

    override fun clear() {
        keyPair = null
        serverKey = null
    }

    private suspend fun failAndStop(reason: FailureReason) {
        withContext(Dispatchers.IO) {
            runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
        }
        clearRuntime()
        _state.update { TunnelState.Failed(reason) }
        context.stopService(Intent(context, GameVpnForegroundService::class.java))
    }

    private fun clearRuntime() {
        clear()
        activeSessionConfig = null
        activeWireGuardConfig = null
        recoveryTarget = null
        connectedAtEpochMs = null
    }

    private fun recordStarted(
        from: NetworkTransport?,
        to: NetworkTransport?,
        startedAt: Long = System.currentTimeMillis(),
    ) {
        val attempt = HandoverAttempt(
            from = from,
            to = to,
            startedAtEpochMs = startedAt,
        )
        _handoverDiagnostics.update { current -> (current + attempt).takeLast(MAX_DIAGNOSTICS) }
    }

    private fun markRestartAttempted() {
        _handoverDiagnostics.update { current ->
            current.replaceLast {
                it.copy(
                    stage = HandoverStage.LOCAL_RESTART,
                    restartAttempted = true,
                )
            }
        }
    }

    private fun completeLatest(outcome: HandoverOutcome) {
        val completedAt = System.currentTimeMillis()
        _handoverDiagnostics.update { current ->
            current.replaceLast {
                it.copy(completedAtEpochMs = completedAt, outcome = outcome)
            }
        }
    }

    private fun List<HandoverAttempt>.replaceLast(
        transform: (HandoverAttempt) -> HandoverAttempt,
    ): List<HandoverAttempt> {
        if (isEmpty()) return this
        return dropLast(1) + transform(last())
    }

    private fun buildConfig(
        config: WireGuardSessionConfig,
        pair: KeyPair,
        diagnosticsEnabled: Boolean,
    ): Config {
        val applications = buildList {
            add(config.gamePackageName)
            if (diagnosticsEnabled) add(context.packageName)
        }
        val iface = Interface.Builder()
            .setKeyPair(pair)
            .addAddresses(config.clientAddresses.map(InetNetwork::parse))
            .addDnsServers(config.dnsServers.map(InetAddress::getByName))
            .includeApplications(applications)
            .build()
        val peer = Peer.Builder()
            .setPublicKey(Key.fromBase64(config.serverPublicKey))
            .setEndpoint(InetEndpoint.parse("${config.endpointHost}:${config.endpointPort}"))
            .addAllowedIps(config.allowedIps.map(InetNetwork::parse))
            .setPersistentKeepalive(config.persistentKeepaliveSeconds)
            .build()
        return Config.Builder().setInterface(iface).addPeer(peer).build()
    }

    private fun startForegroundStatus(config: WireGuardSessionConfig) {
        val intent = Intent(context, GameVpnForegroundService::class.java)
            .setAction(GameVpnForegroundService.ACTION_START)
            .putExtra(GameVpnForegroundService.EXTRA_GAME, config.gamePackageName)
            .putExtra(
                GameVpnForegroundService.EXTRA_SERVER,
                "${config.endpointHost}:${config.endpointPort}",
            )
        ContextCompat.startForegroundService(context, intent)
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000L
        const val PASSIVE_RECOVERY_TIMEOUT_MS = 5_000L
        const val RESTART_RECOVERY_TIMEOUT_MS = 15_000L
        const val LOCAL_RESTART_SETTLE_MS = 250L
        const val RECOVERY_POLL_INTERVAL_MS = 500L
        const val STATISTICS_INTERVAL_MS = 1_000L
        const val MAX_DIAGNOSTICS = 20
    }
}
