package pion.tech.pionbase.feature.gamevpn.di

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import pion.tech.pionbase.BuildConfig
import pion.tech.pionbase.feature.gamevpn.data.GameVpnAuthInterceptor
import pion.tech.pionbase.feature.gamevpn.data.GameVpnApi
import pion.tech.pionbase.feature.gamevpn.data.RetrofitGameVpnRepository
import pion.tech.pionbase.feature.gamevpn.data.RetrofitTunnelSessionProvider
import pion.tech.pionbase.feature.gamevpn.data.UdpHttpsNetworkProbe
import pion.tech.pionbase.feature.gamevpn.domain.GameVpnRepository
import pion.tech.pionbase.feature.gamevpn.domain.NetworkProbe
import pion.tech.pionbase.feature.gamevpn.domain.TunnelController
import pion.tech.pionbase.feature.gamevpn.domain.TunnelKeyExchange
import pion.tech.pionbase.feature.gamevpn.domain.TunnelSessionProvider
import pion.tech.pionbase.feature.gamevpn.vpn.RealTunnelController
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class GameVpnFlavorModule {
    @Binds @Singleton abstract fun repository(value: RetrofitGameVpnRepository): GameVpnRepository
    @Binds @Singleton abstract fun sessionProvider(value: RetrofitTunnelSessionProvider): TunnelSessionProvider
    @Binds @Singleton abstract fun networkProbe(value: UdpHttpsNetworkProbe): NetworkProbe
    @Binds @Singleton abstract fun tunnelController(value: RealTunnelController): TunnelController
    @Binds @Singleton abstract fun keyExchange(value: RealTunnelController): TunnelKeyExchange

    companion object {
        @Provides @Singleton
        fun api(): GameVpnApi {
            val client = OkHttpClient.Builder()
                .addInterceptor(GameVpnAuthInterceptor(BuildConfig.GAME_VPN_API_TOKEN))
                .build() // Deliberately no body/header logger: tokens and keys are sensitive.
            val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
            return Retrofit.Builder()
                .baseUrl(BuildConfig.GAME_VPN_BASE_URL)
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(GameVpnApi::class.java)
        }
    }
}
