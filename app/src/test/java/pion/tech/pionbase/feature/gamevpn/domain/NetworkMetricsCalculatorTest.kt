package pion.tech.pionbase.feature.gamevpn.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkMetricsCalculatorTest {
    @Test fun `median jitter and loss use only ten statistical samples`() {
        val metrics = NetworkMetricsCalculator.calculate(
            "sg", listOf(10.0, 12.0, null, 16.0, 18.0, 20.0, 22.0, 24.0, null, 28.0), "wifi", 1,
        )
        assertEquals(10, metrics.totalSamples)
        assertEquals(8, metrics.successfulSamples)
        assertEquals(19.0, metrics.medianRttMs!!, 0.001)
        assertEquals(2.0, metrics.jitterMs!!, 0.001)
        assertEquals(.2, metrics.lossRatio, 0.001)
    }
}
