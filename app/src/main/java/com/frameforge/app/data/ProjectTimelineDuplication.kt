package com.frameforge.app.data

/**
 * Creates independent timeline rows for a duplicated project.
 *
 * Media remains shared by URI; all edit state is copied into rows with new
 * primary keys and the destination project ID.
 */
internal fun duplicateProjectTimelineClips(
    sourceProjectId: String,
    destinationProjectId: String,
    sourceClips: List<TimelineClipEntity>,
    createdAt: Long,
    newClipId: () -> String
): List<TimelineClipEntity> {
    require(sourceProjectId.isNotBlank()) { "A source project is required." }
    require(destinationProjectId.isNotBlank()) { "A destination project is required." }
    require(sourceProjectId != destinationProjectId) { "A project cannot be duplicated into itself." }
    require(sourceClips.all { it.projectId == sourceProjectId }) {
        "Source timeline contains clips from another project."
    }

    val sourceIds = sourceClips.mapTo(mutableSetOf()) { it.clipId }
    val copied = sourceClips
        .sortedWith(compareBy<TimelineClipEntity> { it.trackIndex }.thenBy { it.position })
        .map { clip ->
            clip.copy(
                clipId = newClipId(),
                projectId = destinationProjectId,
                createdAt = createdAt
            )
        }
    val copiedIds = copied.map { it.clipId }
    require(copiedIds.all { it.isNotBlank() }) { "A copied clip ID cannot be blank." }
    require(copiedIds.distinct().size == copiedIds.size && copiedIds.none { it in sourceIds }) {
        "Copied clips must have unique IDs independent from the source project."
    }
    return copied
}

/**
 * Copies source-specific photo edit snapshots into a duplicated project.
 * Payloads are source-URI-scoped and do not embed the owning project ID.
 */
internal fun duplicateProjectPhotoHistory(
    sourceProjectId: String,
    destinationProjectId: String,
    sourceHistory: List<EditOperationEntity>,
    firstSequence: Long,
    createdAt: Long,
    newOperationId: () -> String
): List<EditOperationEntity> {
    require(sourceProjectId.isNotBlank()) { "A source project is required." }
    require(destinationProjectId.isNotBlank()) { "A destination project is required." }
    require(sourceProjectId != destinationProjectId) { "A project cannot be duplicated into itself." }
    require(firstSequence > 0L) { "The first history sequence must be positive." }
    require(sourceHistory.all {
        it.projectId == sourceProjectId && it.operationType == "photo_snapshot"
    }) { "Only photo snapshots from the source project can be duplicated." }

    val sourceIds = sourceHistory.mapTo(mutableSetOf()) { it.operationId }
    val copied = sourceHistory.sortedBy { it.sequence }.mapIndexed { index, operation ->
        operation.copy(
            operationId = newOperationId(),
            projectId = destinationProjectId,
            sequence = Math.addExact(firstSequence, index.toLong()),
            createdAt = createdAt
        )
    }
    val copiedIds = copied.map { it.operationId }
    require(copiedIds.all { it.isNotBlank() }) { "A copied history ID cannot be blank." }
    require(copiedIds.distinct().size == copiedIds.size && copiedIds.none { it in sourceIds }) {
        "Copied history entries must have independent unique IDs."
    }
    return copied
}
