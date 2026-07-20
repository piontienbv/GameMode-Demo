package pion.tech.pionbase.feature.gamevpn.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pion.tech.pionbase.feature.gamevpn.model.EdgeNode
import pion.tech.pionbase.feature.gamevpn.model.NetworkMetrics
import pion.tech.pionbase.feature.gamevpn.model.ProbeProtocol
import pion.tech.pionbase.feature.gamevpn.model.ProbeTarget

class RouteScorerTest {
    @Test fun `score follows latency jitter loss load formula and penalizes fewer than half successes`() {
        val measurement = RouteScorer.score(node("a", .5), metrics("a", 4, 100.0, 10.0, .6))
        assertEquals(1_410.0, measurement.score, .001)
    }

    @Test fun `near tie prefers lower loss`() {
        val lowerLoss = RouteScorer.score(node("low", 0.0), metrics("low", 10, 52.0, 5.0, .01))
        val lowerRtt = RouteScorer.score(node("fast", 0.0), metrics("fast", 10, 50.0, 5.0, .02))
        assertEquals("low", RouteScorer.recommend(listOf(lowerRtt, lowerLoss)).recommended?.node?.id)
    }

    @Test fun `maintenance node is ineligible`() {
        val node = node("a", 0.0).copy(availability = pion.tech.pionbase.feature.gamevpn.model.NodeAvailability.MAINTENANCE)
        assertTrue(!RouteScorer.score(node, metrics("a", 10, 10.0, 1.0, 0.0)).eligible)
    }

    private fun node(id: String, load: Double) = EdgeNode(id, id, id, "SG", "127.0.0.1", 1, listOf(ProbeTarget(id, ProbeProtocol.UDP, "127.0.0.1", 1)), load)
    private fun metrics(id: String, successes: Int, rtt: Double, jitter: Double, loss: Double) =
        NetworkMetrics(id, 10, successes, rtt, jitter, loss, "wifi", 1)
}
