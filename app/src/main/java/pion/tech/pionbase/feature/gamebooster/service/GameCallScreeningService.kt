package pion.tech.pionbase.feature.gamebooster.service

import android.telecom.Call
import android.telecom.CallScreeningService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import pion.tech.pionbase.feature.gamebooster.data.GameModeRepository
import javax.inject.Inject

@AndroidEntryPoint
class GameCallScreeningService : CallScreeningService() {
    @Inject
    lateinit var gameModeRepository: GameModeRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onScreenCall(callDetails: Call.Details) {
        serviceScope.launch {
            val settings = withTimeoutOrNull(STATE_READ_TIMEOUT_MS) {
                gameModeRepository.currentSettings()
            }
            val shouldReject =
                shouldRejectIncomingCall(
                    settings = settings,
                    isIncoming = callDetails.callDirection == Call.Details.DIRECTION_INCOMING,
                )

            val response =
                CallResponse.Builder()
                    .setDisallowCall(shouldReject)
                    .setRejectCall(shouldReject)
                    .setSkipNotification(shouldReject)
                    .build()
            respondToCall(callDetails, response)
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val STATE_READ_TIMEOUT_MS = 3_000L
    }
}
