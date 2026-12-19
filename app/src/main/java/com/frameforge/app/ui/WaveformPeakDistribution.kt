package com.frameforge.app.ui

/**
 * Redistributes decoded PCM chunk peaks over the visible waveform timeline.
 *
 * Each source chunk is assigned to the output bucket covering the same relative
 * time interval. Max aggregation preserves short transients without allowing
 * samples from the beginning of an unknown-duration file to fill only bucket 0.
 */
internal fun distributeWaveformPeaks(sourcePeaks: List<Float>, bucketCount: Int): FloatArray {
    require(bucketCount > 0) { "bucketCount must be positive" }
    val result = FloatArray(bucketCount)
    if (sourcePeaks.isEmpty()) return result

    sourcePeaks.forEachIndexed { index, peak ->
        val firstBucket = (index.toLong() * bucketCount / sourcePeaks.size)
            .toInt().coerceIn(0, bucketCount - 1)
        val nextBoundary = ((index + 1L) * bucketCount / sourcePeaks.size)
            .toInt().coerceAtLeast(firstBucket + 1)
            .coerceAtMost(bucketCount)
        // Decoder float PCM may contain NaN or infinity for malformed streams.
        // Treat non-finite values as silence so one bad sample cannot poison normalization.
        val amplitude = if (peak.isFinite()) peak.coerceIn(0f, 1f) else 0f
        for (bucket in firstBucket until nextBoundary) {
            result[bucket] = maxOf(result[bucket], amplitude)
        }
    }
    return result
}
