package me.phone.action.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import me.phone.action.data.db.HistoryDao
import me.phone.action.data.db.HistoryEntity
import me.phone.action.data.db.MessageDao
import me.phone.action.data.db.MessageEntity
import me.phone.action.data.db.RoutineDao
import me.phone.action.data.db.RoutineEntity
import me.phone.action.data.model.ChatMessage
import me.phone.action.data.model.HistoryItem
import me.phone.action.data.model.MessageRole
import me.phone.action.data.model.Routine

class ConversationRepository(private val dao: MessageDao) {
    private val conversationId = "default"

    fun observeMessages(): Flow<List<ChatMessage>> =
        dao.observeAll().map { list ->
            list.map {
                ChatMessage(
                    id = it.id,
                    role = runCatching { MessageRole.valueOf(it.role) }.getOrDefault(MessageRole.ASSISTANT),
                    content = it.content,
                    timestamp = it.timestamp,
                    isError = it.isError
                )
            }
        }

    suspend fun addMessage(role: MessageRole, content: String, isError: Boolean = false): Long {
        return dao.insert(
            MessageEntity(
                conversationId = conversationId,
                role = role.name,
                content = content,
                timestamp = System.currentTimeMillis(),
                isError = isError
            )
        )
    }

    suspend fun getRecentContext(limit: Int = 12): List<ChatMessage> {
        return dao.getRecent(conversationId, limit).map {
            ChatMessage(
                id = it.id,
                role = runCatching { MessageRole.valueOf(it.role) }.getOrDefault(MessageRole.ASSISTANT),
                content = it.content,
                timestamp = it.timestamp,
                isError = it.isError
            )
        }
    }

    suspend fun clearAll() = dao.clearAll()
}

class HistoryRepository(private val dao: HistoryDao) {
    val items: Flow<List<HistoryItem>> = dao.observeAll().map { list ->
        list.map {
            HistoryItem(
                id = it.id,
                type = it.type,
                title = it.title,
                detail = it.detail,
                status = it.status,
                timestamp = it.timestamp,
                isRoutine = it.isRoutine
            )
        }
    }

    suspend fun record(
        type: String,
        title: String,
        detail: String,
        status: String,
        isRoutine: Boolean = false
    ) {
        dao.insert(
            HistoryEntity(
                type = type,
                title = title,
                detail = detail,
                status = status,
                timestamp = System.currentTimeMillis(),
                isRoutine = isRoutine
            )
        )
    }

    suspend fun delete(id: Long) = dao.deleteById(id)
    suspend fun clearAll() = dao.clearAll()
    suspend fun getRecent(limit: Int) = dao.getRecent(limit)
}

class RoutineRepository(private val dao: RoutineDao) {
    val routines: Flow<List<Routine>> = dao.observeAll().map { list -> list.map { it.toModel() } }

    suspend fun getEnabled(): List<Routine> = dao.getEnabled().map { it.toModel() }

    suspend fun save(routine: Routine): Long {
        val entity = routine.toEntity()
        return if (routine.id == 0L) {
            dao.insert(entity)
        } else {
            dao.update(entity)
            routine.id
        }
    }

    suspend fun delete(id: Long) = dao.deleteById(id)

    suspend fun recordResult(id: Long, success: Boolean) {
        dao.updateRunResult(
            id,
            System.currentTimeMillis(),
            if (success) "SUCCESS" else "FAILED"
        )
    }

    private fun RoutineEntity.toModel() = Routine(
        id = id,
        name = name,
        description = description,
        phrase = phrase,
        commands = commands.split("\n").map { it.trim() }.filter { it.isNotBlank() },
        enabled = enabled,
        activationMethod = activationMethod,
        createdAt = createdAt,
        lastRunAt = lastRunAt,
        lastRunStatus = lastRunStatus
    )

    private fun Routine.toEntity() = RoutineEntity(
        id = id,
        name = name,
        description = description,
        phrase = phrase,
        commands = commands.joinToString("\n"),
        enabled = enabled,
        activationMethod = activationMethod,
        createdAt = createdAt,
        lastRunAt = lastRunAt,
        lastRunStatus = lastRunStatus
    )
}
