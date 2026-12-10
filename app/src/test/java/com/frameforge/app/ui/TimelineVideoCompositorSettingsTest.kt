package com.frameforge.app.ui

import com.frameforge.app.data.TimelineClipEntity
import com.frameforge.app.data.TimelineTrackGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimelineVideoCompositorSettingsTest {
    private fun clip(id: String, trackIndex: Int, position: Int, startMs: Long = position * 1_000L) =
        TimelineClipEntity(
            clipId = id,
            projectId = "project",
            mediaUri = "content://media/$id",
            displayName = id,
            mimeType = "video/mp4",
            trackIndex = trackIndex,
            position = position,
            durationMs = 2_000L,
            timelineStartMs = startMs,
            createdAt = 1L
        )

    private fun track(index: Int, vararg clips: TimelineClipEntity) =
        TimelineTrackGroup(index, clips.toList())

    @Test
    fun compositionRejectsMixedOrBlankProjectOwnership() {
        val first = clip("first", 0, 0)
        val second = clip("second", 0, 1).copy(projectId = "another-project")
        validateTimelineCompositionProject(emptyList())
        validateTimelineCompositionProject(listOf(first, clip("same", 0, 1)))
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            validateTimelineCompositionProject(listOf(first, second))
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            validateTimelineCompositionProject(listOf(first.copy(projectId = " ")))
        }
    }

    @Test
    fun eachVisualClipGetsAnInputAndSameTrackSuccessor() {
        val inputs = timelineVisualInputs(
            listOf(
                track(0, clip("first", 0, 0), clip("second", 0, 1)),
                track(100, clip("overlay", 100, 0))
            )
        )
        assertEquals(listOf("first", "second", "overlay"), inputs.map { it.clip.clipId })
        assertEquals("second", inputs[0].nextClip?.clipId)
        assertNull(inputs[1].nextClip)
        assertNull(inputs[2].nextClip)
    }

    @Test
    fun primaryTrackIsNeverScaledAsAnOverlay() {
        val inputs = timelineVisualInputs(
            listOf(track(0, clip("base", 0, 0)), track(100, clip("overlay", 100, 0)))
        )
        assertEquals(0, timelineBaseVisualInputIndex(inputs))
        assertEquals(-1, timelineOverlayOrdinal(0, 0, listOf(100)))
        assertEquals(0, timelineOverlayOrdinal(100, 0, listOf(100)))
    }

    @Test
    fun firstVisualTrackBecomesFullFrameBaseWhenPrimaryTrackIsMissing() {
        val inputs = timelineVisualInputs(
            listOf(track(100, clip("base", 100, 0)), track(101, clip("overlay", 101, 0)))
        )
        assertEquals(0, timelineBaseVisualInputIndex(inputs))
        assertEquals(-1, timelineOverlayOrdinal(100, 100, listOf(101)))
        assertEquals(0, timelineOverlayOrdinal(101, 100, listOf(101)))
        assertEquals(-1, timelineBaseVisualInputIndex(emptyList()))
    }

    @Test
    fun overlayPositionsAreStableByOrdinalAndRepeatAfterFourSlots() {
        val topRight = timelineOverlayPlacement(0)!!
        val bottomRight = timelineOverlayPlacement(1)!!
        val bottomLeft = timelineOverlayPlacement(2)!!
        val topLeft = timelineOverlayPlacement(3)!!
        assertEquals(1f, topRight.overlayAnchorX, 0f)
        assertEquals(1f, topRight.overlayAnchorY, 0f)
        assertEquals(1f, bottomRight.overlayAnchorX, 0f)
        assertEquals(-1f, bottomRight.overlayAnchorY, 0f)
        assertEquals(-1f, bottomLeft.overlayAnchorX, 0f)
        assertEquals(-1f, bottomLeft.overlayAnchorY, 0f)
        assertEquals(-1f, topLeft.overlayAnchorX, 0f)
        assertEquals(1f, topLeft.overlayAnchorY, 0f)
        assertEquals(0.34f, topRight.scaleX, 0f)
        assertEquals(0.34f, topRight.scaleY, 0f)
        assertNotEquals(topRight, bottomRight)
    }
}
