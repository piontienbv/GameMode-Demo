package pion.tech.pionbase.feature.gamevpn.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import pion.tech.pionbase.feature.gamevpn.domain.GameVpnPreferences
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GameVpnPreferencesStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : GameVpnPreferences {
    override val allowCellularHandover: Flow<Boolean> =
        dataStore.data.map { preferences -> preferences[ALLOW_CELLULAR_HANDOVER] ?: false }

    override suspend fun setAllowCellularHandover(allowed: Boolean) {
        dataStore.edit { preferences -> preferences[ALLOW_CELLULAR_HANDOVER] = allowed }
    }

    private companion object {
        val ALLOW_CELLULAR_HANDOVER =
            booleanPreferencesKey("game_vpn_allow_cellular_handover")
    }
}
