package pion.tech.pionbase.feature.gamevpn.domain

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import pion.tech.pionbase.feature.gamevpn.model.HandoverAttempt
import pion.tech.pionbase.feature.gamevpn.model.NetworkTransport
import pion.tech.pionbase.feature.gamevpn.model.PhysicalNetwork
import pion.tech.pionbase.feature.gamevpn.model.PhysicalNetworkState
import pion.tech.pionbase.feature.gamevpn.model.ProbeTarget
import pion.tech.pionbase.feature.gamevpn.model.TunnelState
import pion.tech.pionbase.feature.gamevpn.model.TunnelStatistics
import pion.tech.pionbase.feature.gamevpn.model.WireGuardSessionConfig

@OptIn(ExperimentalCoroutinesApi::class)
class TunnelHandoverRuntimeTest {
    @Test
    fun `wifi to cellular is delivered once after debounce`() = runTest {
        val monitor = FakeMonitor(wifiState())
        val controller = FakeController()
        val runtime = TunnelHandoverRuntime(monitor, FakePreferences(true), controller)
        val job = launch { runtime.run() }

        advanceTimeBy(751)
        runCurrent()
        monitor.mutable.value = cellularState()
        advanceTimeBy(751)
        runCurrent()

        assertEquals(2, controller.changes.size)
        assertEquals(NetworkTransport.WIFI, controller.changes.last().first?.transport)
        assertEquals(NetworkTransport.CELLULAR, controller.changes.last().second?.transport)
        job.cancel()
    }

    @Test
    fun `network flap inside debounce emits only the stable network`() = runTest {
        val monitor = FakeMonitor(wifiState())
        val controller = FakeController()
        val runtime = TunnelHandoverRuntime(monitor, FakePreferences(true), controller)
        val job = launch { runtime.run() }

        advanceTimeBy(200)
        monitor.mutable.value = PhysicalNetworkState()
        advanceTimeBy(200)
        monitor.mutable.value = cellularState()
        advanceTimeBy(751)
        runCurrent()

        assertEquals(1, controller.changes.size)
        assertEquals(NetworkTransport.CELLULAR, controller.changes.single().second?.transport)
        job.cancel()
    }

    @Test
    fun `no validated network invokes timeout after thirty seconds`() = runTest {
        val monitor = FakeMonitor(wifiState())
        val controller = FakeController()
        val runtime = TunnelHandoverRuntime(monitor, FakePreferences(true), controller)
        val job = launch { runtime.run() }

        advanceTimeBy(751)
        monitor.mutable.value = PhysicalNetworkState()
        advanceTimeBy(751)
        runCurrent()
        assertEquals(0, controller.timeouts)

        advanceTimeBy(30_000)
        runCurrent()
        assertEquals(1, controller.timeouts)
        job.cancel()
    }

    private class FakeMonitor(initial: PhysicalNetworkState) : PhysicalNetworkMonitor {
        val mutable = MutableStateFlow(initial)
        override val states: Flow<PhysicalNetworkState> = mutable
    }

    private class FakePreferences(allowed: Boolean) : GameVpnPreferences {
        override val allowCellularHandover: Flow<Boolean> = MutableStateFlow(allowed)
        override suspend fun setAllowCellularHandover(allowed: Boolean) = Unit
    }

    private class FakeController : TunnelController {
        override val state: StateFlow<TunnelState> =
            MutableStateFlow<TunnelState>(TunnelState.Connected("session", 1)).asStateFlow()
        override val statistics: Flow<TunnelStatistics> = MutableStateFlow(TunnelStatistics())
        override val physicalNetwork: StateFlow<PhysicalNetwork?> =
            MutableStateFlow<PhysicalNetwork?>(null).asStateFlow()
        override val handoverDiagnostics: StateFlow<List<HandoverAttempt>> =
            MutableStateFlow<List<HandoverAttempt>>(emptyList()).asStateFlow()
        val changes = mutableListOf<Pair<PhysicalNetwork?, PhysicalNetwork?>>()
        var timeouts = 0

        override suspend fun connect(
            config: WireGuardSessionConfig,
            recoveryTarget: ProbeTarget,
            diagnosticsEnabled: Boolean,
        ) = Unit

        override suspend fun onPhysicalNetworkChanged(
            previous: PhysicalNetwork?,
            current: PhysicalNetwork?,
            allowCellularHandover: Boolean,
        ) {
            changes += previous to current
        }

        override suspend fun onNoNetworkTimeout() {
            timeouts++
        }

        override suspend fun forceLocalRecovery() = Unit
        override suspend fun disconnect() = Unit
    }

    private companion object {
        fun wifiState() = state("wifi", NetworkTransport.WIFI, metered = false)
        fun cellularState() = state("cell", NetworkTransport.CELLULAR, metered = true)
        fun state(
            id: String,
            transport: NetworkTransport,
            metered: Boolean,
        ): PhysicalNetworkState {
            val network = PhysicalNetwork(id, transport, validated = true, metered = metered)
            return PhysicalNetworkState(network, listOf(network), 1)
        }
    }
}
