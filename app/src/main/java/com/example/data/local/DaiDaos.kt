package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProviderDao {
    @Query("SELECT * FROM providers ORDER BY enabled DESC, displayName ASC")
    fun observeProviders(): Flow<List<ProviderEntity>>

    @Query("SELECT * FROM providers")
    suspend fun getAllProvidersOnce(): List<ProviderEntity>

    @Query("SELECT * FROM providers WHERE id = :id LIMIT 1")
    suspend fun getProviderById(id: String): ProviderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProvider(provider: ProviderEntity)

    @Query("DELETE FROM providers WHERE id = :id")
    suspend fun deleteProvider(id: String)
}

@Dao
interface ModelDao {
    @Query("SELECT * FROM models ORDER BY isActiveForCategory DESC, displayName ASC")
    fun observeModels(): Flow<List<ModelEntity>>

    @Query("SELECT * FROM models")
    suspend fun getAllModelsOnce(): List<ModelEntity>

    @Query("SELECT * FROM models WHERE providerId = :providerId")
    suspend fun getModelsForProvider(providerId: String): List<ModelEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertModel(model: ModelEntity)

    @Query("UPDATE models SET isActiveForCategory = 0 WHERE defaultTaskCategory = :category")
    suspend fun clearActiveForCategory(category: String)

    @Query("DELETE FROM models WHERE id = :id")
    suspend fun deleteModel(id: String)

    @Query("DELETE FROM models WHERE providerId = :providerId")
    suspend fun deleteModelsByProvider(providerId: String)
}

@Dao
interface TaskHistoryDao {
    @Query("SELECT * FROM task_history ORDER BY createdAt DESC LIMIT 100")
    fun observeHistory(): Flow<List<TaskHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(item: TaskHistoryEntity)

    @Query("DELETE FROM task_history WHERE id = :id")
    suspend fun deleteHistory(id: String)

    @Query("DELETE FROM task_history")
    suspend fun clearAll()
}

@Dao
interface WorkflowDao {
    @Query("SELECT * FROM workflows ORDER BY updatedAt DESC")
    fun observeWorkflows(): Flow<List<WorkflowEntity>>

    @Query("SELECT * FROM workflows WHERE id = :id LIMIT 1")
    suspend fun getWorkflowById(id: String): WorkflowEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorkflow(workflow: WorkflowEntity)

    @Query("DELETE FROM workflows WHERE id = :id")
    suspend fun deleteWorkflow(id: String)
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memory_entries ORDER BY createdAt DESC")
    fun observeMemory(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memory_entries WHERE title LIKE '%' || :query || '%' OR content LIKE '%' || :query || '%' ORDER BY createdAt DESC")
    fun searchMemory(query: String): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memory_entries ORDER BY createdAt DESC LIMIT :limit")
    suspend fun getRecentMemoryOnce(limit: Int = 8): List<MemoryEntity>

    @Query("SELECT * FROM memory_entries WHERE title LIKE '%' || :query || '%' OR content LIKE '%' || :query || '%' OR category LIKE '%' || :query || '%' ORDER BY createdAt DESC LIMIT :limit")
    suspend fun searchMemoryOnce(query: String, limit: Int = 8): List<MemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemory(entry: MemoryEntity)

    @Query("DELETE FROM memory_entries WHERE id = :id")
    suspend fun deleteMemory(id: String)

    @Query("DELETE FROM memory_entries WHERE createdAt < :cutoffMs")
    suspend fun deleteOlderThan(cutoffMs: Long)

    @Query("DELETE FROM memory_entries")
    suspend fun clearAll()
}

@Dao
interface ExecutionEventDao {
    @Query("SELECT * FROM execution_events WHERE taskId = :taskId ORDER BY id ASC")
    fun observeEventsForTask(taskId: String): Flow<List<ExecutionEventEntity>>

    @Query("SELECT * FROM execution_events ORDER BY id DESC LIMIT 80")
    fun observeRecentEvents(): Flow<List<ExecutionEventEntity>>

    @Insert
    suspend fun insertEvent(event: ExecutionEventEntity)

    @Query("DELETE FROM execution_events")
    suspend fun clearAll()
}

@Dao
interface TranslationCacheDao {
    @Query("SELECT * FROM translation_cache ORDER BY createdAt DESC LIMIT 50")
    fun observeTranslations(): Flow<List<TranslationCacheEntity>>

    @Query("SELECT * FROM translation_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getByKey(cacheKey: String): TranslationCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTranslation(item: TranslationCacheEntity)

    @Query("DELETE FROM translation_cache")
    suspend fun clearAll()
}
