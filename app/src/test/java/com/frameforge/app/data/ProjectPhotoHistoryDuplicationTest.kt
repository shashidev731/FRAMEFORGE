package com.frameforge.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectPhotoHistoryDuplicationTest {
    private fun snapshot(
        id: String,
        projectId: String = "source",
        sequence: Long,
        payload: String,
        isApplied: Boolean = true
    ) = EditOperationEntity(
        operationId = id,
        projectId = projectId,
        sequence = sequence,
        operationType = "photo_snapshot",
        payload = payload,
        createdAt = 10L,
        isApplied = isApplied
    )

    @Test
    fun copiesPhotoSnapshotsInSequenceWhilePreservingSourceAndUndoState() {
        val source = listOf(
            snapshot("source-3", sequence = 3L, payload = "PHS1|uri-b|edit-3", isApplied = false),
            snapshot("source-1", sequence = 1L, payload = "PHS1|uri-a|edit-1"),
            snapshot("source-2", sequence = 2L, payload = "PHS1|uri-a|edit-2")
        )
        var nextId = 0

        val copied = duplicateProjectPhotoHistory(
            sourceProjectId = "source",
            destinationProjectId = "copy",
            sourceHistory = source,
            firstSequence = 7L,
            createdAt = 99L,
            newOperationId = { "copy-${++nextId}" }
        )

        assertEquals(listOf(7L, 8L, 9L), copied.map { it.sequence })
        assertEquals(listOf("copy-1", "copy-2", "copy-3"), copied.map { it.operationId })
        assertTrue(copied.all { it.projectId == "copy" && it.createdAt == 99L })
        assertEquals(
            source.sortedBy { it.sequence }.mapIndexed { index, operation ->
                operation.copy(
                    operationId = copied[index].operationId,
                    projectId = "copy",
                    sequence = 7L + index,
                    createdAt = 99L
                )
            },
            copied
        )
        assertTrue(source.all { it.projectId == "source" })
    }

    @Test
    fun emptyPhotoHistoryProducesNoRows() {
        val copied = duplicateProjectPhotoHistory(
            sourceProjectId = "source",
            destinationProjectId = "copy",
            sourceHistory = emptyList(),
            firstSequence = 1L,
            createdAt = 99L,
            newOperationId = { "unused" }
        )

        assertTrue(copied.isEmpty())
    }

    @Test
    fun rejectsTimelineHistoryAndHistoryFromAnotherProject() {
        val wrongType = snapshot("timeline", sequence = 1L, payload = "snapshot")
            .copy(operationType = "timeline_snapshot")
        val wrongProject = snapshot("foreign", projectId = "other", sequence = 2L, payload = "PHS1|uri|edit")

        assertTrue(runCatching {
            duplicateProjectPhotoHistory("source", "copy", listOf(wrongType), 1L, 99L) { "copy-1" }
        }.isFailure)
        assertTrue(runCatching {
            duplicateProjectPhotoHistory("source", "copy", listOf(wrongProject), 1L, 99L) { "copy-2" }
        }.isFailure)
    }

    @Test
    fun rejectsDuplicateOperationIds() {
        val source = listOf(
            snapshot("source-1", sequence = 1L, payload = "PHS1|uri-a|edit-1"),
            snapshot("source-2", sequence = 2L, payload = "PHS1|uri-b|edit-2")
        )

        assertTrue(runCatching {
            duplicateProjectPhotoHistory("source", "copy", source, 1L, 99L) { "same-id" }
        }.isFailure)
    }
}
