package pion.tech.pionbase.feature.gamevpn.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pion.tech.pionbase.feature.gamevpn.model.NetworkTransport
import pion.tech.pionbase.feature.gamevpn.model.PhysicalNetwork

class PhysicalNetworkSelectorTest {
    @Test
    fun `validated wifi is preferred over validated cellular`() {
        val selected = PhysicalNetworkSelector.select(
            listOf(
                PhysicalNetwork("cell", NetworkTransport.CELLULAR, true, true),
                PhysicalNetwork("wifi", NetworkTransport.WIFI, true, false),
            ),
        )

        assertEquals("wifi", selected.active?.id)
    }

    @Test
    fun `unvalidated wifi is ignored`() {
        val selected = PhysicalNetworkSelector.select(
            listOf(
                PhysicalNetwork("wifi", NetworkTransport.WIFI, false, false),
                PhysicalNetwork("cell", NetworkTransport.CELLULAR, true, true),
            ),
        )

        assertEquals("cell", selected.active?.id)
        assertEquals(1, selected.available.size)
    }

    @Test
    fun `no validated physical networks selects none`() {
        val selected = PhysicalNetworkSelector.select(
            listOf(PhysicalNetwork("wifi", NetworkTransport.WIFI, false, false)),
        )

        assertNull(selected.active)
    }
}
