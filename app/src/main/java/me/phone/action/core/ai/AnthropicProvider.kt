package me.phone.action.core.ai

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class AnthropicProvider(
    private val apiKeyProvider: () -> String?,
    private val baseUrl: String = "https://api.anthropic.com/v1",
    private val client: okhttp3.OkHttpClient = defaultOkHttpClient(),
    override val defaultModel: String = "claude-3-5-haiku-latest"
) : AiProvider {

    override val id: String = "anthropic"
    override val displayName: String = "Anthropic"
    override val supportsConnectionTest: Boolean = true

    override suspend fun generate(request: AiRequest, model: String?): AiResult {
        val key = apiKeyProvider()
        if (key.isNullOrBlank()) return AiResult.Error("Anthropic API key is not configured.")
        val effectiveModel = model?.takeIf { it.isNotBlank() } ?: defaultModel

        val messages = buildList {
            request.history.takeLast(12).forEach { msg ->
                add(
                    buildJsonObject {
                        put("role", if (msg.role == me.phone.action.data.model.MessageRole.USER) "user" else "assistant")
                        put("content", msg.content)
                    }
                )
            }
            if (request.imageBase64 != null) {
                add(
                    buildJsonObject {
                        put("role", "user")
                        put("content", kotlinx.serialization.json.JsonArray(listOf(
                            buildJsonObject {
                                put("type", "image")
                                put("source", buildJsonObject {
                                    put("type", "base64")
                                    put("media_type", "image/jpeg")
                                    put("data", request.imageBase64)
                                })
                            },
                            buildJsonObject { put("type", "text"); put("text", request.prompt) }
                        )))
                    }
                )
            } else {
                add(
                    buildJsonObject {
                        put("role", "user")
                        put("content", request.prompt)
                    }
                )
            }
        }

        val body = buildJsonObject {
            put("model", effectiveModel)
            put("max_tokens", 1024)
            put("messages", kotlinx.serialization.json.JsonArray(messages))
            request.systemInstruction?.let { put("system", it) }
        }.toString()

        return try {
            val (code, respBody) = executePost(
                client,
                "$baseUrl/messages",
                body,
                mapOf(
                    "x-api-key" to key,
                    "anthropic-version" to "2023-06-01",
                    "Content-Type" to "application/json"
                )
            )
            if (code !in 200..299) {
                return AiResult.Error("Anthropic HTTP $code: ${extractError(respBody)}", code)
            }
            val root = AiJson.json.parseToJsonElement(respBody).jsonObject
            val contentArray = root["content"]?.jsonArray
            val text = contentArray?.filter { it.jsonObject["type"]?.jsonPrimitive?.content == "text" }
                ?.joinToString("\n") { it.jsonObject["text"]?.jsonPrimitive?.content ?: "" }
                ?.takeIf { it.isNotBlank() }
                ?: return AiResult.Error("Anthropic response contained no text.")
            val usage = root["usage"]?.jsonObject?.let {
                AiUsage(
                    inputTokens = AiJson.safeInt(it, "input_tokens"),
                    outputTokens = AiJson.safeInt(it, "output_tokens")
                )
            }
            AiResult.Success(AiResponse(text.trim(), effectiveModel, id, usage))
        } catch (e: java.net.SocketTimeoutException) {
            AiResult.Error("Anthropic request timed out.")
        } catch (e: java.io.IOException) {
            AiResult.Error("Network error contacting Anthropic: ${e.message}")
        } catch (e: Exception) {
            AiResult.Error("Anthropic parsing error: ${e.message}")
        }
    }

    override suspend fun testConnection(): ConnectionTestResult {
        val key = apiKeyProvider()
        if (key.isNullOrBlank()) return ConnectionTestResult(false, "API key is empty.")
        // Use minimal generation to validate key (Anthropic has no free models list on all plans).
        val result = generate(AiRequest(prompt = "Reply with the word OK.", timeoutSeconds = 20))
        return when (result) {
            is AiResult.Success -> ConnectionTestResult(true, "Connection successful with $defaultModel.")
            is AiResult.Error -> ConnectionTestResult(false, result.message)
        }
    }

    private fun extractError(body: String): String {
        val obj = AiJson.extractJsonObject(body)
        return AiJson.safeString(obj?.get("error") as? kotlinx.serialization.json.JsonObject, "message")
            ?: body.take(200)
    }
}
