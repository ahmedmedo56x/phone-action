package me.phone.action.core.execution

import java.util.UUID
import me.phone.action.data.model.ActionRequest
import me.phone.action.data.model.ActionType

/**
 * Pure Kotlin interpreter that classifies user commands into:
 * 1. Single allowlisted device actions
 * 2. Multi-step command sequences (routines or chained commands)
 * 3. AI questions (requires cloud provider or local fallback notice)
 * 4. Screen assistance requests
 *
 * This keeps offline phone commands fully functional without any API key.
 */
object CommandInterpreter {

    data class InterpretedPlan(
        val kind: Kind,
        val actions: List<ActionRequest> = emptyList(),
        val question: String = "",
        val needsConfirmation: Boolean = false,
        val matchedRoutinePhrase: String? = null
    )

    enum class Kind {
        SINGLE_ACTION,
        MULTI_STEP,
        AI_QUESTION,
        SCREEN_HELP,
        EMPTY
    }

    private val settingsKeywords: Map<String, Pair<String, String>> = mapOf(
        "wifi" to ("android.settings.WIFI_SETTINGS" to "Wi-Fi"),
        "wi-fi" to ("android.settings.WIFI_SETTINGS" to "Wi-Fi"),
        "wireless" to ("android.settings.WIFI_SETTINGS" to "Wi-Fi"),
        "wifi_settings" to ("android.settings.WIFI_SETTINGS" to "Wi-Fi"),
        "بلوتوث" to ("android.settings.BLUETOOTH_SETTINGS" to "Bluetooth"),
        "bluetooth" to ("android.settings.BLUETOOTH_SETTINGS" to "Bluetooth"),
        "display" to ("android.settings.DISPLAY_SETTINGS" to "Display"),
        "brightness_settings" to ("android.settings.DISPLAY_SETTINGS" to "Display"),
        "شاشة" to ("android.settings.DISPLAY_SETTINGS" to "Display"),
        "إضاءة" to ("android.settings.DISPLAY_SETTINGS" to "Display"),
        "sound" to ("android.settings.SOUND_SETTINGS" to "Sound"),
        "volume_settings" to ("android.settings.SOUND_SETTINGS" to "Sound"),
        "الصوت" to ("android.settings.SOUND_SETTINGS" to "Sound"),
        "الصوتيات" to ("android.settings.SOUND_SETTINGS" to "Sound"),
        "settings" to ("android.settings.SETTINGS" to "Settings"),
        "setting" to ("android.settings.SETTINGS" to "Settings"),
        "الإعدادات" to ("android.settings.SETTINGS" to "Settings"),
        "ضبط" to ("android.settings.SETTINGS" to "Settings"),
        "إعدادات" to ("android.settings.SETTINGS" to "Settings"),
        "network" to ("android.settings.WIRELESS_SETTINGS" to "Network"),
        "airplane" to ("android.settings.AIRPLANE_MODE_SETTINGS" to "Airplane mode"),
        "طيران" to ("android.settings.AIRPLANE_MODE_SETTINGS" to "Airplane mode"),
        "battery" to ("android.settings.BATTERY_SAVER_SETTINGS" to "Battery"),
        "البطارية" to ("android.settings.BATTERY_SAVER_SETTINGS" to "Battery"),
        "apps" to ("android.settings.APPLICATION_SETTINGS" to "Apps"),
        "التطبيقات" to ("android.settings.APPLICATION_SETTINGS" to "Apps"),
        "app_settings" to ("android.settings.APPLICATION_SETTINGS" to "Apps"),
        "location" to ("android.settings.LOCATION_SOURCE_SETTINGS" to "Location"),
        "الموقع" to ("android.settings.LOCATION_SOURCE_SETTINGS" to "Location"),
        "privacy" to ("android.settings.PRIVACY_SETTINGS" to "Privacy"),
        "الخصوصية" to ("android.settings.PRIVACY_SETTINGS" to "Privacy"),
        "accessibility" to ("android.settings.ACCESSIBILITY_SETTINGS" to "Accessibility"),
        "إمكانية الوصول" to ("android.settings.ACCESSIBILITY_SETTINGS" to "Accessibility"),
        "security" to ("android.settings.SECURITY_SETTINGS" to "Security"),
        "الأمان" to ("android.settings.SECURITY_SETTINGS" to "Security"),
        "storage" to ("android.settings.INTERNAL_STORAGE_SETTINGS" to "Storage"),
        "التخزين" to ("android.settings.INTERNAL_STORAGE_SETTINGS" to "Storage"),
        "date" to ("android.settings.DATE_SETTINGS" to "Date & time"),
        "التاريخ" to ("android.settings.DATE_SETTINGS" to "Date & time"),
        "language_settings" to ("android.settings.LOCALE_SETTINGS" to "Languages"),
        "اللغة" to ("android.settings.LOCALE_SETTINGS" to "Languages"),
        "developer" to ("android.settings.APPLICATION_DEVELOPMENT_SETTINGS" to "Developer options")
    )

    private val commonApps: Map<String, String> = mapOf(
        "whatsapp" to "com.whatsapp",
        "واتساب" to "com.whatsapp",
        "واتس" to "com.whatsapp",
        "youtube" to "com.google.android.youtube",
        "يوتيوب" to "com.google.android.youtube",
        "chrome" to "com.android.chrome",
        "كروم" to "com.android.chrome",
        "browser" to "com.android.chrome",
        "facebook" to "com.facebook.katana",
        "فيسبوك" to "com.facebook.katana",
        "instagram" to "com.instagram.android",
        "انستغرام" to "com.instagram.android",
        "انستا" to "com.instagram.android",
        "telegram" to "org.telegram.messenger",
        "تيليجرام" to "org.telegram.messenger",
        "twitter" to "com.twitter.android",
        "تويتر" to "com.twitter.android",
        "x" to "com.twitter.android",
        "tiktok" to "com.zhiliaoapp.musically",
        "تيك توك" to "com.zhiliaoapp.musically",
        "gmail" to "com.google.android.gm",
        "email" to "com.google.android.gm",
        "mail" to "com.google.android.gm",
        "maps" to "com.google.android.apps.maps",
        "خرائط" to "com.google.android.apps.maps",
        "map" to "com.google.android.apps.maps",
        "camera" to "android.media.action.IMAGE_CAPTURE",
        "كاميرا" to "android.media.action.IMAGE_CAPTURE",
        "الكاميرا" to "android.media.action.IMAGE_CAPTURE",
        "gallery" to "gallery",
        "معرض" to "gallery",
        "photos" to "gallery",
        "spotify" to "com.spotify.music",
        "سبوتيفاي" to "com.spotify.music",
        "spotify" to "com.spotify.music",
        "موسيقى" to "spotify_music_fallback",
        "music" to "spotify_music_fallback",
        "phone" to "dialer",
        "هاتف" to "dialer",
        "اتصال" to "dialer",
        "dialer" to "dialer",
        "contacts" to "contacts",
        "جهات الاتصال" to "contacts",
        "sms" to "sms",
        "messages" to "sms",
        "رسائل" to "sms",
        "رسالة" to "sms",
        "calendar" to "calendar",
        "التقويم" to "calendar",
        "calculator" to "calculator",
        "آلة حاسبة" to "calculator",
        "حاسبة" to "calculator",
        "clock" to "clock",
        "الساعة" to "clock",
        "alarm" to "clock",
        "منبه" to "clock",
        "files" to "files",
        "الملفات" to "files"
    )

    fun interpret(input: String, sensitiveConfirm: Boolean = true, appConfirm: Boolean = false): InterpretedPlan {
        val raw = input.trim()
        if (raw.isEmpty()) return InterpretedPlan(Kind.EMPTY)

        // Split multi-step sequences on common connectors
        val segments = splitSequence(raw)
        if (segments.size > 1) {
            val actions = segments.map { parseSingle(it, sensitiveConfirm, appConfirm) }
            // If any segment is a pure question and none are actionable, treat whole as AI question
            val anyDeviceAction = actions.any { it.type != ActionType.ANSWER_QUESTION }
            if (anyDeviceAction) {
                return InterpretedPlan(
                    kind = Kind.MULTI_STEP,
                    actions = actions,
                    needsConfirmation = actions.any { it.requiresConfirmation }
                )
            }
        }

        val single = parseSingle(raw, sensitiveConfirm, appConfirm)
        return when {
            single.type == ActionType.ANSWER_QUESTION -> {
                if (isScreenQuestion(raw)) {
                    InterpretedPlan(Kind.SCREEN_HELP, question = raw)
                } else {
                    InterpretedPlan(Kind.AI_QUESTION, question = raw)
                }
            }
            else -> InterpretedPlan(
                kind = Kind.SINGLE_ACTION,
                actions = listOf(single),
                needsConfirmation = single.requiresConfirmation
            )
        }
    }

    private fun isScreenQuestion(text: String): Boolean {
        val lower = text.lowercase()
        val screenMarkers = listOf(
            "current screen", "on screen", "this screen", "what is displayed", "what's on my screen",
            "شاشتي", "الشاشة الحالية", "على الشاشة", "المعروض", "ما المعروض"
        )
        return screenMarkers.any { lower.contains(it) } && (lower.startsWith("what") || lower.startsWith("explain") || lower.startsWith("help") || lower.contains("اشرح") || lower.contains("ما "))
    }

    private fun splitSequence(text: String): List<String> {
        val connectors = listOf(" and then ", " then ", " بعدها ", " ثم ", " وبعدها ", " and ", " و")
        var parts = listOf(text)
        for (connector in connectors) {
            val next = mutableListOf<String>()
            for (p in parts) {
                next.addAll(p.split(connector, ignoreCase = true))
            }
            // Only commit connector split if result is still > 1 non-empty parts
            val filtered = next.map { it.trim() }.filter { it.isNotBlank() }
            if (filtered.size > 1) parts = filtered
        }
        // Avoid splitting "open settings and bluetooth"? Connector splitting is safe enough;
        // validate each segment starts with a recognizable action verb when multiple segments exist.
        return parts.filter { it.length >= 2 }
    }

    fun parseSingle(text: String, sensitiveConfirm: Boolean = true, appConfirm: Boolean = false): ActionRequest {
        val trimmed = text.trim().trimEnd('.', '!', '،', '؟', '?')
        val lower = trimmed.lowercase()
        val id = UUID.randomUUID().toString()

        // GO HOME
        if (containsAny(lower, listOf("go home", "home screen", "go to home", "return to home", "الرئيسية", "الشاشة الرئيسية", "ارجع للرئيسية", "للرئيسية"))) {
            return action(id, ActionType.GO_HOME)
        }

        // GO BACK
        if (containsAny(lower, listOf("go back", "press back", "back button", "رجوع", "ارجع", "عودة", "الرجوع"))) {
            return action(id, ActionType.GO_BACK)
        }

        // VOLUME UP
        if (containsAny(lower, listOf("increase volume", "raise volume", "volume up", "turn up", "louder", "ارفع الصوت", "زيادة الصوت", "علي الصوت", "ارفع الصوت"))) {
            return action(id, ActionType.VOLUME_UP)
        }

        // VOLUME DOWN
        if (containsAny(lower, listOf("decrease volume", "lower volume", "volume down", "turn down", "quieter", "اخفض الصوت", "خفض الصوت", "قلل الصوت"))) {
            return action(id, ActionType.VOLUME_DOWN)
        }

        // MUTE
        if (containsAny(lower, listOf("mute", "silent mode", "صامت", "كتم", "اكتم"))) {
            return action(id, ActionType.VOLUME_MUTE)
        }

        // BRIGHTNESS
        if (containsAny(lower, listOf("increase brightness", "brighter", "رفع السطوع", "زيادة السطوع", "زود الإضاءة"))) {
            return action(id, ActionType.BRIGHTNESS_UP)
        }
        if (containsAny(lower, listOf("decrease brightness", "dim screen", "خفض السطوع", "قلل السطوع", "خفف الإضاءة"))) {
            return action(id, ActionType.BRIGHTNESS_DOWN)
        }

        // MEDIA CONTROLS
        if (containsAny(lower, listOf("pause music", "resume music", "play music", "إيقاف الموسيقى", "تشغيل الموسيقى", "استئناف الموسيقى"))) {
            return action(id, ActionType.MEDIA_PLAY_PAUSE)
        }
        if (containsAny(lower, listOf("next track", "next song", "المسار التالي", "الأغنية التالية"))) {
            return action(id, ActionType.MEDIA_NEXT)
        }
        if (containsAny(lower, listOf("previous track", "previous song", "المسار السابق", "الأغنية السابقة"))) {
            return action(id, ActionType.MEDIA_PREVIOUS)
        }

        // WEB SEARCH
        val searchPrefixes = listOf("search for ", "search ", "google ", "find ", "ابحث عن ", "ابحث ", "فتش عن ")
        val searchPrefix = searchPrefixes.firstOrNull { lower.startsWith(it) }
        if (searchPrefix != null) {
            val query = trimmed.removePrefixCaseInsensitive(searchPrefix).trim()
            return action(
                id, ActionType.WEB_SEARCH,
                params = mapOf("query" to query.ifBlank { trimmed }),
                requiresConfirmation = false
            )
        }

        // URL
        val urlPrefix = listOf("open website ", "open url ", "go to https://", "go to http://")
        if (lower.startsWith("https://") || lower.startsWith("http://") || urlPrefix.any { lower.startsWith(it) }) {
            val cleaned = urlPrefix.fold(trimmed) { acc, p -> acc.removePrefixCaseInsensitive(p) }
            val url = if (cleaned.startsWith("http")) cleaned else "https://$cleaned"
            return action(id, ActionType.OPEN_URL, params = mapOf("url" to url))
        }

        // SETTINGS
        val settingsTrigger = listOf("open ", "إفتح ", "افتح ", "فتح ", "")
        if (lower.startsWith("open ") || lower.startsWith("افتح ") || lower.startsWith("إفتح ")) {
            val rest = trimmed.removePrefixCaseInsensitive("open ").removePrefixCaseInsensitive("افتح ").removePrefixCaseInsensitive("إفتح ").trim().lowercase()
            val settingMatch = settingsKeywords.entries.firstOrNull { (k, _) ->
                rest == k || rest.startsWith("$k ") || rest == "the $k"
            }?.value
            if (settingMatch != null) {
                return action(id, ActionType.OPEN_SETTINGS, params = mapOf("action" to settingMatch.first, "label" to settingMatch.second))
            }
        }

        // Direct settings mention like "Open Settings"
        val directSetting = settingsKeywords.entries.firstOrNull { (k, _) ->
            lower == k || lower == "open $k" || lower == "open the $k settings" || lower == "$k settings"
        }
        if (directSetting != null) {
            return action(id, ActionType.OPEN_SETTINGS, params = mapOf("action" to directSetting.value.first, "label" to directSetting.value.second))
        }

        // OPEN APP with explicit verb
        val appPrefixes = listOf("open app ", "open ", "launch ", "start ", "افتح ", "إفتح ", "شغل ", "شغّل ")
        val appPrefix = appPrefixes.firstOrNull { lower.startsWith(it) }
        if (appPrefix != null) {
            val appQuery = trimmed.removePrefixCaseInsensitive(appPrefix).trim()
            val mapped = resolveApp(appQuery)
            val label = appQuery.replaceFirstChar { c -> if (c.isLowerCase()) c.titlecase() else c.toString() }
            return action(
                id,
                ActionType.OPEN_APP,
                params = mapOf("query" to appQuery, "label" to label) + (mapped?.let { mapOf("package" to it) } ?: emptyMap()),
                requiresConfirmation = appConfirm
            )
        }

        // Fallback: question for AI
        return action(id, ActionType.ANSWER_QUESTION)
    }

    private fun resolveApp(query: String): String? {
        val lower = query.lowercase().trim()
        commonApps[lower]?.let { pkg ->
            if (pkg == "gallery") return null
        if (pkg == "spotify_music_fallback") return "com.spotify.music"
            return pkg
        }
        for ((k, v) in commonApps) {
            if (lower == k || lower.startsWith("$k ")) {
                return if (v == "spotify_music_fallback") "com.spotify.music" else v
            }
        }
        return null
    }

    private fun containsAny(text: String, needles: List<String>): Boolean = needles.any { text.contains(it) }

    private fun String.removePrefixCaseInsensitive(prefix: String): String =
        if (this.startsWith(prefix, ignoreCase = true)) this.substring(prefix.length) else this

    private fun action(
        id: String,
        type: ActionType,
        params: Map<String, String> = emptyMap(),
        requiresConfirmation: Boolean = false
    ): ActionRequest {
        val perms = when (type) {
            ActionType.BRIGHTNESS_UP, ActionType.BRIGHTNESS_DOWN -> listOf("android.permission.WRITE_SETTINGS")
            ActionType.GO_HOME, ActionType.GO_BACK -> listOf("me.phone.action.ACCESSIBILITY_OPTIONAL")
            ActionType.PREPARE_MESSAGE -> listOf("android.permission.RECORD_AUDIO?")
            else -> emptyList()
        }
        return ActionRequest(
            actionId = id,
            type = type,
            parameters = params,
            requiredPermissions = perms.filter { !it.endsWith("?") },
            requiresConfirmation = requiresConfirmation
        )
    }
}
