package pion.tech.pionbase.feature.gamevpn.data

import okhttp3.Interceptor
import okhttp3.Response

internal class GameVpnAuthInterceptor(
    private val token: String,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val request = if (token.isBlank()) {
            original
        } else {
            original.newBuilder()
                .header("Authorization", "Bearer $token")
                .build()
        }
        return chain.proceed(request)
    }
}

