package me.phone.action.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: String,
    val role: String,
    val content: String,
    val timestamp: Long,
    val isError: Boolean = false
)

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val title: String,
    val detail: String,
    val status: String,
    val timestamp: Long,
    val isRoutine: Boolean = false
)

@Entity(tableName = "routines")
data class RoutineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String,
    val phrase: String,
    val commands: String, // newline separated
    val enabled: Boolean,
    val activationMethod: String,
    val createdAt: Long,
    val lastRunAt: Long? = null,
    val lastRunStatus: String? = null
)
