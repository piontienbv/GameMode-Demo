package pion.tech.pionbase.feature.gamevpn.data

import android.content.Context
import android.net.ConnectivityManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import pion.tech.pionbase.feature.gamevpn.domain.NetworkMetricsCalculator
import pion.tech.pionbase.feature.gamevpn.domain.NetworkProbe
import pion.tech.pionbase.feature.gamevpn.domain.ProbeConfiguration
import pion.tech.pionbase.feature.gamevpn.model.NetworkMetrics
import pion.tech.pionbase.feature.gamevpn.model.ProbeProtocol
import pion.tech.pionbase.feature.gamevpn.model.ProbeTarget
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.inject.Inject

class UdpHttpsNetworkProbe @Inject constructor(
    @ApplicationContext private val context: Context,
) : NetworkProbe {
    override suspend fun measure(target: ProbeTarget, configuration: ProbeConfiguration): NetworkMetrics =
        withContext(Dispatchers.IO) {
            val allSamples = when (target.protocol) {
                ProbeProtocol.UDP -> udpSamples(target, configuration)
                ProbeProtocol.HTTPS -> httpsSamples(target, configuration)
            }
            NetworkMetricsCalculator.calculate(
                targetId = target.id,
                samplesMs = allSamples.drop(configuration.warmupCount).take(configuration.sampleCount),
                networkId = currentNetworkId(),
                measuredAtEpochMs = System.currentTimeMillis(),
            )
        }

    private suspend fun udpSamples(target: ProbeTarget, config: ProbeConfiguration): List<Double?> {
        val address = InetAddress.getByName(target.host)
        return List(config.warmupCount + config.sampleCount) {
            currentCoroutineContext().ensureActive()
            val nonce = ByteArray(16).also(SecureRandom()::nextBytes)
            try {
                DatagramSocket().use { socket ->
                    socket.soTimeout = config.timeoutMs.toInt()
                    val start = System.nanoTime()
                    socket.send(DatagramPacket(nonce, nonce.size, address, target.port))
                    val response = ByteArray(nonce.size)
                    val packet = DatagramPacket(response, response.size)
                    socket.receive(packet)
                    if (packet.length == nonce.size && response.contentEquals(nonce)) {
                        (System.nanoTime() - start) / 1_000_000.0
                    } else null
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                null
            }
        }
    }

    private suspend fun httpsSamples(target: ProbeTarget, config: ProbeConfiguration): List<Double?> {
        val path = target.path ?: "/probe"
        val url = "https://${target.host}:${target.port}${if (path.startsWith('/')) path else "/$path"}"
        val client = OkHttpClient.Builder()
            .connectTimeout(config.timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(config.timeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(config.timeoutMs, TimeUnit.MILLISECONDS)
            .build()
        return List(config.warmupCount + config.sampleCount) {
            currentCoroutineContext().ensureActive()
            val nonce = ByteArray(12).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
            val request = Request.Builder()
                .url("$url?nonce=$nonce")
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("Cache-Control", "no-cache, no-store")
                .build()
            try {
                val start = System.nanoTime()
                client.newCall(request).execute().use { response ->
                    val body = response.body.string()
                    if (response.isSuccessful && body.contains(nonce)) (System.nanoTime() - start) / 1_000_000.0 else null
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                null
            }
        }
    }

    private fun currentNetworkId(): String {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        return manager.activeNetwork?.toString() ?: "none"
    }
}
