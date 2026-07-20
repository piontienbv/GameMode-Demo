package pion.tech.pionbase.feature.gamevpn.data

import com.squareup.moshi.JsonClass
import pion.tech.pionbase.feature.gamevpn.model.CreateSessionRequest
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

interface GameVpnApi {
    @GET("v1/games") suspend fun games(): List<GameDto>
    @GET("v1/nodes") suspend fun nodes(): List<NodeDto>
    @POST("v1/nodes/probe-report") suspend fun reportProbe(@Body request: ProbeReportDto)
    @POST("v1/tunnel-sessions") suspend fun createSession(@Body request: CreateSessionRequest): SessionConfigDto
    @GET("v1/tunnel-sessions/{id}") suspend fun sessionStatus(@Path("id") id: String): SessionStatusDto
    @DELETE("v1/tunnel-sessions/{id}") suspend fun revokeSession(@Path("id") id: String)
}

@JsonClass(generateAdapter = false)
data class GameDto(val id: String, val displayName: String, val packageName: String)

@JsonClass(generateAdapter = false)
data class ProbeTargetDto(val id: String, val protocol: String, val host: String, val port: Int, val path: String? = null)

@JsonClass(generateAdapter = false)
data class NodeDto(
    val id: String,
    val displayName: String,
    val city: String,
    val countryCode: String,
    val host: String,
    val port: Int,
    val probeTargets: List<ProbeTargetDto>,
    val loadRatio: Double,
    val availability: String,
)

@JsonClass(generateAdapter = false)
data class ProbeReportDto(val measurements: List<ProbeMetricsDto>)

@JsonClass(generateAdapter = false)
data class ProbeMetricsDto(
    val targetId: String,
    val totalSamples: Int,
    val successfulSamples: Int,
    val medianRttMs: Double?,
    val jitterMs: Double?,
    val lossRatio: Double,
)

@JsonClass(generateAdapter = false)
data class SessionConfigDto(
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

@JsonClass(generateAdapter = false)
data class SessionStatusDto(val active: Boolean, val expiresAtEpochMs: Long)
