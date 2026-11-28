package com.todomd.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.todomd.Folder
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks WHERE folder = :folder")
    fun observeByFolder(folder: Folder): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE folder = :folder")
    suspend fun getByFolder(folder: Folder): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TaskEntity?

    @Query("SELECT * FROM tasks")
    suspend fun getAll(): List<TaskEntity>

    @Query("SELECT COUNT(*) FROM tasks")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(task: TaskEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tasks: List<TaskEntity>)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM tasks WHERE folder = :folder")
    suspend fun deleteByFolder(folder: Folder)

    @Query("DELETE FROM tasks WHERE folder = 'PLANNED' AND fromId = :fromId")
    suspend fun deleteGeneratedRepeat(fromId: String)

    @Query("UPDATE tasks SET starred = NOT starred, updatedAt = :now WHERE id = :id")
    suspend fun toggleStar(id: String, now: Long = System.currentTimeMillis())

    @Query("SELECT * FROM tasks WHERE folder = :folder AND (title LIKE '%' || :query || '%' OR note LIKE '%' || :query || '%' OR stepsRaw LIKE '%' || :query || '%')")
    suspend fun searchByFolder(folder: Folder, query: String): List<TaskEntity>

    @Query("UPDATE tasks SET folder = :newFolder, completed = :completed, updatedAt = :now WHERE id = :id")
    suspend fun updateFolder(
        id: String,
        newFolder: Folder,
        completed: java.time.LocalDateTime?,
        now: Long = System.currentTimeMillis()
    )
}
