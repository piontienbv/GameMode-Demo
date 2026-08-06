package pion.tech.pionbase.feature.gamevpn.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import pion.tech.pionbase.feature.gamevpn.domain.PhysicalNetworkMonitor
import pion.tech.pionbase.feature.gamevpn.model.NetworkTransport
import pion.tech.pionbase.feature.gamevpn.model.PhysicalNetwork
import pion.tech.pionbase.feature.gamevpn.model.PhysicalNetworkState
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidPhysicalNetworkMonitor @Inject constructor(
    @ApplicationContext context: Context,
) : PhysicalNetworkMonitor {
    private val connectivityManager =
        context.getSystemService(ConnectivityManager::class.java)

    override val states: Flow<PhysicalNetworkState> = callbackFlow {
        val networks = mutableMapOf<Network, PhysicalNetwork>()
        val lock = Any()

        fun publish() {
            val snapshot = synchronized(lock) { PhysicalNetworkSelector.select(networks.values) }
            trySend(snapshot)
        }

        fun update(network: Network, capabilities: NetworkCapabilities) {
            synchronized(lock) {
                PhysicalNetworkSelector.from(network, capabilities)?.let { physical ->
                    networks[network] = physical
                } ?: networks.remove(network)
            }
            publish()
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                connectivityManager.getNetworkCapabilities(network)?.let {
                    update(network, it)
                }
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities,
            ) {
                update(network, networkCapabilities)
            }

            override fun onLost(network: Network) {
                synchronized(lock) { networks.remove(network) }
                publish()
            }
        }

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()

        @Suppress("DEPRECATION")
        connectivityManager.allNetworks.forEach { network ->
            connectivityManager.getNetworkCapabilities(network)?.let { update(network, it) }
        }
        connectivityManager.registerNetworkCallback(request, callback)
        publish()

        awaitClose {
            runCatching { connectivityManager.unregisterNetworkCallback(callback) }
        }
    }
}

internal object PhysicalNetworkSelector {
    fun from(network: Network, capabilities: NetworkCapabilities): PhysicalNetwork? {
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
            !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        ) {
            return null
        }
        val transport = when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ->
                NetworkTransport.ETHERNET
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ->
                NetworkTransport.WIFI
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ->
                NetworkTransport.CELLULAR
            else -> return null
        }
        return PhysicalNetwork(
            id = network.toString(),
            transport = transport,
            validated = capabilities.hasCapability(
                NetworkCapabilities.NET_CAPABILITY_VALIDATED,
            ) && capabilities.hasCapability(
                NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED,
            ),
            metered = !capabilities.hasCapability(
                NetworkCapabilities.NET_CAPABILITY_NOT_METERED,
            ),
        )
    }

    fun select(networks: Collection<PhysicalNetwork>): PhysicalNetworkState {
        val available = networks
            .filter(PhysicalNetwork::validated)
            .sortedWith(compareBy<PhysicalNetwork>({ rank(it.transport) }, { it.id }))
        return PhysicalNetworkState(
            active = available.firstOrNull(),
            available = available,
            changedAtEpochMs = System.currentTimeMillis(),
        )
    }

    private fun rank(transport: NetworkTransport): Int = when (transport) {
        NetworkTransport.ETHERNET -> 0
        NetworkTransport.WIFI -> 1
        NetworkTransport.CELLULAR -> 2
    }
}
