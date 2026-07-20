package pion.tech.pionbase.feature.gamevpn.vpn

import android.content.Context
import android.content.Intent
import android.net.VpnService

object VpnPermissionIntentFactory {
    fun create(context: Context): Intent? = VpnService.prepare(context)
}
