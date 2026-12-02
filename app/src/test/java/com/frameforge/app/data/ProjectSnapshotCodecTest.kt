package com.frameforge.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectSnapshotCodecTest {
    @Test
    fun roundTripsCompleteProjectSettingsAndDelimiterCharacters() {
        val before = ProjectEntity(
            id = "project|一", name = "Before: edit\nname", type = "Video", aspectRatio = "9:16",
            createdAt = 100L, updatedAt = 200L, resolution = "1080p", frameRate = 30
        )
        val after = before.copy(
            name = "After | edited", aspectRatio = "16:9", updatedAt = 300L,
            resolution = "4K", frameRate = 60
        )

        val decoded = ProjectSnapshotCodec.decode(ProjectSnapshotCodec.encode(before, after))

        assertEquals(before, decoded.before)
        assertEquals(after, decoded.after)
    }

    @Test
    fun rejectsUnknownVersionsAndMalformedSnapshots() {
        assertTrue(runCatching { ProjectSnapshotCodec.decode("PJS0||") }.isFailure)
        assertTrue(runCatching { ProjectSnapshotCodec.decode("PJS1|bad|bad") }.isFailure)
        assertTrue(runCatching { ProjectSnapshotCodec.decode("PJS1|") }.isFailure)
    }
}
