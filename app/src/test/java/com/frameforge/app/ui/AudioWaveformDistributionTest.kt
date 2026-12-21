package com.frameforge.app.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioWaveformDistributionTest {
    @Test fun emptyInputProducesStableSilentBuckets() {
        assertArrayEquals(FloatArray(4), distributeWaveformPeaks(emptyList(), 4), 0f)
    }

    @Test fun shortInputRetainsPeaksAcrossVisibleBuckets() {
        assertArrayEquals(floatArrayOf(0.1f, 0.8f, 0.2f), distributeWaveformPeaks(listOf(0.1f, 0.8f, 0.2f), 3), 0.0001f)
    }

    @Test fun transientPeakRemainsInItsTimeRegion() {
        val result = distributeWaveformPeaks(List(100) { if (it == 73) 1f else 0.1f }, 10)
        assertEquals(1f, result[7], 0f)
        assertEquals(0.1f, result[6], 0f)
        assertEquals(0.1f, result[8], 0f)
    }

    @Test fun nonFinitePeaksAreTreatedAsSilence() {
        assertArrayEquals(
            floatArrayOf(0.4f, 0f, 0f, 0.7f),
            distributeWaveformPeaks(listOf(0.4f, Float.NaN, Float.POSITIVE_INFINITY, 0.7f), 4),
            0.0001f
        )
    }

    @Test fun outOfRangePeaksAreClamped() {
        assertArrayEquals(
            floatArrayOf(0f, 1f),
            distributeWaveformPeaks(listOf(-2f, 3f), 2),
            0f
        )
    }

    @Test fun decodedPcmSamplesSanitizeNonFiniteValues() {
        assertEquals(0f, sanitizeWaveformAmplitude(Float.NaN), 0f)
        assertEquals(0f, sanitizeWaveformAmplitude(Float.POSITIVE_INFINITY), 0f)
        assertEquals(0f, sanitizeWaveformAmplitude(Float.NEGATIVE_INFINITY), 0f)
        assertEquals(0.6f, sanitizeWaveformAmplitude(0.6f), 0f)
    }

    @Test fun decodedPcmSamplesClampOutOfRangeValues() {
        assertEquals(0f, sanitizeWaveformAmplitude(-1f), 0f)
        assertEquals(1f, sanitizeWaveformAmplitude(2f), 0f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsZeroBuckets() {
        distributeWaveformPeaks(listOf(0.5f), 0)
    }
}
