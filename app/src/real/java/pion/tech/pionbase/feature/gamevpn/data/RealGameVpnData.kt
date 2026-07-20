package pion.tech.pionbase.feature.gamevpn.data

import android.content.Context
import android.content.pm.PackageManager
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import pion.tech.pionbase.feature.gamevpn.domain.GameVpnConfigValidator
import pion.tech.pionbase.feature.gamevpn.domain.GameVpnRepository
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
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RetrofitGameVpnRepository @Inject constructor(
    private val api: GameVpnApi,
    private val dataStore: DataStore<Preferences>,
    @ApplicationContext private val context: Context,
) : GameVpnRepository {
    private val history = mutableListOf<BoostSession>()
    private val pendingKey = stringSetPreferencesKey("game_vpn_pending_revokes")

    override suspend fun getGames(): List<GameApp> = api.games().map { dto ->
        GameApp(dto.id, dto.displayName, dto.packageName, isInstalled(dto.packageName))
    }

    override suspend fun getNodes(): List<EdgeNode> = api.nodes().map { it.toDomain() }
    override suspend fun reportProbe(measurements: List<NetworkMetrics>) {
        api.reportProbe(ProbeReportDto(measurements.map(NetworkMetrics::toDto)))
    }
    override suspend fun saveSession(session: BoostSession) { history += session }
    override suspend fun getSessionHistory(): List<BoostSession> = history.toList()
    override suspend fun savePendingRevoke(sessionId: String) {
        dataStore.edit { prefs -> prefs[pendingKey] = (prefs[pendingKey] ?: emptySet()) + sessionId }
    }
    override suspend fun consumePendingRevokes(): List<String> {
        val values = dataStore.data.map { it[pendingKey] ?: emptySet() }.first().toList()
        dataStore.edit { it.remove(pendingKey) }
        return values
    }

    private fun isInstalled(packageName: String): Boolean = try {
        context.packageManager.getApplicationInfo(packageName, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) { false }
}

@Singleton
class RetrofitTunnelSessionProvider @Inject constructor(
    private val api: GameVpnApi,
) : TunnelSessionProvider {
    override suspend fun createSession(request: CreateSessionRequest): WireGuardSessionConfig =
        api.createSession(request).toDomain().also {
            require(GameVpnConfigValidator.validate(it, System.currentTimeMillis())) { "Invalid tunnel configuration" }
        }

    override suspend fun status(sessionId: String): SessionStatus = api.sessionStatus(sessionId).let { SessionStatus(it.active, it.expiresAtEpochMs) }
    override suspend fun revoke(sessionId: String) = api.revokeSession(sessionId)
}

private fun NodeDto.toDomain() = EdgeNode(
    id, displayName, city, countryCode, host, port,
    probeTargets.map { target ->
        ProbeTarget(target.id, ProbeProtocol.valueOf(target.protocol.uppercase()), target.host, target.port, target.path)
    },
    loadRatio,
    NodeAvailability.valueOf(availability.uppercase()),
)

private fun NetworkMetrics.toDto() = ProbeMetricsDto(targetId, totalSamples, successfulSamples, medianRttMs, jitterMs, lossRatio)

private fun SessionConfigDto.toDomain() = WireGuardSessionConfig(
    sessionId, serverPublicKey, endpointHost, endpointPort, clientAddresses, allowedIps, dnsServers,
    gamePackageName, expiresAtEpochMs, persistentKeepaliveSeconds,
)
