package com.donzyx.ide.core.data.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY lastOpenedMs DESC")
    fun observeAll(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(project: ProjectEntity)

    @Delete
    suspend fun delete(project: ProjectEntity)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_threads ORDER BY updatedAtMs DESC")
    fun observeThreads(): Flow<List<ChatThreadEntity>>

    @Query("SELECT * FROM chat_threads WHERE archived = 0 ORDER BY updatedAtMs DESC")
    fun observeActiveThreads(): Flow<List<ChatThreadEntity>>

    @Query("SELECT * FROM chat_threads WHERE archived = 0 AND projectId = :projectId ORDER BY updatedAtMs DESC")
    fun observeActiveThreadsForProject(projectId: String): Flow<List<ChatThreadEntity>>

    @Query("SELECT * FROM chat_threads WHERE archived = 1 ORDER BY updatedAtMs DESC")
    fun observeArchivedThreads(): Flow<List<ChatThreadEntity>>

    @Query("SELECT * FROM chat_threads WHERE id = :threadId LIMIT 1")
    suspend fun getThreadById(threadId: String): ChatThreadEntity?

    @Query("UPDATE chat_threads SET archived = :archived, updatedAtMs = :updatedAtMs WHERE id = :threadId")
    suspend fun setArchived(threadId: String, archived: Boolean, updatedAtMs: Long = System.currentTimeMillis())

    @Query("SELECT * FROM chat_messages WHERE threadId = :threadId ORDER BY createdAtMs ASC")
    fun observeMessages(threadId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE threadId = :threadId ORDER BY createdAtMs ASC")
    suspend fun getMessagesOnce(threadId: String): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertThread(thread: ChatThreadEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: ChatMessageEntity)

    @Query("DELETE FROM chat_threads WHERE id = :threadId")
    suspend fun deleteThread(threadId: String)

    @Query("DELETE FROM chat_messages WHERE threadId = :threadId")
    suspend fun deleteMessagesForThread(threadId: String)
}

@Dao
interface AgentStepDao {
    @Query("SELECT * FROM agent_steps WHERE threadId = :threadId ORDER BY orderIndex ASC")
    fun observeForThread(threadId: String): Flow<List<AgentStepEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(steps: List<AgentStepEntity>)

    @Query("DELETE FROM agent_steps WHERE threadId = :threadId")
    suspend fun clearForThread(threadId: String)
}

@Dao
interface DiffSnapshotDao {
    @Query("SELECT * FROM diff_snapshots ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<DiffSnapshotEntity>>

    @Query("SELECT * FROM diff_snapshots WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DiffSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(snapshot: DiffSnapshotEntity)

    @Query("UPDATE diff_snapshots SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: String)
}

@Dao
interface McpServerDao {
    @Query("SELECT * FROM mcp_servers ORDER BY name ASC")
    fun observeAll(): Flow<List<McpServerEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(server: McpServerEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(servers: List<McpServerEntity>)

    @Query("DELETE FROM mcp_servers WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface SkillDao {
    @Query("SELECT * FROM skills ORDER BY name ASC")
    fun observeAll(): Flow<List<SkillEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(skill: SkillEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(skills: List<SkillEntity>)

    @Update
    suspend fun update(skill: SkillEntity)

    @Query("DELETE FROM skills WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface PluginDao {
    @Query("SELECT * FROM plugins ORDER BY name ASC")
    fun observeAll(): Flow<List<PluginEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(plugin: PluginEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(plugins: List<PluginEntity>)
}

@Dao
interface BuildHistoryDao {
    @Query("SELECT * FROM build_history WHERE projectId = :projectId ORDER BY createdAtMs DESC LIMIT 50")
    fun observeForProject(projectId: String): Flow<List<BuildHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: BuildHistoryEntity)
}

@Dao
interface InstallLogDao {
    @Query("SELECT * FROM install_log_entries ORDER BY id ASC")
    fun observeAll(): Flow<List<InstallLogEntity>>

    @Insert
    suspend fun insert(entry: InstallLogEntity)

    @Query("DELETE FROM install_log_entries")
    suspend fun clear()
}

@Dao
interface CustomApiProviderDao {
    @Query("SELECT * FROM custom_api_providers ORDER BY name ASC")
    fun observeAll(): Flow<List<CustomApiProviderEntity>>

    @Query("SELECT * FROM custom_api_providers ORDER BY name ASC")
    suspend fun getAllOnce(): List<CustomApiProviderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(provider: CustomApiProviderEntity)

    @Query("DELETE FROM custom_api_providers WHERE id = :id")
    suspend fun deleteById(id: String)
}
