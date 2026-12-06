package ai.dika.dai.data

import ai.dika.dai.core.DaiJson
import ai.dika.dai.core.NativeBridge
import ai.dika.dai.core.TaskState
import ai.dika.dai.core.Workflow
import ai.dika.dai.data.db.DaiDatabase
import ai.dika.dai.data.db.WorkflowEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID

class WorkflowRepository(private val db: DaiDatabase) {

    val workflows: Flow<List<Workflow>> = db.workflows().observeAll().map { rows ->
        rows.mapNotNull { runCatching { DaiJson.decodeFromString(Workflow.serializer(), it.workflowJson) }.getOrNull() }
    }

    suspend fun find(id: String): Workflow? = db.workflows().find(id)?.let {
        runCatching { DaiJson.decodeFromString(Workflow.serializer(), it.workflowJson) }.getOrNull()
    }

    suspend fun save(workflow: Workflow): Workflow {
        val validation = withContext(Dispatchers.Default) { NativeBridge.validateWorkflow(workflow) }
        require(validation.valid) { "workflow rejected by the core" }
        db.workflows().upsert(workflow.toEntity())
        return workflow
    }

    /** Turns a finished task into a repeatable workflow, using the core's step filter. */
    suspend fun captureFromTask(task: TaskState, name: String): Workflow = withContext(Dispatchers.Default) {
        val built = NativeBridge.workflowFromTask(task, "wf-${UUID.randomUUID()}", name, System.currentTimeMillis())
        db.workflows().upsert(built.workflow.toEntity())
        built.workflow
    }

    suspend fun markRun(id: String) = db.workflows().markRun(id, System.currentTimeMillis())

    suspend fun delete(id: String) = db.workflows().delete(id)

    private fun Workflow.toEntity() = WorkflowEntity(
        id = id,
        name = name,
        description = description,
        workflowJson = DaiJson.encodeToString(Workflow.serializer(), this),
        createdAt = createdAt,
        updatedAt = updatedAt,
        runCount = runCount,
        lastRunAt = lastRunAt,
    )
}
