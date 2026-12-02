package com.frameforge.app.data

import androidx.room.RoomDatabase
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class ProjectRepository(
    private val dao: ProjectDao,
    private val editHistoryDao: EditOperationDao,
    private val timelineClipDao: TimelineClipDao,
    private val database: RoomDatabase
) {
    val projects: Flow<List<ProjectEntity>> = dao.observeProjects()

    fun projectHistory(projectId: String): Flow<List<EditOperationEntity>> = editHistoryDao.observeProjectHistory(projectId)

    suspend fun create(name: String, type: String, ratio: String) {
        val cleanName = name.trim().ifBlank { "Untitled ${type.lowercase()} project" }
        val now = System.currentTimeMillis()
        dao.upsert(ProjectEntity(UUID.randomUUID().toString(), cleanName, type, ratio, now, now))
    }

    suspend fun delete(id: String) {
        database.withTransaction {
            editHistoryDao.deleteForProject(id)
            timelineClipDao.deleteForProject(id)
            dao.delete(id)
        }
    }

    /**
     * Duplicate the current editable timeline, not just the project card.
     * New clip IDs keep the copy independent while preserving trims, gaps,
     * track assignments, effects, audio settings, and source media references.
     */
    suspend fun duplicate(project: ProjectEntity) {
        val duplicateId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val duplicateProject = project.copy(
            id = duplicateId,
            name = "${project.name} copy",
            createdAt = now,
            updatedAt = now
        )

        database.withTransaction {
            val sourceClips = timelineClipDao.clipsForProject(project.id)
            val copiedClips = duplicateProjectTimelineClips(
                sourceProjectId = project.id,
                destinationProjectId = duplicateId,
                sourceClips = sourceClips,
                createdAt = now,
                newClipId = { UUID.randomUUID().toString() }
            )
            // Photo snapshots contain their source URI and complete non-destructive
            // edit parameters, but no project ID, so they can be safely re-keyed.
            val sourcePhotoHistory = editHistoryDao.photoSnapshotsForProject(project.id)
            val copiedPhotoHistory = duplicateProjectPhotoHistory(
                sourceProjectId = project.id,
                destinationProjectId = duplicateId,
                sourceHistory = sourcePhotoHistory,
                firstSequence = editHistoryDao.nextSequence(duplicateId),
                createdAt = now,
                newOperationId = { UUID.randomUUID().toString() }
            )
            dao.upsert(duplicateProject)
            for (clip in copiedClips) {
                timelineClipDao.insert(clip)
            }
            for (operation in copiedPhotoHistory) {
                editHistoryDao.insert(operation)
            }
        }
    }

    suspend fun rename(id: String, name: String) {
        val cleanName = name.trim()
        if (cleanName.isNotEmpty()) {
            updateWithHistory(id) { dao.rename(id, cleanName, System.currentTimeMillis()) }
        }
    }

    suspend fun updateAspectRatio(id: String, aspectRatio: String) {
        if (aspectRatio.isNotBlank()) {
            updateWithHistory(id) { dao.updateAspectRatio(id, aspectRatio, System.currentTimeMillis()) }
        }
    }

    suspend fun updateResolutionAndFps(id: String, resolution: String, frameRate: Int) {
        updateWithHistory(id) {
            dao.updateResolutionAndFps(id, resolution, frameRate, System.currentTimeMillis())
        }
    }

    suspend fun undoSettings(projectId: String): Boolean = database.withTransaction {
        val operation = editHistoryDao.undoProjectSnapshot(projectId) ?: return@withTransaction false
        val snapshot = ProjectSnapshotCodec.decode(operation.payload).before
        dao.upsert(snapshot.copy(updatedAt = System.currentTimeMillis()))
        true
    }

    suspend fun redoSettings(projectId: String): Boolean = database.withTransaction {
        val operation = editHistoryDao.redoProjectSnapshot(projectId) ?: return@withTransaction false
        val snapshot = ProjectSnapshotCodec.decode(operation.payload).after
        dao.upsert(snapshot.copy(updatedAt = System.currentTimeMillis()))
        true
    }

    private suspend fun updateWithHistory(projectId: String, update: suspend () -> Unit) {
        database.withTransaction {
            val before = dao.find(projectId) ?: return@withTransaction
            update()
            val after = dao.find(projectId) ?: return@withTransaction
            if (before.copy(updatedAt = after.updatedAt) != after) {
                editHistoryDao.appendProjectSnapshot(
                    projectId = projectId,
                    payload = ProjectSnapshotCodec.encode(before, after),
                    operationId = UUID.randomUUID().toString(),
                    createdAt = System.currentTimeMillis()
                )
            }
        }
    }
}
