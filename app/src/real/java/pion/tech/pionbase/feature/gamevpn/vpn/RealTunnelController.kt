package pion.tech.pionbase.feature.gamevpn.vpn

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pion.tech.pionbase.feature.gamevpn.domain.ByteRateCalculator
import pion.tech.pionbase.feature.gamevpn.domain.TunnelController
import pion.tech.pionbase.feature.gamevpn.domain.TunnelKeyExchange
import pion.tech.pionbase.feature.gamevpn.model.FailureReason
import pion.tech.pionbase.feature.gamevpn.model.TunnelState
import pion.tech.pionbase.feature.gamevpn.model.TunnelStatistics
import pion.tech.pionbase.feature.gamevpn.model.WireGuardSessionConfig
import pion.tech.pionbase.feature.gamevpn.service.GameVpnForegroundService
import java.net.InetAddress
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RealTunnelController @Inject constructor(
    @ApplicationContext private val context: Context,
) : TunnelController, TunnelKeyExchange {
    private val backend: Backend by lazy { GoBackend(context) }
    private val tunnel = object : Tunnel {
        override fun getName() = "game_vpn"
        override fun onStateChange(newState: Tunnel.State) = Unit
    }
    private val _state = MutableStateFlow<TunnelState>(TunnelState.Disconnected)
    override val state = _state.asStateFlow()
    private var keyPair: KeyPair? = null
    private var serverKey: Key? = null
    private var activeConfig: WireGuardSessionConfig? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var reconnectStartedAt: Long? = null

    override fun createPublicKey(): String {
        clear()
        return KeyPair().also { keyPair = it }.publicKey.toBase64()
    }

    override suspend fun connect(config: WireGuardSessionConfig, diagnosticsEnabled: Boolean) {
        val pair = keyPair ?: throw IllegalStateException("Create the ephemeral public key first")
        _state.update { TunnelState.Connecting }
        activeConfig = config
        try {
            val wgConfig = buildConfig(config, pair, diagnosticsEnabled)
            serverKey = Key.fromBase64(config.serverPublicKey)
            startForegroundStatus(config)
            val connectStartedAt = System.currentTimeMillis()
            val startingRx = withContext(Dispatchers.IO) {
                backend.setState(tunnel, Tunnel.State.UP, wgConfig)
                backend.getStatistics(tunnel).totalRx()
            }
            registerNetworkCallback(config.sessionId)
            val confirmed = withTimeoutOrNull(15_000) {
                while (true) {
                    val stats = withContext(Dispatchers.IO) { backend.getStatistics(tunnel) }
                    val peer = serverKey?.let(stats::peer)
                    if (peer != null && peer.latestHandshakeEpochMillis() >= connectStartedAt && stats.totalRx() > startingRx) return@withTimeoutOrNull true
                    delay(1_000)
                }
                @Suppress("UNREACHABLE_CODE") false
            } == true
            if (confirmed) _state.update { TunnelState.Connected(config.sessionId, System.currentTimeMillis()) }
            else {
                withContext(Dispatchers.IO) { backend.setState(tunnel, Tunnel.State.DOWN, null) }
                clear()
                _state.update { TunnelState.Failed(FailureReason.HANDSHAKE_TIMEOUT) }
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            val reason = if (error is PackageManager.NameNotFoundException) FailureReason.GAME_NOT_INSTALLED else FailureReason.BACKEND_ERROR
            clear()
            _state.update { TunnelState.Failed(reason) }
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
            val reconnectAt = reconnectStartedAt
            if (_state.value is TunnelState.Reconnecting && reconnectAt != null) {
                if (peer != null && peer.latestHandshakeEpochMillis() > reconnectAt && snapshot.totalRx() > previousRx) {
                    reconnectStartedAt = null
                    activeConfig?.let { config -> _state.update { TunnelState.Connected(config.sessionId, now) } }
                } else if (now - reconnectAt >= 15_000) {
                    backend.setState(tunnel, Tunnel.State.DOWN, null)
                    clear()
                    reconnectStartedAt = null
                    _state.update { TunnelState.Failed(FailureReason.HANDSHAKE_TIMEOUT) }
                }
            }
            emit(
                TunnelStatistics(
                    receivedBytes = snapshot.totalRx(),
                    transmittedBytes = snapshot.totalTx(),
                    downloadBitsPerSecond = ByteRateCalculator.bitsPerSecond(previousRx, snapshot.totalRx(), elapsed),
                    uploadBitsPerSecond = ByteRateCalculator.bitsPerSecond(previousTx, snapshot.totalTx(), elapsed),
                    latestHandshakeEpochMs = peer?.latestHandshakeEpochMillis(),
                    sampledAtEpochMs = now,
                ),
            )
            previousRx = snapshot.totalRx()
            previousTx = snapshot.totalTx()
            previousAt = now
            delay(1_000)
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun disconnect() {
        _state.update { TunnelState.Disconnecting }
        unregisterNetworkCallback()
        try {
            withContext(Dispatchers.IO) { backend.setState(tunnel, Tunnel.State.DOWN, null) }
        } finally {
            clear()
            activeConfig = null
            context.stopService(Intent(context, GameVpnForegroundService::class.java))
            _state.update { TunnelState.Disconnected }
        }
    }

    override fun clear() {
        keyPair = null
        serverKey = null
    }

    private fun buildConfig(config: WireGuardSessionConfig, pair: KeyPair, diagnosticsEnabled: Boolean): Config {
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
            .putExtra(GameVpnForegroundService.EXTRA_SERVER, "${config.endpointHost}:${config.endpointPort}")
        ContextCompat.startForegroundService(context, intent)
    }

    private fun registerNetworkCallback(sessionId: String) {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        unregisterNetworkCallback()
        networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) {
                reconnectStartedAt = System.currentTimeMillis()
                _state.update { TunnelState.Reconnecting(sessionId) }
            }
            override fun onAvailable(network: Network) = Unit
        }.also(manager::registerDefaultNetworkCallback)
    }

    private fun unregisterNetworkCallback() {
        val callback = networkCallback ?: return
        runCatching { context.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(callback) }
        networkCallback = null
        reconnectStartedAt = null
    }
}
