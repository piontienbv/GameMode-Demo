package pion.tech.pionbase.feature.gamevpn.domain

import pion.tech.pionbase.feature.gamevpn.model.NetworkMetrics

object NetworkMetricsCalculator {
    fun calculate(
        targetId: String,
        samplesMs: List<Double?>,
        networkId: String,
        measuredAtEpochMs: Long,
        tunnelStable: Boolean = true,
    ): NetworkMetrics {
        val successes = samplesMs.filterNotNull().filter { it >= 0.0 && it.isFinite() }
        val median = median(successes)
        val consecutiveDifferences = samplesMs.zipWithNext()
            .mapNotNull { (first, second) ->
                if (first != null && second != null && first >= 0 && second >= 0) kotlin.math.abs(second - first) else null
            }
        return NetworkMetrics(
            targetId = targetId,
            totalSamples = samplesMs.size,
            successfulSamples = successes.size,
            medianRttMs = median,
            jitterMs = median(consecutiveDifferences),
            lossRatio = if (samplesMs.isEmpty()) 1.0 else (samplesMs.size - successes.size).toDouble() / samplesMs.size,
            underlyingNetworkId = networkId,
            measuredAtEpochMs = measuredAtEpochMs,
            tunnelStable = tunnelStable,
        )
    }

    internal fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[middle - 1] + sorted[middle]) / 2.0 else sorted[middle]
    }
}
