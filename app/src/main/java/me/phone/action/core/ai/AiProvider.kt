package me.phone.action.core.ai

import me.phone.action.data.model.ChatMessage

data class AiRequest(
    val prompt: String,
    val history: List<ChatMessage> = emptyList(),
    val systemInstruction: String? = null,
    val timeoutSeconds: Long = 30L,
    val imageBase64: String? = null
)

data class AiUsage(
    val inputTokens: Int? = null,
    val outputTokens: Int? = null
)

data class AiResponse(
    val text: String,
    val model: String,
    val providerId: String,
    val usage: AiUsage? = null
)

sealed class AiResult {
    data class Success(val response: AiResponse) : AiResult()
    data class Error(val message: String, val code: Int? = null) : AiResult()
}

data class ConnectionTestResult(
    val success: Boolean,
    val message: String,
    val availableModels: List<String> = emptyList()
)

interface AiProvider {
    val id: String
    val defaultModel: String
    val displayName: String
    val supportsConnectionTest: Boolean

    suspend fun generate(request: AiRequest, model: String? = null): AiResult
    suspend fun testConnection(): ConnectionTestResult
}
