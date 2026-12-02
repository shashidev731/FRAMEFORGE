package com.frameforge.app.data
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY updatedAt DESC") fun observeProjects(): Flow<List<ProjectEntity>>
    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1") suspend fun find(id: String): ProjectEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(project: ProjectEntity)
    @Query("DELETE FROM projects WHERE id = :id") suspend fun delete(id: String)
    @Query("UPDATE projects SET name = :name, updatedAt = :updatedAt WHERE id = :id") suspend fun rename(id: String, name: String, updatedAt: Long)
    @Query("UPDATE projects SET aspectRatio = :aspectRatio, updatedAt = :updatedAt WHERE id = :id") suspend fun updateAspectRatio(id: String, aspectRatio: String, updatedAt: Long)
    @Query("UPDATE projects SET resolution = :resolution, frameRate = :frameRate, updatedAt = :updatedAt WHERE id = :id") suspend fun updateResolutionAndFps(id: String, resolution: String, frameRate: Int, updatedAt: Long)
}
