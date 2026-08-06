package pion.tech.pionbase.feature.gamevpn.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import pion.tech.pionbase.feature.gamevpn.model.GameApp

object LocalGameCatalog {
    fun load(context: Context): List<GameApp> {
        val suggested = listOf(
            Triple("mobile-legends", "Mobile Legends", "com.mobile.legends"),
            Triple("pubg", "PUBG Mobile", "com.tencent.ig"),
            Triple("codm", "Call of Duty Mobile", "com.activision.callofduty.shooter"),
        ).map { (id, name, packageName) ->
            GameApp(id, name, packageName, isInstalled(context, packageName))
        }
        val launchable = context.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            PackageManager.MATCH_ALL,
        ).asSequence()
            .map { it.activityInfo.applicationInfo }
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName }
            .take(12)
            .map {
                GameApp(
                    id = "local-${it.packageName}",
                    displayName = context.packageManager.getApplicationLabel(it).toString(),
                    packageName = it.packageName,
                    installed = true,
                )
            }
            .toList()
        return (suggested + launchable).distinctBy(GameApp::packageName)
    }

    private fun isInstalled(context: Context, packageName: String): Boolean = try {
        context.packageManager.getApplicationInfo(packageName, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }
}

