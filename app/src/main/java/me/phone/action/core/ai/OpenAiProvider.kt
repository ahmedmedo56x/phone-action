package me.phone.action.core.ai

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.buildJsonObject

class OpenAiProvider(
    private val apiKeyProvider: () -> String?,
    private val baseUrl: String = "https://api.openai.com/v1",
    private val client: okhttp3.OkHttpClient = defaultOkHttpClient(),
    override val defaultModel: String = "gpt-4o-mini"
) : AiProvider {

    override val id: String = "openai"
    override val displayName: String = "OpenAI"
    override val supportsConnectionTest: Boolean = true

    override suspend fun generate(request: AiRequest, model: String?): AiResult {
        val key = apiKeyProvider()
        if (key.isNullOrBlank()) return AiResult.Error("OpenAI API key is not configured.")

        val effectiveModel = model?.takeIf { it.isNotBlank() } ?: defaultModel
        val messages = buildList {
            request.systemInstruction?.let {
                add(
                    buildJsonObject {
                        put("role", "system")
                        put("content", it)
                    }
                )
            }
            request.history.takeLast(12).forEach { msg ->
                add(
                    buildJsonObject {
                        put("role", if (msg.role == me.phone.action.data.model.MessageRole.USER) "user" else "assistant")
                        put("content", msg.content)
                    }
                )
            }
            if (request.imageBase64 != null) {
                add(buildJsonObject {
                    put("role", "user")
                    put("content", kotlinx.serialization.json.JsonArray(listOf(
                        buildJsonObject { put("type", "text"); put("text", request.prompt) },
                        buildJsonObject {
                            put("type", "image_url")
                            put("image_url", buildJsonObject { put("url", "data:image/jpeg;base64,${request.imageBase64}") })
                        }
                    )))
                })
            } else {
                add(buildJsonObject { put("role", "user"); put("content", request.prompt) })
            }
        }

        val body = buildJsonObject {
            put("model", effectiveModel)
            put("messages", kotlinx.serialization.json.JsonArray(messages))
            put("temperature", 0.3)
        }.toString()

        return try {
            val (code, respBody) = executePost(
                client,
                "$baseUrl/chat/completions",
                body,
                mapOf(
                    "Authorization" to "Bearer $key",
                    "Content-Type" to "application/json"
                )
            )
            if (code !in 200..299) {
                return AiResult.Error("OpenAI HTTP $code: ${extractError(respBody)}", code)
            }
            val root = AiJson.json.parseToJsonElement(respBody).jsonObject
            val content = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.content
                ?: return AiResult.Error("OpenAI response did not contain message content.")
            val usage = root["usage"]?.jsonObject?.let {
                AiUsage(
                    inputTokens = AiJson.safeInt(it, "prompt_tokens"),
                    outputTokens = AiJson.safeInt(it, "completion_tokens")
                )
            }
            AiResult.Success(AiResponse(content.trim(), effectiveModel, id, usage))
        } catch (e: java.net.SocketTimeoutException) {
            AiResult.Error("OpenAI request timed out.")
        } catch (e: java.io.IOException) {
            AiResult.Error("Network error contacting OpenAI: ${e.message}")
        } catch (e: Exception) {
            AiResult.Error("OpenAI parsing error: ${e.message}")
        }
    }

    override suspend fun testConnection(): ConnectionTestResult {
        val key = apiKeyProvider()
        if (key.isNullOrBlank()) return ConnectionTestResult(false, "API key is empty.")
        return try {
            val (code, body) = executeGet(
                client,
                "$baseUrl/models",
                mapOf("Authorization" to "Bearer $key")
            )
            if (code !in 200..299) {
                return ConnectionTestResult(false, "HTTP $code: ${extractError(body)}")
            }
            val root = AiJson.json.parseToJsonElement(body).jsonObject
            val models = root["data"]?.jsonArray?.mapNotNull {
                runCatching { it.jsonObject["id"]?.jsonPrimitive?.content }.getOrNull()
            }?.sorted() ?: emptyList()
            ConnectionTestResult(true, "Connected. ${models.size} models returned.", models.take(50))
        } catch (e: Exception) {
            ConnectionTestResult(false, "Connection error: ${e.message}")
        }
    }

    private fun extractError(body: String): String {
        val obj = AiJson.extractJsonObject(body)
        return AiJson.safeString(obj?.get("error") as? kotlinx.serialization.json.JsonObject, "message")
            ?: body.take(200)
    }
}
