package pion.tech.pionbase.feature.gamevpn.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import pion.tech.pionbase.feature.gamevpn.domain.GameVpnRepository
import pion.tech.pionbase.feature.gamevpn.domain.NetworkMetricsCalculator
import pion.tech.pionbase.feature.gamevpn.domain.NetworkProbe
import pion.tech.pionbase.feature.gamevpn.domain.ProbeConfiguration
import pion.tech.pionbase.feature.gamevpn.domain.TunnelSessionProvider
import pion.tech.pionbase.feature.gamevpn.model.BoostSession
import pion.tech.pionbase.feature.gamevpn.model.CreateSessionRequest
import pion.tech.pionbase.feature.gamevpn.model.EdgeNode
import pion.tech.pionbase.feature.gamevpn.model.GameApp
import pion.tech.pionbase.feature.gamevpn.model.NetworkMetrics
import pion.tech.pionbase.feature.gamevpn.model.NodeAvailability
import pion.tech.pionbase.feature.gamevpn.model.ProbeProtocol
import pion.tech.pionbase.feature.gamevpn.model.ProbeTarget
import pion.tech.pionbase.feature.gamevpn.model.SessionStatus
import pion.tech.pionbase.feature.gamevpn.model.WireGuardSessionConfig
import java.io.IOException
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

enum class MockScenario { HAPPY_PATH, UNREACHABLE, PERMISSION_DENIED, HANDSHAKE_TIMEOUT, NO_INTERNET, SESSION_EXPIRED }

@Singleton
class MockScenarioRegistry @Inject constructor() {
    var scenario: MockScenario = MockScenario.HAPPY_PATH
}

@Singleton
class InMemoryGameVpnRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : GameVpnRepository {
    private val history = mutableListOf<BoostSession>()
    private val pendingRevokes = linkedSetOf<String>()

    override suspend fun getGames(): List<GameApp> {
        val suggested = listOf(
            Triple("mobile-legends", "Mobile Legends", "com.mobile.legends"),
            Triple("pubg", "PUBG Mobile", "com.tencent.ig"),
            Triple("codm", "Call of Duty Mobile", "com.activision.callofduty.shooter"),
        ).map { (id, name, packageName) -> GameApp(id, name, packageName, isInstalled(packageName)) }
        val launchable = context.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            PackageManager.MATCH_ALL,
        ).asSequence()
            .map { it.activityInfo.applicationInfo }
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName }
            .take(12)
            .map { GameApp("local-${it.packageName}", context.packageManager.getApplicationLabel(it).toString(), it.packageName, true) }
            .toList()
        return (suggested + launchable).distinctBy { it.packageName }
    }

    override suspend fun getNodes(): List<EdgeNode> = mockNodes()
    override suspend fun reportProbe(measurements: List<NetworkMetrics>) = Unit
    override suspend fun saveSession(session: BoostSession) { history += session }
    override suspend fun getSessionHistory(): List<BoostSession> = history.toList()
    override suspend fun savePendingRevoke(sessionId: String) { pendingRevokes += sessionId }
    override suspend fun consumePendingRevokes(): List<String> = pendingRevokes.toList().also { pendingRevokes.clear() }

    private fun isInstalled(packageName: String): Boolean = try {
        context.packageManager.getApplicationInfo(packageName, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }
}

@Singleton
class DeterministicNetworkProbe @Inject constructor(
    private val scenarios: MockScenarioRegistry,
) : NetworkProbe {
    private val calls = mutableMapOf<String, Int>()

    override suspend fun measure(target: ProbeTarget, configuration: ProbeConfiguration): NetworkMetrics {
        delay(120)
        if (scenarios.scenario == MockScenario.NO_INTERNET) throw IOException("offline")
        val call = calls.merge(target.id, 1, Int::plus) ?: 1
        val base = when {
            target.id.contains("sg") -> 42.0
            target.id.contains("tokyo") -> 68.0
            target.id.contains("la") -> 168.0
            else -> 192.0
        }
        val tunneled = call > 1
        val rtt = if (tunneled) base * .82 else base
        val samples = MutableList<Double?>(configuration.sampleCount) { index -> rtt + (index % 4) * 1.5 }
        if (scenarios.scenario == MockScenario.UNREACHABLE) samples.indices.forEach { samples[it] = null }
        return NetworkMetricsCalculator.calculate(target.id, samples, "mock-network", System.currentTimeMillis())
    }
}

@Singleton
class MockTunnelSessionProvider @Inject constructor(
    private val scenarios: MockScenarioRegistry,
) : TunnelSessionProvider {
    override suspend fun createSession(request: CreateSessionRequest): WireGuardSessionConfig {
        delay(100)
        val validKey = Base64.getEncoder().encodeToString(ByteArray(32) { 7 })
        val expiry = if (scenarios.scenario == MockScenario.SESSION_EXPIRED) 1L else System.currentTimeMillis() + 30 * 60_000
        return WireGuardSessionConfig(
            sessionId = "mock-${System.currentTimeMillis()}",
            serverPublicKey = validKey,
            endpointHost = "203.0.113.10",
            endpointPort = 51820,
            clientAddresses = listOf("10.66.0.2/32"),
            allowedIps = listOf("0.0.0.0/0", "::/0"),
            dnsServers = listOf("1.1.1.1"),
            gamePackageName = request.gamePackageName,
            expiresAtEpochMs = expiry,
        )
    }

    override suspend fun status(sessionId: String) = SessionStatus(true, System.currentTimeMillis() + 60_000)
    override suspend fun revoke(sessionId: String) = Unit
}

internal fun mockNodes(): List<EdgeNode> = listOf(
    node("sg", "Singapore Edge", "Singapore", "SG", 0.22),
    node("tokyo", "Tokyo Edge", "Tokyo", "JP", 0.34),
    node("la", "Los Angeles Edge", "Los Angeles", "US", 0.51),
    node("frankfurt", "Frankfurt Edge", "Frankfurt", "DE", 0.41),
)

private fun node(id: String, name: String, city: String, country: String, load: Double) = EdgeNode(
    id = id,
    displayName = name,
    city = city,
    countryCode = country,
    host = "203.0.113.${id.length + 10}",
    port = 51820,
    probeTargets = listOf(ProbeTarget("$id-udp", ProbeProtocol.UDP, "203.0.113.${id.length + 10}", 7)),
    loadRatio = load,
    availability = NodeAvailability.AVAILABLE,
)
