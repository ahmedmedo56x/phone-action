package me.phone.action.core.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.phone.action.data.model.ChatMessage
import me.phone.action.data.model.MessageRole
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

internal object AiJson {
    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    fun messagesToJsonArray(history: List<ChatMessage>, prompt: String): kotlinx.serialization.json.JsonArray {
        val arr = buildJsonArray {
            history.takeLast(12).forEach { msg ->
                if (msg.role != MessageRole.SYSTEM) {
                    add(
                        buildJsonObject {
                            put("role", if (msg.role == MessageRole.USER) "user" else "assistant")
                            put("content", msg.content)
                        }
                    )
                }
            }
            add(
                buildJsonObject {
                    put("role", "user")
                    put("content", prompt)
                }
            )
        }
        return arr
    }

    /** Strips code fences and finds first balanced JSON object in a string. */
    fun extractJsonObject(text: String): JsonObject? {
        val cleaned = text
            .replace("```json", "```")
            .replace("```", "")
            .trim()

        // Try direct parse first
        runCatching { json.parseToJsonElement(cleaned).jsonObject }.getOrNull()?.let { return it }

        val start = cleaned.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escape = false
        for (i in start until cleaned.length) {
            val ch = cleaned[i]
            when {
                escape -> escape = false
                ch == '\\' && inString -> escape = true
                ch == '"' -> inString = !inString
                !inString && ch == '{' -> depth++
                !inString && ch == '}' -> {
                    depth--
                    if (depth == 0) {
                        val candidate = cleaned.substring(start, i + 1)
                        return runCatching { json.parseToJsonElement(candidate).jsonObject }.getOrNull()
                    }
                }
            }
        }
        return null
    }

    fun safeString(obj: JsonObject?, key: String): String? =
        obj?.get(key)?.jsonPrimitive?.contentOrNull

    fun safeInt(obj: JsonObject?, key: String): Int? =
        obj?.get(key)?.jsonPrimitive?.intOrNull
}

internal suspend fun executePost(
    client: OkHttpClient,
    url: String,
    body: String,
    headers: Map<String, String>
): Pair<Int, String> = withContext(Dispatchers.IO) {
    val requestBuilder = Request.Builder().url(url).post(body.toRequestBody("application/json".toMediaType()))
    headers.forEach { (k, v) -> requestBuilder.addHeader(k, v) }
    client.newCall(requestBuilder.build()).execute().use { response ->
        response.code to (response.body?.string() ?: "")
    }
}

internal suspend fun executeGet(
    client: OkHttpClient,
    url: String,
    headers: Map<String, String>
): Pair<Int, String> = withContext(Dispatchers.IO) {
    val requestBuilder = Request.Builder().url(url).get()
    headers.forEach { (k, v) -> requestBuilder.addHeader(k, v) }
    client.newCall(requestBuilder.build()).execute().use { response ->
        response.code to (response.body?.string() ?: "")
    }
}

internal fun defaultOkHttpClient(timeoutSeconds: Long = 30): OkHttpClient =
    OkHttpClient.Builder()
        .connectTimeout(timeoutSeconds, TimeUnit.SECONDS)
        .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
        .writeTimeout(timeoutSeconds, TimeUnit.SECONDS)
        .build()
