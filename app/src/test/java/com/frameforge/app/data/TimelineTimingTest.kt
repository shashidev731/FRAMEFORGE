package com.frameforge.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineTimingTest {
    private fun clip(
        id: String,
        position: Int,
        durationMs: Long,
        trimStartMs: Long = 0L,
        trimEndMs: Long? = null,
        gapBeforeMs: Long = 0L,
        speed: Float = 1.0f
    ) = TimelineClipEntity(
        clipId = id,
        projectId = "project",
        mediaUri = "content://media/$id",
        displayName = id,
        mimeType = "video/mp4",
        trackIndex = 0,
        position = position,
        trimStartMs = trimStartMs,
        trimEndMs = trimEndMs,
        durationMs = durationMs,
        gapBeforeMs = gapBeforeMs,
        speed = speed,
        createdAt = 1L
    )

    @Test
    fun offsetsFollowClipOrderAndVisibleTrimDuration() {
        val clips = listOf(
            clip("second", position = 1, durationMs = 9000L, trimStartMs = 1000L, trimEndMs = 6000L),
            clip("first", position = 0, durationMs = 4000L)
        )

        val result = withSequentialTimelineOffsets(clips)

        assertEquals(listOf("first", "second"), result.map { it.clipId })
        assertEquals(listOf(0L, 4000L), result.map { it.timelineStartMs })
    }

    @Test
    fun matchingAdjacentFadeLengthsOverlapTheNextClip() {
        val clips = listOf(
            clip("first", 0, 4_000L).copy(videoFadeOutMs = 1_000L),
            clip("second", 1, 3_000L).copy(videoFadeInMs = 1_000L)
        )

        val result = withSequentialTimelineOffsets(clips)

        assertEquals(listOf(0L, 3_000L), result.map { it.timelineStartMs })
        assertEquals(6_000L, saturatingTimelineEndMs(result.last().timelineStartMs, effectiveClipDurationMs(result.last())))
    }

    @Test
    fun crossfadeUsesTheShorterNormalizedFadeAndRespectsExplicitGaps() {
        val clips = listOf(
            clip("first", 0, 4_000L).copy(videoFadeOutMs = 1_500L),
            clip("second", 1, 3_000L).copy(videoFadeInMs = 800L),
            clip("third", 2, 2_000L, gapBeforeMs = 500L).copy(videoFadeInMs = 800L)
        )

        val result = withSequentialTimelineOffsets(clips)

        assertEquals(listOf(0L, 3_200L, 6_700L), result.map { it.timelineStartMs })
    }

    @Test
    fun unknownDurationDoesNotInventTimelineLength() {
        val clips = listOf(
            clip("unknown", position = 0, durationMs = 0L),
            clip("known", position = 1, durationMs = 2500L)
        )

        val result = withSequentialTimelineOffsets(clips)

        assertEquals(listOf(0L, 0L), result.map { it.timelineStartMs })
    }

    @Test
    fun explicitGapIsIncludedBeforeClipAndPreservedOnReflow() {
        val clips = listOf(
            clip("first", position = 0, durationMs = 3000L),
            clip("second", position = 1, durationMs = 2000L, gapBeforeMs = 1500L),
            clip("third", position = 2, durationMs = 1000L)
        )

        val result = withSequentialTimelineOffsets(clips)

        assertEquals(listOf(0L, 4500L, 6500L), result.map { it.timelineStartMs })
    }

    @Test
    fun trimStartAndEndDetermineVisibleDuration() {
        val clips = listOf(
            clip("trimmed", position = 0, durationMs = 10000L, trimStartMs = 2000L, trimEndMs = 7000L),
            clip("next", position = 1, durationMs = 1000L)
        )

        val result = withSequentialTimelineOffsets(clips)

        assertEquals(0L, result[0].timelineStartMs)
        assertEquals(5000L, result[1].timelineStartMs)
    }
    @Test
    fun movingClipToArbitraryPositionReordersAndReflowsOffsets() {
        val clips = listOf(
            clip("first", 0, 3000L),
            clip("middle", 1, 4000L, trimStartMs = 500L, trimEndMs = 2500L, gapBeforeMs = 1000L),
            clip("last", 2, 2000L, gapBeforeMs = 500L)
        )

        val result = reorderTimelineClips(clips, movingClipId = "last", requestedPosition = 0)

        assertEquals(listOf("last", "first", "middle"), result.map { it.clipId })
        assertEquals(listOf(500L, 2500L, 6500L), result.map { it.timelineStartMs })
        assertEquals(500L, result.first().gapBeforeMs)
        assertEquals(1000L, result.last().gapBeforeMs)
        assertEquals(500L, result.last().trimStartMs)
        assertEquals(2500L, result.last().trimEndMs)
    }

    @Test
    fun arbitraryMoveClampsTargetAndKeepsOtherTrackOutOfResult() {
        val clips = listOf(
            clip("a", 0, 1000L),
            clip("b", 1, 1000L),
            clip("c", 2, 1000L)
        )

        val result = reorderTimelineClips(clips, movingClipId = "a", requestedPosition = 99)

        assertEquals(listOf("b", "c", "a"), result.map { it.clipId })
        assertEquals(listOf(0L, 1000L, 2000L), result.map { it.timelineStartMs })
    }

    @Test
    fun trimBoundsAreClampedToSourceDuration() {
        val media = clip("invalid", 0, 5000L, trimStartMs = 9000L, trimEndMs = 12000L)
        assertEquals(5000L, normalizedClipTrimStartMs(media))
        assertEquals(5000L, normalizedClipTrimEndMs(media))
        assertEquals(0L, visibleClipDurationMs(media))
    }

    @Test
    fun negativeTrimStartAndOversizedTrimEndAreNormalized() {
        val media = clip("edge", 0, 5000L, trimStartMs = -200L, trimEndMs = 9000L)
        assertEquals(0L, normalizedClipTrimStartMs(media))
        assertEquals(5000L, normalizedClipTrimEndMs(media))
        assertEquals(5000L, visibleClipDurationMs(media))
    }

    @Test
    fun negativeGapIsNormalizedToZero() {
        val clips = listOf(
            clip("first", 0, 1200L, gapBeforeMs = -500L),
            clip("second", 1, 800L, gapBeforeMs = -100L)
        )
        val result = withSequentialTimelineOffsets(clips)
        assertEquals(listOf(0L, 1200L), result.map { it.timelineStartMs })
    }

    @Test
    fun timelineOffsetSaturatesInsteadOfOverflowing() {
        val clips = listOf(
            clip("first", 0, Long.MAX_VALUE),
            clip("second", 1, 1000L, gapBeforeMs = Long.MAX_VALUE)
        )
        val result = withSequentialTimelineOffsets(clips)
        assertEquals(Long.MAX_VALUE, result[1].timelineStartMs)
    }

    @Test
    fun unknownClipMoveReturnsNormalizedOriginalOrder() {
        val clips = listOf(clip("a", 0, 1000L), clip("b", 1, 2000L))
        val result = reorderTimelineClips(clips, movingClipId = "missing", requestedPosition = 0)
        assertEquals(listOf("a", "b"), result.map { it.clipId })
        assertEquals(listOf(0L, 1000L), result.map { it.timelineStartMs })
    }


    @Test
    fun arbitraryMoveClampsNegativeTargetToFirstPosition() {
        val clips = listOf(
            clip("one", 0, 1000L, gapBeforeMs = 250L),
            clip("two", 1, 2000L, trimStartMs = 500L, trimEndMs = 1500L, gapBeforeMs = 750L),
            clip("three", 2, 3000L, gapBeforeMs = 100L)
        )

        val result = reorderTimelineClips(clips, movingClipId = "three", requestedPosition = -20)

        assertEquals(listOf("three", "one", "two"), result.map { it.clipId })
        assertEquals(listOf(100L, 3350L, 5100L), result.map { it.timelineStartMs })
        assertEquals(listOf(0, 1, 2), result.map { it.position })
        assertEquals(500L, result.last().trimStartMs)
        assertEquals(1500L, result.last().trimEndMs)
    }

    @Test
    fun singleClipMoveNormalizesTimelineStartWithoutChangingClipFields() {
        val single = clip("only", position = 7, durationMs = 5000L, trimStartMs = 1000L, trimEndMs = 4000L, gapBeforeMs = 300L)
            .copy(timelineStartMs = 9999L)

        val result = reorderTimelineClips(listOf(single), movingClipId = "only", requestedPosition = 100)

        assertEquals(7, result.single().position)
        assertEquals(300L, result.single().timelineStartMs)
        assertEquals(1000L, result.single().trimStartMs)
        assertEquals(4000L, result.single().trimEndMs)
        assertEquals(300L, result.single().gapBeforeMs)
    }

    @Test
    fun accumulatedVisibleDurationsSaturateAtLongMaxValue() {
        val clips = listOf(
            clip("first", 0, Long.MAX_VALUE),
            clip("second", 1, 500L),
            clip("third", 2, 1000L)
        )

        val result = withSequentialTimelineOffsets(clips)

        assertEquals(listOf(0L, Long.MAX_VALUE, Long.MAX_VALUE), result.map { it.timelineStartMs })
    }

    @Test
    fun gapAdditionSaturatesBeforeVisibleDurationIsAdded() {
        val clips = listOf(
            clip("first", 0, 100L),
            clip("second", 1, Long.MAX_VALUE, gapBeforeMs = Long.MAX_VALUE)
        )

        val result = withSequentialTimelineOffsets(clips)

        assertEquals(listOf(0L, Long.MAX_VALUE), result.map { it.timelineStartMs })
    }

    @Test
    fun emptyTimelineProducesEmptyResult() {
        assertEquals(emptyList<TimelineClipEntity>(), withSequentialTimelineOffsets(emptyList()))
    }

    @Test
    fun zeroVisibleDurationClipOnlyContributesItsGap() {
        val clips = listOf(
            clip("empty", 0, 4000L, trimStartMs = 2000L, trimEndMs = 2000L, gapBeforeMs = 300L),
            clip("next", 1, 1500L, gapBeforeMs = 700L)
        )

        val result = withSequentialTimelineOffsets(clips)

        assertEquals(listOf(300L, 1000L), result.map { it.timelineStartMs })
        assertEquals(0L, visibleClipDurationMs(result.first()))
    }

    @Test
    fun speedChangesEffectiveDurationAndFollowingClipOffset() {
        val clips = listOf(
            clip("slow", 0, 4000L, speed = 0.5f),
            clip("fast", 1, 4000L, speed = 2.0f)
        )

        val result = withSequentialTimelineOffsets(clips)

        assertEquals(8000L, effectiveClipDurationMs(result[0]))
        assertEquals(8000L, result[1].timelineStartMs)
        assertEquals(2000L, effectiveClipDurationMs(result[1]))
    }

    @Test
    fun fractionalSpeedRoundsTimelineDurationUpToAvoidOverlap() {
        val media = clip("fractional", 0, 1000L, speed = 0.75f)

        assertEquals(1334L, effectiveClipDurationMs(media))
    }

    @Test
    fun splitPlayheadMapsBackToSourceTimeAtPlaybackSpeed() {
        val media = clip("slow", 0, 10000L, trimStartMs = 2000L, trimEndMs = 8000L, speed = 0.5f)
            .copy(timelineStartMs = 1000L)

        assertEquals(3500L, sourceTimeAtTimelinePositionMs(media, 4000L))
        assertEquals(true, isTimelinePositionInsideClip(media, 4000L))
        assertEquals(false, isTimelinePositionInsideClip(media, 13000L))
    }

    @Test
    fun invalidPersistedSpeedFallsBackToNormalPlayback() {
        val media = clip("invalid-speed", 0, 1200L, speed = Float.NaN)

        assertEquals(1200L, effectiveClipDurationMs(media))
        assertEquals(1.0f, normalizedClipSpeed(media.speed))
    }
    @Test
    fun negativePersistedTimelineStartIsNormalizedForPlayheadMapping() {
        val media = clip("negative-start", 0, 5_000L, trimStartMs = 500L, trimEndMs = 4_500L)
            .copy(timelineStartMs = -2_000L)

        assertEquals(1_500L, sourceTimeAtTimelinePositionMs(media, 1_000L))
        assertEquals(false, isTimelinePositionInsideClip(media, 0L))
        assertEquals(true, isTimelinePositionInsideClip(media, 1_000L))
    }

}
