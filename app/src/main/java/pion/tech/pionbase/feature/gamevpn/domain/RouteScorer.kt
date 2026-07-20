package pion.tech.pionbase.feature.gamevpn.domain

import pion.tech.pionbase.feature.gamevpn.model.EdgeNode
import pion.tech.pionbase.feature.gamevpn.model.FailureReason
import pion.tech.pionbase.feature.gamevpn.model.NetworkMetrics
import pion.tech.pionbase.feature.gamevpn.model.NodeAvailability
import pion.tech.pionbase.feature.gamevpn.model.NodeMeasurement
import pion.tech.pionbase.feature.gamevpn.model.RouteRecommendation
import kotlin.math.abs
import kotlin.math.max

object RouteScorer {
    fun score(node: EdgeNode, metrics: NetworkMetrics): NodeMeasurement {
        val infrastructureEligible = node.availability == NodeAvailability.AVAILABLE
        val reachable = metrics.successfulSamples > 0 && metrics.medianRttMs != null
        val base = (metrics.medianRttMs ?: 2_000.0) +
            (metrics.jitterMs ?: 1_000.0) * 2 +
            metrics.lossRatio * 400 + node.loadRatio.coerceIn(0.0, 1.0) * 100
        val score = base + if (metrics.successfulSamples * 2 < metrics.totalSamples) 1_000 else 0
        return NodeMeasurement(
            node = node,
            metrics = metrics,
            score = score,
            eligible = infrastructureEligible && reachable,
            failureReason = if (infrastructureEligible && reachable) null else FailureReason.NODE_UNREACHABLE,
        )
    }

    fun recommend(measurements: List<NodeMeasurement>): RouteRecommendation {
        val eligible = measurements.filter { it.eligible }
        val sorted = eligible.sortedWith { left, right -> compare(left, right) }
        return RouteRecommendation(sorted.firstOrNull(), measurements)
    }

    private fun compare(left: NodeMeasurement, right: NodeMeasurement): Int {
        val tolerance = max(5.0, minOf(left.score, right.score) * 0.05)
        if (abs(left.score - right.score) > tolerance) return left.score.compareTo(right.score)
        return compareValuesBy(
            left,
            right,
            { it.metrics.lossRatio },
            { it.metrics.jitterMs ?: Double.MAX_VALUE },
            { -it.metrics.successfulSamples },
            { it.metrics.medianRttMs ?: Double.MAX_VALUE },
        )
    }
}
