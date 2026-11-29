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
