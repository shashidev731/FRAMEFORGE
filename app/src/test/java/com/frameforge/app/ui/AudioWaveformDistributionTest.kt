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

    @Test(expected = IllegalArgumentException::class)
    fun rejectsZeroBuckets() {
        distributeWaveformPeaks(listOf(0.5f), 0)
    }
}
