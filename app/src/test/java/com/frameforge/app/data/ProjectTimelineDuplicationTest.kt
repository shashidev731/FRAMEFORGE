package com.frameforge.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectTimelineDuplicationTest {
    private fun clip(
        id: String,
        projectId: String = "source",
        trackIndex: Int,
        position: Int,
        mediaUri: String,
        trimStartMs: Long = 0L,
        trimEndMs: Long? = null,
        gapBeforeMs: Long = 0L,
        speed: Float = 1f,
        audioVolume: Float = 1f,
        videoFadeInMs: Long = 0L,
        videoFadeOutMs: Long = 0L
    ) = TimelineClipEntity(
        clipId = id,
        projectId = projectId,
        mediaUri = mediaUri,
        displayName = id,
        mimeType = if (trackIndex in 1..99) "audio/mp4" else "video/mp4",
        trackIndex = trackIndex,
        position = position,
        trimStartMs = trimStartMs,
        trimEndMs = trimEndMs,
        durationMs = 8_000L,
        timelineStartMs = 1_500L + position * 8_000L,
        gapBeforeMs = gapBeforeMs,
        audioVolume = audioVolume,
        speed = speed,
        videoFadeInMs = videoFadeInMs,
        videoFadeOutMs = videoFadeOutMs,
        createdAt = 10L
    )

    @Test
    fun copiesEveryTrackAndPreservesTheCompleteClipEditState() {
        val source = listOf(
            clip(
                id = "visual",
                trackIndex = 0,
                position = 0,
                mediaUri = "content://media/video",
                trimStartMs = 500L,
                trimEndMs = 6_500L,
                gapBeforeMs = 1_000L,
                speed = 1.5f,
                videoFadeInMs = 300L,
                videoFadeOutMs = 400L
            ),
            clip(
                id = "audio",
                trackIndex = 3,
                position = 0,
                mediaUri = "content://media/audio",
                gapBeforeMs = 2_000L,
                audioVolume = 0.4f
            ),
            clip(
                id = "overlay",
                trackIndex = 100,
                position = 0,
                mediaUri = "content://media/overlay"
            )
        )
        var nextId = 0

        val copied = duplicateProjectTimelineClips(
            sourceProjectId = "source",
            destinationProjectId = "copy",
            sourceClips = source,
            createdAt = 99L,
            newClipId = { "copy-${++nextId}" }
        )

        assertEquals(listOf(0, 3, 100), copied.map { it.trackIndex })
        assertEquals(listOf("copy-1", "copy-2", "copy-3"), copied.map { it.clipId })
        assertTrue(copied.all { it.projectId == "copy" && it.createdAt == 99L })
        assertEquals(\n            source.mapIndexed { index, clip ->\n                clip.copy(clipId = copied[index].clipId, projectId = "copy", createdAt = 99L)\n            },\n            copied\n        )
        assertNotEquals(source.first().clipId, copied.first().clipId)
        assertTrue(source.all { it.projectId == "source" })
    }

    @Test
    fun emptyProjectDuplicatesWithoutCreatingTimelineRows() {
        val copied = duplicateProjectTimelineClips(
            sourceProjectId = "source",
            destinationProjectId = "copy",
            sourceClips = emptyList(),
            createdAt = 99L,
            newClipId = { "unused" }
        )

        assertTrue(copied.isEmpty())
    }

    @Test
    fun rejectsMixedSourceProjectsAndDuplicateIds() {
        val source = listOf(
            clip(id = "first", trackIndex = 0, position = 0, mediaUri = "content://one"),
            clip(id = "foreign", projectId = "other", trackIndex = 0, position = 1, mediaUri = "content://two")
        )
        assertTrue(runCatching {
            duplicateProjectTimelineClips("source", "copy", source, 99L) { "copy-id" }
        }.isFailure)

        val valid = listOf(source.first())
        assertTrue(runCatching {
            duplicateProjectTimelineClips("source", "copy", valid, 99L) { "same-id" }
        }.isSuccess)
        assertTrue(runCatching {
            duplicateProjectTimelineClips(
                "source",
                "copy",
                valid + valid.map { it.copy(clipId = "second", position = 1) },
                99L
            ) { "same-id" }
        }.isFailure)
    }
}
