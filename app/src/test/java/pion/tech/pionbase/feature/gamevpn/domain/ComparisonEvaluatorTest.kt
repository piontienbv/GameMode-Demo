package pion.tech.pionbase.feature.gamevpn.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import pion.tech.pionbase.feature.gamevpn.model.NetworkMetrics
import pion.tech.pionbase.feature.gamevpn.model.NetworkVerdict

class ComparisonEvaluatorTest {
    @Test fun improved() = assertVerdict(NetworkVerdict.IMPROVED, metric(100.0, 20.0, .02), metric(85.0, 15.0, .01))
    @Test fun slightlyImproved() = assertVerdict(NetworkVerdict.SLIGHTLY_IMPROVED, metric(100.0, 20.0, .02), metric(96.0, 18.0, .015))
    @Test fun similar() = assertVerdict(NetworkVerdict.SIMILAR, metric(100.0, 20.0, .01), metric(99.0, 20.0, .01))
    @Test fun worse() = assertVerdict(NetworkVerdict.WORSE, metric(100.0, 20.0, .01), metric(116.0, 20.0, .01))
    @Test fun inconclusiveOnDifferentTarget() = assertVerdict(NetworkVerdict.INCONCLUSIVE, metric(100.0, 20.0, .01), metric(80.0, 10.0, 0.0, target = "other"))

    private fun assertVerdict(expected: NetworkVerdict, before: NetworkMetrics, after: NetworkMetrics) =
        assertEquals(expected, ComparisonEvaluator.evaluate(before, after).verdict)
    private fun metric(rtt: Double, jitter: Double, loss: Double, target: String = "edge") =
        NetworkMetrics(target, 10, 10, rtt, jitter, loss, "wifi", 1)
}
