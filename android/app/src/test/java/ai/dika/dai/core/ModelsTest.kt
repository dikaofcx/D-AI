package ai.dika.dai.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsTest {

    @Test
    fun actionSpecUsesSnakeCaseOnTheWire() {
        val action = ActionSpec(type = ActionKind.OpenUrl, url = "https://example.com", reason = "test")
        val json = DaiJson.encodeToString(ActionSpec.serializer(), action)
        assertTrue(json.contains("\"type\":\"open_url\""))
        assertFalse(json.contains("packageName"))
        assertTrue(json.contains("\"url\":\"https://example.com\""))
        val decoded = DaiJson.decodeFromString(ActionSpec.serializer(), json)
        assertEquals(ActionKind.OpenUrl, decoded.type)
        assertEquals("test", decoded.reason)
    }

    @Test
    fun memoryRecordSurvivesUnknownFields() {
        val json = """{"id":"m1","kind":"fact","key":"language","value":"Indonesian","importance":4,"added_by":"agent"}"""
        val record = DaiJson.decodeFromString(MemoryRecord.serializer(), json)
        assertEquals("language", record.key)
        assertEquals(MemoryKind.Fact, record.kind)
        assertEquals(4f, record.importance, 0.001f)
    }

    @Test
    fun taskStateRoundTripsWithoutLosingSteps() {
        val task = TaskState(
            taskId = "task-1",
            instruction = "Open settings",
            status = TaskStatus.Running,
            steps = listOf(
                PlanStep(id = "s1", index = 0, description = "Open settings", status = StepStatus.Succeeded, risk = RiskLevel.Low),
            ),
            createdAt = 10,
            updatedAt = 20,
        )
        val json = DaiJson.encodeToString(TaskState.serializer(), task)
        val decoded = DaiJson.decodeFromString(TaskState.serializer(), json)
        assertEquals(task.taskId, decoded.taskId)
        assertEquals(task.steps, decoded.steps)
        assertEquals(TaskStatus.Running, decoded.status)
    }

    @Test
    fun activeStatusesCoverTheWholeRunAndTerminalOnesDoNot() {
        assertTrue(TaskStatus.Created.isActive())
        assertTrue(TaskStatus.Running.isActive())
        assertTrue(TaskStatus.WaitingConfirmation.isActive())
        assertTrue(TaskStatus.Paused.isActive())
        assertFalse(TaskStatus.Completed.isActive())
        assertFalse(TaskStatus.Failed.isActive())
        assertFalse(TaskStatus.Cancelled.isActive())
    }

    @Test
    fun visibleTextSkipsBlankItemsAndKeepsOrder() {
        val observation = Observation(
            packageName = "com.example",
            texts = listOf(
                TextItem("First"),
                TextItem("   "),
                TextItem("Second"),
            ),
        )
        assertEquals("First\nSecond", observation.visibleText())
    }

    @Test
    fun nullOptionalsAreOmittedFromJson() {
        val task = TaskState(taskId = "t-1", instruction = "x")
        val json = DaiJson.encodeToString(TaskState.serializer(), task)
        assertFalse(json.contains("last_error"))
        assertFalse(json.contains("result_summary"))
    }
}
