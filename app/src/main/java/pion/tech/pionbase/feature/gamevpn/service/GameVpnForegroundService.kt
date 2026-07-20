package pion.tech.pionbase.feature.gamevpn.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import pion.tech.pionbase.R
import pion.tech.pionbase.feature.gamevpn.domain.TunnelController
import javax.inject.Inject

@AndroidEntryPoint
class GameVpnForegroundService : Service() {
    @Inject lateinit var tunnelController: TunnelController
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var statisticsJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Game VPN connection", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> serviceScope.launch {
                tunnelController.disconnect()
                stopSelf()
            }
            else -> showNotification(intent)
        }
        return START_NOT_STICKY
    }

    private fun showNotification(intent: Intent?) {
        if (statisticsJob == null) {
            statisticsJob = serviceScope.launch {
                tunnelController.statistics.catch { error -> if (error is CancellationException) throw error }.collect()
            }
        }
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, GameVpnForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val game = intent?.getStringExtra(EXTRA_GAME).orEmpty()
        val server = intent?.getStringExtra(EXTRA_SERVER).orEmpty()
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Game VPN · $game")
            .setContentText(server)
            .setOngoing(true)
            .setUsesChronometer(true)
            .setWhen(System.currentTimeMillis() - SystemClock.elapsedRealtime())
            .addAction(0, "Stop", stopIntent)
            .build()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
    }

    override fun onDestroy() { statisticsJob = null; serviceScope.cancel(); super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "pion.tech.pionbase.gamevpn.START"
        const val ACTION_STOP = "pion.tech.pionbase.gamevpn.STOP"
        const val EXTRA_GAME = "game"
        const val EXTRA_SERVER = "server"
        private const val CHANNEL_ID = "game_vpn"
        private const val NOTIFICATION_ID = 7182
    }
}
