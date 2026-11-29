package com.frameforge.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineVideoTransitionsTest {
    private fun clip(
        clipId: String = "clip",
        projectId: String = "project",
        trackIndex: Int = 0,
        position: Int = 0,
        durationMs: Long = 4_000L,
        startMs: Long = 0L,
        gapBeforeMs: Long = 0L,
        speed: Float = 1f,
        fadeInMs: Long = 0L,
        fadeOutMs: Long = 0L
    ) = TimelineClipEntity(
        clipId = clipId,
        projectId = projectId,
        mediaUri = "content://media/$clipId",
        displayName = clipId,
        mimeType = "video/mp4",
        trackIndex = trackIndex,
        position = position,
        durationMs = durationMs,
        timelineStartMs = startMs,
        gapBeforeMs = gapBeforeMs,
        speed = speed,
        videoFadeInMs = fadeInMs,
        videoFadeOutMs = fadeOutMs,
        createdAt = 1L
    )

    @Test
    fun fadeInAndOutProduceExpectedOpacityAtTimelineBoundaries() {
        val value = clip(startMs = 1_000L, fadeInMs = 1_000L, fadeOutMs = 1_000L)
        assertEquals(0f, timelineClipVideoOpacity(value, 999L), 0f)
        assertEquals(0f, timelineClipVideoOpacity(value, 1_000L), 0f)
        assertEquals(0.5f, timelineClipVideoOpacity(value, 1_500L), 0.0001f)
        assertEquals(1f, timelineClipVideoOpacity(value, 2_000L), 0.0001f)
        assertEquals(1f, timelineClipVideoOpacity(value, 4_000L), 0.0001f)
        assertEquals(0.5f, timelineClipVideoOpacity(value, 4_500L), 0.0001f)
        assertEquals(0.001f, timelineClipVideoOpacity(value, 4_999L), 0.0001f)
        assertEquals(0f, timelineClipVideoOpacity(value, 5_000L), 0f)
    }

    @Test
    fun fadeLengthsAreClampedAndProportionallyShortenedWhenTheyOverlap() {
        assertEquals(0L to 0L, normalizedClipVideoFades(0L, 100L, 100L))
        assertEquals(0L to 1_000L, normalizedClipVideoFades(1_000L, -20L, 2_000L))
        assertEquals(500L to 500L, normalizedClipVideoFades(1_000L, 800L, 800L))
    }

    @Test
    fun playbackSpeedChangesFadeTimingInTimelineSpace() {
        val value = clip(durationMs = 4_000L, speed = 2f, fadeInMs = 500L, fadeOutMs = 500L)
        assertEquals(0f, timelineClipVideoOpacity(value, 0L), 0f)
        assertEquals(0.5f, timelineClipVideoOpacity(value, 250L), 0.0001f)
        assertEquals(1f, timelineClipVideoOpacity(value, 1_000L), 0.0001f)
        assertEquals(0.5f, timelineClipVideoOpacity(value, 1_750L), 0.0001f)
        assertEquals(0f, timelineClipVideoOpacity(value, 2_000L), 0f)
    }

    @Test
    fun crossfadeRequiresMatchingVisualTrackAndNoIncomingGap() {
        val outgoing = clip(clipId = "out", position = 0, fadeOutMs = 1_200L)
        val incoming = clip(clipId = "in", position = 1, fadeInMs = 900L)
        assertEquals(900L, timelineCrossfadeDurationMs(outgoing, incoming))
        assertEquals(0L, timelineCrossfadeDurationMs(outgoing, incoming.copy(gapBeforeMs = 200L)))
        assertEquals(0L, timelineCrossfadeDurationMs(outgoing, incoming.copy(trackIndex = 100)))
        assertEquals(0L, timelineCrossfadeDurationMs(outgoing, incoming.copy(projectId = "other")))
    }

    @Test
    fun crossfadeRequiresImmediatePositionNeighbors() {
        val outgoing = clip(clipId = "out", position = 0, fadeOutMs = 1_000L)
        val skipped = clip(clipId = "skipped", position = 2, startMs = 3_000L, fadeInMs = 1_000L)

        assertEquals(0L, timelineCrossfadeDurationMs(outgoing, skipped))
    }

    @Test
    fun compositorOnlySuppressesFadeOutWhenTheFullOverlapIsPersisted() {
        val outgoing = clip(
            clipId = "out",
            position = 0,
            durationMs = 4_000L,
            startMs = 0L,
            fadeOutMs = 1_000L
        )
        val incoming = clip(
            clipId = "in",
            position = 1,
            durationMs = 3_000L,
            startMs = 3_000L,
            fadeInMs = 1_000L
        )

        assertTrue(hasRenderableTimelineCrossfade(outgoing, incoming))
        assertFalse(hasRenderableTimelineCrossfade(outgoing, incoming.copy(timelineStartMs = 3_500L)))
        assertFalse(hasRenderableTimelineCrossfade(outgoing, incoming.copy(timelineStartMs = 4_000L)))
        assertFalse(hasRenderableTimelineCrossfade(outgoing, incoming.copy(position = 2)))
    }

    @Test
    fun suppressingOutgoingFadeKeepsTheNormalizedIncomingFadeLength() {
        val middle = clip(durationMs = 1_000L, fadeInMs = 800L, fadeOutMs = 800L)
        // The two configured fades normalize to 500 ms each. Suppressing the
        // outgoing ramp for a cross-dissolve must not lengthen the incoming ramp.
        assertEquals(0.5f, timelineClipVideoOpacity(middle, 250L, suppressFadeOutForCrossfade = true), 0.0001f)
    }

    @Test
    fun incomingLayerFadesOverAnOpaqueOutgoingLayer() {
        val outgoing = clip(clipId = "out", position = 0, fadeOutMs = 1_000L)
        val incoming = clip(clipId = "in", position = 1, startMs = 3_000L, fadeInMs = 1_000L)

        assertEquals(1f, timelineClipVideoOpacity(outgoing, 3_000L, suppressFadeOutForCrossfade = true), 0f)
        assertEquals(0f, timelineClipVideoOpacity(incoming, 3_000L), 0f)
        assertEquals(0.5f, timelineClipVideoOpacity(incoming, 3_500L), 0.0001f)
        assertEquals(1f, timelineClipVideoOpacity(incoming, 4_000L), 0.0001f)
    }
}
