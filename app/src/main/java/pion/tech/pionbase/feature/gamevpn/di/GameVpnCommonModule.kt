package pion.tech.pionbase.feature.gamevpn.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pion.tech.pionbase.feature.gamevpn.domain.BoostSessionCoordinator
import pion.tech.pionbase.feature.gamevpn.domain.DefaultBoostSessionCoordinator
import pion.tech.pionbase.feature.gamevpn.data.AndroidPhysicalNetworkMonitor
import pion.tech.pionbase.feature.gamevpn.data.GameVpnPreferencesStore
import pion.tech.pionbase.feature.gamevpn.domain.GameVpnPreferences
import pion.tech.pionbase.feature.gamevpn.domain.PhysicalNetworkMonitor
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class GameVpnCommonModule {
    @Binds @Singleton abstract fun coordinator(value: DefaultBoostSessionCoordinator): BoostSessionCoordinator
    @Binds @Singleton
    abstract fun physicalNetworkMonitor(
        value: AndroidPhysicalNetworkMonitor,
    ): PhysicalNetworkMonitor

    @Binds @Singleton
    abstract fun gameVpnPreferences(value: GameVpnPreferencesStore): GameVpnPreferences
}
