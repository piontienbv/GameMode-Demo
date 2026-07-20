package pion.tech.pionbase.feature.gamevpn.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pion.tech.pionbase.feature.gamevpn.data.DeterministicNetworkProbe
import pion.tech.pionbase.feature.gamevpn.data.InMemoryGameVpnRepository
import pion.tech.pionbase.feature.gamevpn.data.MockTunnelSessionProvider
import pion.tech.pionbase.feature.gamevpn.domain.GameVpnRepository
import pion.tech.pionbase.feature.gamevpn.domain.NetworkProbe
import pion.tech.pionbase.feature.gamevpn.domain.TunnelController
import pion.tech.pionbase.feature.gamevpn.domain.TunnelKeyExchange
import pion.tech.pionbase.feature.gamevpn.domain.TunnelSessionProvider
import pion.tech.pionbase.feature.gamevpn.vpn.MockTunnelController
import pion.tech.pionbase.feature.gamevpn.vpn.MockTunnelKeyExchange
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class GameVpnFlavorModule {
    @Binds @Singleton abstract fun repository(value: InMemoryGameVpnRepository): GameVpnRepository
    @Binds @Singleton abstract fun sessionProvider(value: MockTunnelSessionProvider): TunnelSessionProvider
    @Binds @Singleton abstract fun networkProbe(value: DeterministicNetworkProbe): NetworkProbe
    @Binds @Singleton abstract fun tunnelController(value: MockTunnelController): TunnelController
    @Binds @Singleton abstract fun keyExchange(value: MockTunnelKeyExchange): TunnelKeyExchange
}
