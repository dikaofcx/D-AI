package ai.dika.dai.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "providers")
data class ProviderEntity(
    @PrimaryKey val id: String,
    val kind: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "base_url") val baseUrl: String,
    @ColumnInfo(name = "endpoint_path") val endpointPath: String?,
    @ColumnInfo(name = "headers_json") val headersJson: String,
    @ColumnInfo(name = "timeout_ms") val timeoutMs: Long,
    val streaming: Boolean,
    val enabled: Boolean,
)

@Entity(tableName = "models")
data class ModelEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "provider_id") val providerId: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    val vision: Boolean,
    @ColumnInfo(name = "tool_calling") val toolCalling: Boolean,
    @ColumnInfo(name = "context_window") val contextWindow: Int?,
    @ColumnInfo(name = "default_category") val defaultCategory: String?,
    val enabled: Boolean,
)

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey @ColumnInfo(name = "task_id") val taskId: String,
    val instruction: String,
    val status: String,
    @ColumnInfo(name = "task_json") val taskJson: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    val summary: String?,
)

@Entity(tableName = "events")
data class EventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "task_id") val taskId: String,
    val timestamp: Long,
    @ColumnInfo(name = "event_type") val eventType: String,
    @ColumnInfo(name = "step_id") val stepId: String?,
    val detail: String,
    @ColumnInfo(name = "data_json") val dataJson: String?,
)

@Entity(tableName = "memories")
data class MemoryEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val key: String,
    val value: String,
    @ColumnInfo(name = "tags_json") val tagsJson: String,
    val importance: Float,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "source_task_id") val sourceTaskId: String?,
)

@Entity(tableName = "workflows")
data class WorkflowEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    @ColumnInfo(name = "workflow_json") val workflowJson: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "run_count") val runCount: Int,
    @ColumnInfo(name = "last_run_at") val lastRunAt: Long?,
)

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "task_id") val taskId: String,
    val role: String,
    val content: String,
    val timestamp: Long,
    val redacted: Boolean,
)
