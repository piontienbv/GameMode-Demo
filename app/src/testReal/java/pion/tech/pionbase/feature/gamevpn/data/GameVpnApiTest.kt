package pion.tech.pionbase.feature.gamevpn.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import pion.tech.pionbase.feature.gamevpn.model.CreateSessionRequest
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

class GameVpnApiTest {
    private lateinit var server: MockWebServer
    private lateinit var api: GameVpnApi

    @Before fun setUp() {
        server = MockWebServer().also { it.start() }
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GameVpnApi::class.java)
    }

    @After fun tearDown() = server.shutdown()

    @Test fun `games endpoint parses dto and uses expected path`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""[{"id":"g","displayName":"Game","packageName":"com.game"}]"""))
        assertEquals("com.game", api.games().single().packageName)
        assertEquals("/v1/games", server.takeRequest().path)
    }

    @Test fun `session provider rejects invalid backend configuration`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(
            """{"sessionId":"s","serverPublicKey":"bad","endpointHost":"bad host","endpointPort":70000,"clientAddresses":[],"allowedIps":[],"dnsServers":[],"gamePackageName":"com.game","expiresAtEpochMs":1}""",
        ))
        try {
            RetrofitTunnelSessionProvider(api).createSession(CreateSessionRequest("com.game", "sg", "public"))
            fail("Expected invalid configuration")
        } catch (_: IllegalArgumentException) {
            Unit
        }
    }

    @Test fun `auth interceptor attaches configured bearer token`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("[]"))
        val requestApi = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(OkHttpClient.Builder().addInterceptor(GameVpnAuthInterceptor("lab-token")).build())
            .addConverterFactory(
                MoshiConverterFactory.create(
                    Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build(),
                ),
            )
            .build()
            .create(GameVpnApi::class.java)

        runTest { requestApi.games() }

        assertEquals("Bearer lab-token", server.takeRequest().getHeader("Authorization"))
    }
}
