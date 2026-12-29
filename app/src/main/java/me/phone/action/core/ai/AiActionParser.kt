package me.phone.action.core.ai

import java.util.UUID
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import me.phone.action.data.model.ActionRequest
import me.phone.action.data.model.ActionType

/**
 * Parses AI responses into allowlisted ActionRequests.
 * Only a fixed JSON schema with an `action` or `actions` array of allowlisted types is accepted.
 * Anything else is treated as plain text answer. Never executes shell commands.
 */
object AiActionParser {

    private val allowedActionNames: Map<String, ActionType> = mapOf(
        "open_app" to ActionType.OPEN_APP,
        "open_settings" to ActionType.OPEN_SETTINGS,
        "volume_up" to ActionType.VOLUME_UP,
        "volume_down" to ActionType.VOLUME_DOWN,
        "volume_mute" to ActionType.VOLUME_MUTE,
        "brightness_up" to ActionType.BRIGHTNESS_UP,
        "brightness_down" to ActionType.BRIGHTNESS_DOWN,
        "go_home" to ActionType.GO_HOME,
        "go_back" to ActionType.GO_BACK,
        "web_search" to ActionType.WEB_SEARCH,
        "open_url" to ActionType.OPEN_URL,
        "prepare_message" to ActionType.PREPARE_MESSAGE,
        "media_play_pause" to ActionType.MEDIA_PLAY_PAUSE,
        "media_next" to ActionType.MEDIA_NEXT,
        "media_previous" to ActionType.MEDIA_PREVIOUS,
        "run_routine" to ActionType.RUN_ROUTINE,
        "screen_help" to ActionType.SCREEN_HELP
    )

    data class ParsedAiPlan(
        val spokenText: String,
        val actions: List<ActionRequest>
    )

    fun systemPrompt(): String {
        return """
You are Phone Action, an Android voice assistant. Respond in the user's language (Arabic or English).
Always reply with a single JSON object using this exact schema:
{
  "reply": "short natural language response to speak to the user",
  "actions": [
    { "type": "open_app", "parameters": { "query": "whatsapp" } }
  ]
}
Allowed action types: open_app, open_settings, volume_up, volume_down, volume_mute, brightness_up, brightness_down, go_home, go_back, web_search, open_url, prepare_message, media_play_pause, media_next, media_previous, run_routine, screen_help.
- Use an empty "actions" array when the user only asks a question; put your helpful answer in "reply".
- For settings, pass parameters {"section": "wifi"|"bluetooth"|"display"|"sound"|"battery"|"settings"|"network"|"location"|"accessibility"}.
- For open_app, pass parameters {"query": "<app name>"}.
- For web_search, pass {"query": "..."}.
- For open_url, pass {"url": "https://..."} (never use javascript: or file: URLs).
- Never propose shell commands, code execution, or actions outside the allowed list.
- Keep "reply" concise and safe to read aloud.
        """.trimIndent()
    }

    fun parse(raw: String, defaultConfirm: Boolean = true): ParsedAiPlan {
        val obj = AiJson.extractJsonObject(raw)
            ?: return ParsedAiPlan(spokenText = raw.trim(), actions = emptyList())

        val reply = AiJson.safeString(obj, "reply")
            ?: AiJson.safeString(obj, "response")
            ?: AiJson.safeString(obj, "text")
            ?: ""

        val actionsArray = obj["actions"]?.let { element ->
            runCatching { element.jsonArray }.getOrNull()
        } ?: obj["action"]?.let { element ->
            runCatching { kotlinx.serialization.json.JsonArray(listOf(element)) }.getOrNull()
        }

        val actions = mutableListOf<ActionRequest>()
        actionsArray?.forEach { element ->
            val objEl = runCatching { element.jsonObject }.getOrNull() ?: return@forEach
            val typeName = AiJson.safeString(objEl, "type")?.lowercase()?.trim() ?: return@forEach
            val actionType = allowedActionNames[typeName] ?: return@forEach

            val paramsObj = objEl["parameters"]?.let { runCatching { it.jsonObject }.getOrNull() }
            val params = mutableMapOf<String, String>()
            paramsObj?.forEach { (k, v) ->
                val str = runCatching { v.toString().trim('"') }.getOrNull()
                if (str != null) params[k] = str
            }

            // Normalize settings section into settings action intent
            val mappedParams = if (actionType == ActionType.OPEN_SETTINGS) {
                val section = params["section"] ?: params["label"] ?: "settings"
                val actionStr = mapSectionToIntent(section)
                mapOf("action" to actionStr, "label" to section)
            } else params

            // Schema-level validation (URL schemes, non-blank required fields)
            val invalidReason = validateParameters(actionType, mappedParams)

            actions.add(
                ActionRequest(
                    actionId = objEl.let { AiJson.safeString(it, "actionId") } ?: UUID.randomUUID().toString(),
                    type = actionType,
                    parameters = mappedParams,
                    requiresConfirmation = when (actionType) {
                        ActionType.OPEN_URL, ActionType.PREPARE_MESSAGE -> defaultConfirm
                        else -> false
                    },
                    isValid = invalidReason == null,
                    validationMessage = invalidReason
                )
            )
        }

        return ParsedAiPlan(
            spokenText = reply.ifBlank { if (actions.isNotEmpty()) "" else raw.trim() },
            actions = actions
        )
    }

    fun validateParameters(type: ActionType, params: Map<String, String>): String? {
        return when (type) {
            ActionType.WEB_SEARCH -> {
                if (params["query"].isNullOrBlank()) "web_search requires non-empty 'query'" else null
            }
            ActionType.OPEN_URL -> {
                val url = params["url"] ?: return "open_url requires 'url'"
                if (!url.startsWith("https://") && !url.startsWith("http://")) {
                    "open_url only allows http:// or https:// URLs"
                } else null
            }
            ActionType.OPEN_SETTINGS -> {
                if (params["action"].isNullOrBlank()) "open_settings requires 'action'" else null
            }
            ActionType.OPEN_APP -> {
                if (params["query"].isNullOrBlank() && params["package"].isNullOrBlank()) {
                    "open_app requires 'query' or 'package'"
                } else null
            }
            ActionType.PREPARE_MESSAGE -> {
                if (params["message"].isNullOrBlank() && params["body"].isNullOrBlank()) {
                    "prepare_message requires 'message'"
                } else null
            }
            ActionType.RUN_ROUTINE -> {
                if (params["name"].isNullOrBlank() && params["routineName"].isNullOrBlank()) {
                    "run_routine requires 'name'"
                } else null
            }
            else -> null
        }
    }

    private fun mapSectionToIntent(section: String): String {
        return when (section.lowercase().trim()) {
            "wifi", "wi-fi", "wireless" -> "android.settings.WIFI_SETTINGS"
            "bluetooth" -> "android.settings.BLUETOOTH_SETTINGS"
            "display", "brightness", "screen" -> "android.settings.DISPLAY_SETTINGS"
            "sound", "volume", "audio" -> "android.settings.SOUND_SETTINGS"
            "battery", "battery_saver" -> "android.settings.BATTERY_SAVER_SETTINGS"
            "network", "mobile", "airplane" -> "android.settings.WIRELESS_SETTINGS"
            "location" -> "android.settings.LOCATION_SOURCE_SETTINGS"
            "accessibility" -> "android.settings.ACCESSIBILITY_SETTINGS"
            "apps", "applications" -> "android.settings.APPLICATION_SETTINGS"
            "privacy" -> "android.settings.PRIVACY_SETTINGS"
            "security" -> "android.settings.SECURITY_SETTINGS"
            "storage" -> "android.settings.INTERNAL_STORAGE_SETTINGS"
            "date", "time" -> "android.settings.DATE_SETTINGS"
            else -> "android.settings.SETTINGS"
        }
    }
}
