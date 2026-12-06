package ai.dika.dai.data

import ai.dika.dai.core.AgentEvent
import ai.dika.dai.core.DaiJson
import ai.dika.dai.core.TaskState
import ai.dika.dai.data.db.DaiDatabase
import ai.dika.dai.data.db.EventEntity
import ai.dika.dai.data.db.MessageEntity
import ai.dika.dai.data.db.TaskEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonElement

class TaskRepository(private val db: DaiDatabase) {

    fun history(): Flow<List<TaskState>> = db.tasks().observeRecent().map { rows ->
        rows.mapNotNull { row -> runCatching { DaiJson.decodeFromString(TaskState.serializer(), row.taskJson) }.getOrNull() }
    }

    fun observeTask(taskId: String): Flow<TaskState?> = db.tasks().observe(taskId).map { row ->
        row?.let { runCatching { DaiJson.decodeFromString(TaskState.serializer(), it.taskJson) }.getOrNull() }
    }

    fun observeEvents(taskId: String): Flow<List<AgentEvent>> = db.events().observe(taskId).map { rows ->
        rows.map { EventEntityToEvent(it) }
    }

    fun observeMessages(taskId: String): Flow<List<MessageEntity>> = db.messages().observe(taskId)

    suspend fun save(task: TaskState) {
        db.tasks().upsert(
            TaskEntity(
                taskId = task.taskId,
                instruction = task.instruction,
                status = task.status.name,
                taskJson = DaiJson.encodeToString(TaskState.serializer(), task),
                createdAt = task.createdAt,
                updatedAt = task.updatedAt,
                summary = task.resultSummary,
            )
        )
    }

    suspend fun appendEvent(event: AgentEvent) {
        db.events().insert(
            EventEntity(
                taskId = event.taskId,
                timestamp = event.timestamp,
                eventType = event.eventType,
                stepId = event.stepId,
                detail = event.detail,
                dataJson = event.data?.toString(),
            )
        )
    }

    suspend fun appendMessage(taskId: String, role: String, content: String, redacted: Boolean = true) {
        db.messages().insert(
            MessageEntity(
                taskId = taskId,
                role = role,
                content = content,
                timestamp = System.currentTimeMillis(),
                redacted = redacted,
            )
        )
    }

    suspend fun clearHistory() {
        db.tasks().clear()
        db.events().clear()
        db.messages().clear()
    }

    private fun EventEntityToEvent(entity: EventEntity): AgentEvent {
        val data: JsonElement? = entity.dataJson?.let { raw ->
            runCatching { DaiJson.parseToJsonElement(raw) }.getOrNull()
        }
        return AgentEvent(
            eventType = entity.eventType,
            taskId = entity.taskId,
            stepId = entity.stepId,
            timestamp = entity.timestamp,
            detail = entity.detail,
            data = data,
        )
    }
}
