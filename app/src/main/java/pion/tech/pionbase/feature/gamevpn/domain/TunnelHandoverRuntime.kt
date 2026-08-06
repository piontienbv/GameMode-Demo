package pion.tech.pionbase.feature.gamevpn.domain

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import pion.tech.pionbase.feature.gamevpn.model.PhysicalNetwork
import javax.inject.Inject

class TunnelHandoverRuntime @Inject constructor(
    private val networkMonitor: PhysicalNetworkMonitor,
    private val preferences: GameVpnPreferences,
    private val tunnelController: TunnelController,
) {
    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    suspend fun run() {
        var previous: PhysicalNetwork? = null
        networkMonitor.states
            .distinctUntilChangedBy { it.active?.id }
            .transformLatest { state ->
                delay(NETWORK_DEBOUNCE_MS)
                emit(RuntimeEvent.NetworkChanged(previous, state.active))
                previous = state.active
                if (state.active == null) {
                    delay(NO_NETWORK_TIMEOUT_MS)
                    emit(RuntimeEvent.NoNetworkTimeout)
                }
            }
            .collect { event ->
                try {
                    when (event) {
                        is RuntimeEvent.NetworkChanged ->
                            tunnelController.onPhysicalNetworkChanged(
                                event.previous,
                                event.current,
                                preferences.allowCellularHandover.first(),
                            )
                        RuntimeEvent.NoNetworkTimeout ->
                            tunnelController.onNoNetworkTimeout()
                    }
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    tunnelController.onNoNetworkTimeout()
                }
            }
    }

    private sealed interface RuntimeEvent {
        data class NetworkChanged(
            val previous: PhysicalNetwork?,
            val current: PhysicalNetwork?,
        ) : RuntimeEvent

        data object NoNetworkTimeout : RuntimeEvent
    }

    private companion object {
        const val NETWORK_DEBOUNCE_MS = 750L
        const val NO_NETWORK_TIMEOUT_MS = 30_000L
    }
}
