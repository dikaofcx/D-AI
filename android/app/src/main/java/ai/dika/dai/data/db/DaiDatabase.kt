package ai.dika.dai.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProviderDao {
    @Query("SELECT * FROM providers ORDER BY display_name")
    fun observeAll(): Flow<List<ProviderEntity>>

    @Query("SELECT * FROM providers ORDER BY display_name")
    suspend fun getAll(): List<ProviderEntity>

    @Query("SELECT * FROM providers WHERE id = :id")
    suspend fun find(id: String): ProviderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ProviderEntity)

    @Query("DELETE FROM providers WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface ModelDao {
    @Query("SELECT * FROM models ORDER BY display_name")
    fun observeAll(): Flow<List<ModelEntity>>

    @Query("SELECT * FROM models ORDER BY display_name")
    suspend fun getAll(): List<ModelEntity>

    @Query("SELECT * FROM models WHERE provider_id = :providerId ORDER BY display_name")
    fun observeForProvider(providerId: String): Flow<List<ModelEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ModelEntity)

    @Query("DELETE FROM models WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY created_at DESC LIMIT :limit")
    fun observeRecent(limit: Int = 200): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE task_id = :taskId")
    fun observe(taskId: String): Flow<TaskEntity?>

    @Query("SELECT * FROM tasks WHERE task_id = :taskId")
    suspend fun find(taskId: String): TaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TaskEntity)

    @Query("DELETE FROM tasks")
    suspend fun clear()

    @Query("SELECT COUNT(*) FROM tasks WHERE status IN ('created','planning','running','waiting_confirmation','paused','verifying')")
    suspend fun activeCount(): Int
}

@Dao
interface EventDao {
    @Query("SELECT * FROM events WHERE task_id = :taskId ORDER BY timestamp ASC, id ASC")
    fun observe(taskId: String): Flow<List<EventEntity>>

    @Insert
    suspend fun insert(entity: EventEntity)

    @Query("DELETE FROM events")
    suspend fun clear()
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY importance DESC, updated_at DESC")
    fun observeAll(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories ORDER BY importance DESC, updated_at DESC")
    suspend fun getAll(): List<MemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MemoryEntity)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM memories")
    suspend fun clear()
}

@Dao
interface WorkflowDao {
    @Query("SELECT * FROM workflows ORDER BY updated_at DESC")
    fun observeAll(): Flow<List<WorkflowEntity>>

    @Query("SELECT * FROM workflows ORDER BY updated_at DESC")
    suspend fun getAll(): List<WorkflowEntity>

    @Query("SELECT * FROM workflows WHERE id = :id")
    suspend fun find(id: String): WorkflowEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WorkflowEntity)

    @Query("UPDATE workflows SET run_count = run_count + 1, last_run_at = :at WHERE id = :id")
    suspend fun markRun(id: String, at: Long)

    @Query("DELETE FROM workflows WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE task_id = :taskId ORDER BY timestamp ASC, id ASC")
    fun observe(taskId: String): Flow<List<MessageEntity>>

    @Insert
    suspend fun insert(entity: MessageEntity)

    @Query("DELETE FROM messages")
    suspend fun clear()
}

@Database(
    entities = [
        ProviderEntity::class, ModelEntity::class, TaskEntity::class, EventEntity::class,
        MemoryEntity::class, WorkflowEntity::class, MessageEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class DaiDatabase : RoomDatabase() {
    abstract fun providers(): ProviderDao
    abstract fun models(): ModelDao
    abstract fun tasks(): TaskDao
    abstract fun events(): EventDao
    abstract fun memories(): MemoryDao
    abstract fun workflows(): WorkflowDao
    abstract fun messages(): MessageDao

    companion object {
        const val NAME = "dai.db"
    }
}
