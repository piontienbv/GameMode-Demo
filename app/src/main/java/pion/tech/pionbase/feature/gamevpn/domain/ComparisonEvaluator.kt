package pion.tech.pionbase.feature.gamevpn.domain

import pion.tech.pionbase.feature.gamevpn.model.ComparisonResult
import pion.tech.pionbase.feature.gamevpn.model.NetworkMetrics
import pion.tech.pionbase.feature.gamevpn.model.NetworkVerdict
import kotlin.math.max

object ComparisonEvaluator {
    fun evaluate(before: NetworkMetrics, after: NetworkMetrics): ComparisonResult {
        val rttChange = percentChange(before.medianRttMs, after.medianRttMs)
        val jitterChange = percentChange(before.jitterMs, after.jitterMs)
        val lossPoints = (after.lossRatio - before.lossRatio) * 100
        val inconclusive = before.targetId != after.targetId ||
            before.successfulSamples < 6 || after.successfulSamples < 6 ||
            before.lossRatio > .5 || after.lossRatio > .5 ||
            before.underlyingNetworkId != after.underlyingNetworkId ||
            !before.isValid || !after.isValid

        val verdict = if (inconclusive) {
            NetworkVerdict.INCONCLUSIVE
        } else {
            classify(before, after, rttChange, jitterChange, lossPoints)
        }
        return ComparisonResult(verdict, before, after, rttChange, jitterChange, lossPoints)
    }

    private fun classify(
        before: NetworkMetrics,
        after: NetworkMetrics,
        rttChange: Double?,
        jitterChange: Double?,
        lossPoints: Double,
    ): NetworkVerdict {
        val jitterIncreaseMs = (after.jitterMs ?: 0.0) - (before.jitterMs ?: 0.0)
        val worse = (rttChange ?: 0.0) > 15 || lossPoints >= 2 ||
            (jitterIncreaseMs >= max(5.0, (before.jitterMs ?: 0.0) * .25)) || !after.tunnelStable
        if (worse) return NetworkVerdict.WORSE

        val noSignificantRegression = (rttChange ?: 0.0) <= 5 && lossPoints < .5 && jitterIncreaseMs < 2
        val jitterReduction = (before.jitterMs ?: 0.0) - (after.jitterMs ?: 0.0)
        val improved = (rttChange ?: 0.0) <= -10 && noSignificantRegression &&
            (jitterReduction >= max(2.0, (before.jitterMs ?: 0.0) * .10) || lossPoints <= -.5)
        if (improved) return NetworkVerdict.IMPROVED

        val qualityBefore = quality(before)
        val qualityAfter = quality(after)
        val qualityReduction = if (qualityBefore > 0) (qualityBefore - qualityAfter) / qualityBefore else 0.0
        val improvements = listOf((rttChange ?: 0.0) < 0, jitterReduction > 0, lossPoints < 0).count { it }
        return if (qualityReduction >= .05 && improvements >= 2 && noSignificantRegression) {
            NetworkVerdict.SLIGHTLY_IMPROVED
        } else {
            NetworkVerdict.SIMILAR
        }
    }

    private fun quality(metrics: NetworkMetrics): Double =
        (metrics.medianRttMs ?: 2_000.0) + (metrics.jitterMs ?: 1_000.0) * 2 + metrics.lossRatio * 400

    private fun percentChange(before: Double?, after: Double?): Double? =
        if (before == null || after == null || before <= 0) null else (after - before) / before * 100
}
