package me.phone.action.core.ai

import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class GeminiProvider(
    private val apiKeyProvider: () -> String?,
    private val baseUrl: String = "https://generativelanguage.googleapis.com/v1beta",
    private val client: okhttp3.OkHttpClient = defaultOkHttpClient(),
    override val defaultModel: String = "gemini-2.0-flash"
) : AiProvider {

    override val id: String = "gemini"
    override val displayName: String = "Google Gemini"
    override val supportsConnectionTest: Boolean = true

    override suspend fun generate(request: AiRequest, model: String?): AiResult {
        val key = apiKeyProvider()
        if (key.isNullOrBlank()) return AiResult.Error("Gemini API key is not configured.")
        val effectiveModel = model?.takeIf { it.isNotBlank() } ?: defaultModel

        val contents = buildJsonArray {
            request.history.takeLast(12).forEach { msg ->
                val role = if (msg.role == me.phone.action.data.model.MessageRole.USER) "user" else "model"
                add(
                    buildJsonObject {
                        put("role", role)
                        put("parts", buildJsonArray { add(buildJsonObject { put("text", msg.content) }) })
                    }
                )
            }
            add(
                buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        if (request.imageBase64 != null) {
                            add(buildJsonObject {
                                put("inlineData", buildJsonObject {
                                    put("mimeType", "image/jpeg")
                                    put("data", request.imageBase64)
                                })
                            })
                        }
                        add(buildJsonObject { put("text", request.prompt) })
                    })
                }
            )
        }

        val body = buildJsonObject {
            put("contents", contents)
            request.systemInstruction?.let { sys ->
                put("systemInstruction", buildJsonObject {
                    put("parts", buildJsonArray { add(buildJsonObject { put("text", sys) }) })
                })
            }
            put("generationConfig", buildJsonObject { put("temperature", 0.3) })
        }.toString()

        return try {
            val (code, respBody) = executePost(
                client,
                "$baseUrl/models/$effectiveModel:generateContent?key=$key",
                body,
                mapOf("Content-Type" to "application/json")
            )
            if (code !in 200..299) {
                return AiResult.Error("Gemini HTTP $code: ${extractError(respBody)}", code)
            }
            val root = AiJson.json.parseToJsonElement(respBody).jsonObject
            val text = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("content")?.jsonObject?.get("parts")?.jsonArray
                ?.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.content ?: "" }
                ?.takeIf { it.isNotBlank() }
                ?: return AiResult.Error("Gemini returned no text content (may be blocked or empty).")
            val usageMeta = root["usageMetadata"]?.jsonObject
            AiResult.Success(
                AiResponse(
                    text = text.trim(),
                    model = effectiveModel,
                    providerId = id,
                    usage = usageMeta?.let {
                        AiUsage(
                            inputTokens = AiJson.safeInt(it, "promptTokenCount"),
                            outputTokens = AiJson.safeInt(it, "candidatesTokenCount")
                        )
                    }
                )
            )
        } catch (e: java.net.SocketTimeoutException) {
            AiResult.Error("Gemini request timed out.")
        } catch (e: java.io.IOException) {
            AiResult.Error("Network error contacting Gemini: ${e.message}")
        } catch (e: Exception) {
            AiResult.Error("Gemini parsing error: ${e.message}")
        }
    }

    override suspend fun testConnection(): ConnectionTestResult {
        val key = apiKeyProvider()
        if (key.isNullOrBlank()) return ConnectionTestResult(false, "API key is empty.")
        return try {
            val (code, body) = executeGet(
                client,
                "$baseUrl/models?key=$key",
                emptyMap()
            )
            if (code !in 200..299) {
                return ConnectionTestResult(false, "HTTP $code: ${extractError(body)}")
            }
            val root = AiJson.json.parseToJsonElement(body).jsonObject
            val models = root["models"]?.jsonArray?.mapNotNull {
                it.jsonObject["name"]?.jsonPrimitive?.content?.removePrefix("models/")
            }?.sorted() ?: emptyList()
            ConnectionTestResult(true, "Connected. ${models.size} models available.", models.take(50))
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
