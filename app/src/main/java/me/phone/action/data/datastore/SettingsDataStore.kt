package me.phone.action.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import me.phone.action.data.model.AppPreferences
import me.phone.action.data.model.SetupProgress

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "phone_action_settings"
)

class SettingsDataStore(private val context: Context) {

    companion object {
        /**
         * Synchronous mirror of language_tag so MainActivity.attachBaseContext can apply the
         * locale before DataStore can emit asynchronously. DataStore remains the source of truth.
         */
        const val LOCALE_MIRROR_PREFS = "phone_action_ui_locale"
        const val KEY_LANGUAGE_TAG_MIRROR = "language_tag"
    }

    private val localeMirror = context.getSharedPreferences(LOCALE_MIRROR_PREFS, Context.MODE_PRIVATE)

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LANGUAGE_TAG = stringPreferencesKey("language_tag")
        val RECOGNITION_LANGUAGE = stringPreferencesKey("recognition_language")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val TTS_RATE = floatPreferencesKey("tts_rate")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val CONTINUOUS_LISTENING = booleanPreferencesKey("continuous_listening")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val CONFIRM_SENSITIVE = booleanPreferencesKey("confirm_sensitive_actions")
        val CONFIRM_APP_LAUNCH = booleanPreferencesKey("confirm_app_launch")
        val AI_PROVIDER = stringPreferencesKey("ai_provider")
        val AI_MODEL_OPENAI = stringPreferencesKey("ai_model_openai")
        val AI_MODEL_GEMINI = stringPreferencesKey("ai_model_gemini")
        val AI_MODEL_ANTHROPIC = stringPreferencesKey("ai_model_anthropic")
        val CUSTOM_PROXY_URL = stringPreferencesKey("custom_proxy_url")
        val GITHUB_OWNER = stringPreferencesKey("github_owner")
        val GITHUB_REPO = stringPreferencesKey("github_repo")
        val GITHUB_WORKFLOW_ID = stringPreferencesKey("github_workflow_id")

        // Setup progress
        val SETUP_CURRENT_STEP = intPreferencesKey("setup_current_step")
        val SETUP_WELCOME_DONE = booleanPreferencesKey("setup_welcome_done")
        val SETUP_AI_DONE = booleanPreferencesKey("setup_ai_done")
        val SETUP_AI_SKIPPED = booleanPreferencesKey("setup_ai_skipped")
        val SETUP_PERMS_DONE = booleanPreferencesKey("setup_perms_done")
        val SETUP_VOICE_DONE = booleanPreferencesKey("setup_voice_done")
        val SETUP_CONTROL_DONE = booleanPreferencesKey("setup_control_done")
        val SETUP_COMPLETED = booleanPreferencesKey("setup_completed")
        val SETUP_VISITED_STEPS = stringPreferencesKey("setup_visited_steps")
    }

    val preferencesFlow: Flow<AppPreferences> = context.settingsDataStore.data.map { p ->
        AppPreferences(
            themeMode = p[Keys.THEME_MODE] ?: "system",
            languageTag = p[Keys.LANGUAGE_TAG] ?: "system",
            recognitionLanguage = p[Keys.RECOGNITION_LANGUAGE] ?: "en-US",
            ttsEnabled = p[Keys.TTS_ENABLED] ?: true,
            ttsRate = p[Keys.TTS_RATE] ?: 1.0f,
            ttsPitch = p[Keys.TTS_PITCH] ?: 1.0f,
            continuousListening = p[Keys.CONTINUOUS_LISTENING] ?: false,
            notificationsEnabled = p[Keys.NOTIFICATIONS_ENABLED] ?: true,
            confirmSensitiveActions = p[Keys.CONFIRM_SENSITIVE] ?: true,
            confirmAppLaunch = p[Keys.CONFIRM_APP_LAUNCH] ?: false,
            aiProvider = p[Keys.AI_PROVIDER] ?: "local",
            aiModelOpenAi = p[Keys.AI_MODEL_OPENAI] ?: "gpt-4o-mini",
            aiModelGemini = p[Keys.AI_MODEL_GEMINI] ?: "gemini-2.0-flash",
            aiModelAnthropic = p[Keys.AI_MODEL_ANTHROPIC] ?: "claude-3-5-haiku-latest",
            customProxyUrl = p[Keys.CUSTOM_PROXY_URL] ?: "",
            githubOwner = p[Keys.GITHUB_OWNER] ?: "ahmedmedo56x",
            githubRepo = p[Keys.GITHUB_REPO] ?: "phone-action",
            githubWorkflowId = p[Keys.GITHUB_WORKFLOW_ID] ?: "debug-apk.yml"
        )
    }

    val setupFlow: Flow<SetupProgress> = context.settingsDataStore.data.map { p ->
        val visitedRaw = p[Keys.SETUP_VISITED_STEPS] ?: ""
        val visited = visitedRaw.split(",")
            .filter { it.isNotBlank() }
            .mapNotNull { it.toIntOrNull() }
            .toSet()
        SetupProgress(
            currentStep = p[Keys.SETUP_CURRENT_STEP] ?: 0,
            welcomeDone = p[Keys.SETUP_WELCOME_DONE] ?: false,
            aiStepDone = p[Keys.SETUP_AI_DONE] ?: false,
            aiSkipped = p[Keys.SETUP_AI_SKIPPED] ?: false,
            permissionsStepDone = p[Keys.SETUP_PERMS_DONE] ?: false,
            voiceStepDone = p[Keys.SETUP_VOICE_DONE] ?: false,
            controlStepDone = p[Keys.SETUP_CONTROL_DONE] ?: false,
            completed = p[Keys.SETUP_COMPLETED] ?: false,
            visitedSteps = visited
        )
    }

    suspend fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
        val current = preferencesFlow.first()
        val updated = transform(current)
        context.settingsDataStore.edit { p ->
            p[Keys.THEME_MODE] = updated.themeMode
            p[Keys.LANGUAGE_TAG] = updated.languageTag
            p[Keys.RECOGNITION_LANGUAGE] = updated.recognitionLanguage
            p[Keys.TTS_ENABLED] = updated.ttsEnabled
            p[Keys.TTS_RATE] = updated.ttsRate
            p[Keys.TTS_PITCH] = updated.ttsPitch
            p[Keys.CONTINUOUS_LISTENING] = updated.continuousListening
            p[Keys.NOTIFICATIONS_ENABLED] = updated.notificationsEnabled
            p[Keys.CONFIRM_SENSITIVE] = updated.confirmSensitiveActions
            p[Keys.CONFIRM_APP_LAUNCH] = updated.confirmAppLaunch
            p[Keys.AI_PROVIDER] = updated.aiProvider
            p[Keys.AI_MODEL_OPENAI] = updated.aiModelOpenAi
            p[Keys.AI_MODEL_GEMINI] = updated.aiModelGemini
            p[Keys.AI_MODEL_ANTHROPIC] = updated.aiModelAnthropic
            p[Keys.CUSTOM_PROXY_URL] = updated.customProxyUrl
            p[Keys.GITHUB_OWNER] = updated.githubOwner
            p[Keys.GITHUB_REPO] = updated.githubRepo
            p[Keys.GITHUB_WORKFLOW_ID] = updated.githubWorkflowId
        }
        localeMirror.edit().putString(KEY_LANGUAGE_TAG_MIRROR, updated.languageTag).apply()
    }

    suspend fun updateSetup(transform: (SetupProgress) -> SetupProgress) {
        val current = setupFlow.first()
        val updated = transform(current)
        context.settingsDataStore.edit { p ->
            p[Keys.SETUP_CURRENT_STEP] = updated.currentStep
            p[Keys.SETUP_WELCOME_DONE] = updated.welcomeDone
            p[Keys.SETUP_AI_DONE] = updated.aiStepDone
            p[Keys.SETUP_AI_SKIPPED] = updated.aiSkipped
            p[Keys.SETUP_PERMS_DONE] = updated.permissionsStepDone
            p[Keys.SETUP_VOICE_DONE] = updated.voiceStepDone
            p[Keys.SETUP_CONTROL_DONE] = updated.controlStepDone
            p[Keys.SETUP_COMPLETED] = updated.completed
            p[Keys.SETUP_VISITED_STEPS] = updated.visitedSteps.joinToString(",")
        }
    }

    suspend fun completeSetup() {
        updateSetup {
            it.copy(
                completed = true,
                welcomeDone = true,
                aiStepDone = true,
                permissionsStepDone = true,
                voiceStepDone = true,
                controlStepDone = true
            )
        }
    }

    suspend fun resetSetupProgress() {
        updateSetup { SetupProgress() }
    }

    /** Emergency privacy action: stop all persisted setup completion? No, keep user config; reset only sensitive toggles. */
    suspend fun disableContinuousAndFloatingPrefs() {
        context.settingsDataStore.edit { p ->
            p[Keys.CONTINUOUS_LISTENING] = false
        }
    }
}
