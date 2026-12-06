package ai.dika.dai.data

import ai.dika.dai.core.DaiJson
import ai.dika.dai.core.MemoryKind
import ai.dika.dai.core.MemoryRecord
import ai.dika.dai.core.MemoryStore
import ai.dika.dai.core.NativeBridge
import ai.dika.dai.data.db.DaiDatabase
import ai.dika.dai.data.db.MemoryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

class MemoryRepository(private val db: DaiDatabase) {

    val memories: Flow<List<MemoryRecord>> = db.memories().observeAll().map { rows -> rows.map { it.toRecord() } }

    suspend fun snapshot(): MemoryStore = withContext(Dispatchers.Default) {
        MemoryStore(records = db.memories().getAll().map { it.toRecord() })
    }

    /** Saves through the core so ids, timestamps and de-duplication behave the same as planning. */
    suspend fun save(record: MemoryRecord): MemoryRecord = withContext(Dispatchers.Default) {
        val store = snapshot()
        val result = NativeBridge.memoryUpsert(store, record, System.currentTimeMillis())
        db.memories().upsert(result.record.toEntity())
        result.record
    }

    suspend fun search(query: String, limit: Int = 8): List<MemoryRecord> = withContext(Dispatchers.Default) {
        if (query.isBlank()) return@withContext emptyList()
        NativeBridge.memorySearch(snapshot(), query, limit)
    }

    /** Prompt-ready lines for the planner. */
    suspend fun hintsFor(instruction: String): List<String> = withContext(Dispatchers.Default) {
        val relevant = search(instruction, 6)
        val preferences = db.memories().getAll()
            .filter { it.kind == MemoryKind.Preference.name }
            .take(4)
            .map { it.toRecord() }
        (relevant + preferences).distinctBy { it.id }
            .filter { it.value.isNotBlank() }
            .map { "${it.key}: ${it.value}" }
    }

    suspend fun delete(id: String) = db.memories().delete(id)

    suspend fun clear() = db.memories().clear()

    private fun MemoryEntity.toRecord() = MemoryRecord(
        id = id,
        kind = runCatching { MemoryKind.valueOf(kind) }.getOrDefault(MemoryKind.Note),
        key = key,
        value = value,
        tags = runCatching {
            DaiJson.decodeFromString(ListSerializer(String.serializer()), tagsJson)
        }.getOrDefault(emptyList()),
        importance = importance,
        createdAt = createdAt,
        updatedAt = updatedAt,
        sourceTaskId = sourceTaskId,
    )

    private fun MemoryRecord.toEntity() = MemoryEntity(
        id = id.ifBlank { "mem-${System.currentTimeMillis()}" },
        kind = kind.name,
        key = key,
        value = value,
        tagsJson = DaiJson.encodeToString(ListSerializer(String.serializer()), tags),
        importance = importance,
        createdAt = createdAt,
        updatedAt = updatedAt,
        sourceTaskId = sourceTaskId,
    )
}
