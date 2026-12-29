package me.phone.action

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import me.phone.action.data.db.HistoryDao
import me.phone.action.data.db.HistoryEntity
import me.phone.action.data.db.MessageDao
import me.phone.action.data.db.MessageEntity
import me.phone.action.data.db.RoutineDao
import me.phone.action.data.db.RoutineEntity
import me.phone.action.data.model.MessageRole
import me.phone.action.data.model.Routine
import me.phone.action.data.repository.ConversationRepository
import me.phone.action.data.repository.HistoryRepository
import me.phone.action.data.repository.RoutineRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeMessageDao : MessageDao {
    private val store = MutableStateFlow<List<MessageEntity>>(emptyList())
    private var nextId = 1L

    override fun observeAll(): Flow<List<MessageEntity>> = store
    override suspend fun getByConversation(conversationId: String): List<MessageEntity> =
        store.value.filter { it.conversationId == conversationId }.sortedBy { it.timestamp }
    override suspend fun getRecent(conversationId: String, limit: Int): List<MessageEntity> =
        store.value.filter { it.conversationId == conversationId }.sortedBy { it.timestamp }.takeLast(limit)
    override suspend fun insert(entity: MessageEntity): Long {
        val id = if (entity.id == 0L) nextId++ else entity.id
        store.value = store.value.filterNot { it.id == id } + entity.copy(id = id)
        return id
    }
    override suspend fun clearAll() { store.value = emptyList() }
    override suspend fun count(): Int = store.value.size
}

private class FakeHistoryDao : HistoryDao {
    private val store = MutableStateFlow<List<HistoryEntity>>(emptyList())
    private var nextId = 1L

    override fun observeAll(): Flow<List<HistoryEntity>> =
        store.map { list -> list.sortedWith(compareByDescending<HistoryEntity> { it.timestamp }.thenByDescending { it.id }) }
    override suspend fun getRecent(limit: Int): List<HistoryEntity> =
        store.value.sortedByDescending { it.timestamp }.take(limit)
    override suspend fun insert(entity: HistoryEntity): Long {
        val id = if (entity.id == 0L) nextId++ else entity.id
        store.value = store.value.filterNot { it.id == id } + entity.copy(id = id)
        return id
    }
    override suspend fun deleteById(id: Long) { store.value = store.value.filterNot { it.id == id } }
    override suspend fun clearAll() { store.value = emptyList() }
    override suspend fun count(): Int = store.value.size
}

private class FakeRoutineDao : RoutineDao {
    private val store = MutableStateFlow<List<RoutineEntity>>(emptyList())
    private var nextId = 1L

    override fun observeAll(): Flow<List<RoutineEntity>> =
        store.map { list -> list.sortedByDescending { it.createdAt } }
    override suspend fun getEnabled(): List<RoutineEntity> = store.value.filter { it.enabled }
    override suspend fun getById(id: Long): RoutineEntity? = store.value.firstOrNull { it.id == id }
    override suspend fun insert(entity: RoutineEntity): Long {
        val id = if (entity.id == 0L) nextId++ else entity.id
        store.value = store.value.filterNot { it.id == id } + entity.copy(id = id)
        return id
    }
    override suspend fun update(entity: RoutineEntity) {
        store.value = store.value.map { if (it.id == entity.id) entity else it }
    }
    override suspend fun deleteById(id: Long) { store.value = store.value.filterNot { it.id == id } }
    override suspend fun updateRunResult(id: Long, time: Long, status: String) {
        store.value = store.value.map { if (it.id == id) it.copy(lastRunAt = time, lastRunStatus = status) else it }
    }
}

class RepositoriesTest {

    @Test
    fun `conversation repository stores and clears messages with role mapping`() = runBlocking {
        val repo = ConversationRepository(FakeMessageDao())
        repo.addMessage(MessageRole.USER, "Hello")
        repo.addMessage(MessageRole.ASSISTANT, "Hi there")

        val observed = repo.observeMessages().first()
        assertEquals(2, observed.size)
        assertEquals(MessageRole.USER, observed[0].role)
        assertEquals("Hi there", observed[1].content)

        repo.clearAll()
        assertEquals(0, repo.observeMessages().first().size)
    }

    @Test
    fun `history repository records deletes and clears items`() = runBlocking {
        val repo = HistoryRepository(FakeHistoryDao())
        repo.record("command", "Open WhatsApp", "Opened WhatsApp.", "success")
        repo.record("task", "Bad step", "Failed step", "failed", isRoutine = false)

        var items = repo.items.first()
        assertEquals(2, items.size)
        assertEquals("Bad step", items.first().title)

        repo.delete(items.first().id)
        items = repo.items.first()
        assertEquals(1, items.size)

        repo.clearAll()
        assertTrue(repo.items.first().isEmpty())
    }

    @Test
    fun `routine repository preserves command lines enabled filter and run result`() = runBlocking {
        val dao = FakeRoutineDao()
        val repo = RoutineRepository(dao)

        val id = repo.save(
            Routine(
                name = "Morning",
                phrase = "good morning",
                commands = listOf("volume up", "open Wi-Fi settings", "open WhatsApp"),
                enabled = true
            )
        )
        assertTrue(id > 0)

        val saved = repo.routines.first().single()
        assertEquals(listOf("volume up", "open Wi-Fi settings", "open WhatsApp"), saved.commands)
        assertEquals(1, repo.getEnabled().size)

        repo.save(saved.copy(enabled = false))
        assertEquals(0, repo.getEnabled().size)
        assertEquals(1, repo.routines.first().size)

        repo.recordResult(id, success = true)
        val updated = repo.routines.first().single()
        assertEquals("SUCCESS", updated.lastRunStatus)
        assertTrue(updated.lastRunAt != null)

        repo.delete(id)
        assertTrue(repo.routines.first().isEmpty())
    }
}
