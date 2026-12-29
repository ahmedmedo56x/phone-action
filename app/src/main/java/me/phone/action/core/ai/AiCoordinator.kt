package me.phone.action.core.ai

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import me.phone.action.data.datastore.CredentialStore
import me.phone.action.data.datastore.SettingsDataStore
import me.phone.action.data.model.AppPreferences
import me.phone.action.data.model.AiProviderId

/**
 * Coordinates AI provider configuration, credentials and requests.
 * The execution engine does NOT depend on this class (separation of concerns).
 */
class AiCoordinator(
    private val context: Context,
    private val settings: SettingsDataStore,
    private val credentials: CredentialStore
) {
    val preferences: Flow<AppPreferences> = settings.preferencesFlow

    fun getApiKeyFor(provider: AiProviderId): String? = credentials.getApiKey(provider.id)

    fun saveApiKey(provider: AiProviderId, key: String) {
        credentials.saveApiKey(provider.id, key)
    }

    fun clearApiKey(provider: AiProviderId) {
        credentials.clearApiKey(provider.id)
    }

    fun hasApiKey(provider: AiProviderId): Boolean = !getApiKeyFor(provider).isNullOrBlank()

    fun modelFor(provider: AiProviderId, prefs: AppPreferences): String = when (provider) {
        AiProviderId.OPENAI -> prefs.aiModelOpenAi
        AiProviderId.GEMINI -> prefs.aiModelGemini
        AiProviderId.ANTHROPIC -> prefs.aiModelAnthropic
        AiProviderId.LOCAL -> ""
    }

    fun buildProvider(provider: AiProviderId): AiProvider? {
        return when (provider) {
            AiProviderId.LOCAL -> null
            AiProviderId.OPENAI -> OpenAiProvider(
                apiKeyProvider = { getApiKeyFor(AiProviderId.OPENAI) },
                baseUrl = customBaseUrlOr(prefsFlowSnapshot(), "https://api.openai.com/v1"),
                defaultModel = prefsFlowValue().aiModelOpenAi
            )
            AiProviderId.GEMINI -> GeminiProvider(
                apiKeyProvider = { getApiKeyFor(AiProviderId.GEMINI) },
                defaultModel = prefsFlowValue().aiModelGemini
            )
            AiProviderId.ANTHROPIC -> AnthropicProvider(
                apiKeyProvider = { getApiKeyFor(AiProviderId.ANTHROPIC) },
                defaultModel = prefsFlowValue().aiModelAnthropic
            )
        }
    }

    private var cachedPrefs: AppPreferences = AppPreferences()
    private var cachedAt: Long = 0L

    private fun prefsFlowValue(): AppPreferences {
        return try {
            kotlinx.coroutines.runBlocking { settings.preferencesFlow.first() }
        } catch (e: Exception) {
            AppPreferences()
        }
    }

    private fun prefsFlowSnapshot(): AppPreferences = prefsFlowValue()

    private fun customBaseUrlOr(prefs: AppPreferences, fallback: String): String {
        return prefs.customProxyUrl.trim().takeIf { it.isNotBlank() && it.startsWith("https://") } ?: fallback
    }

    suspend fun activeProvider(): AiProvider? {
        val prefs = settings.preferencesFlow.first()
        val providerId = AiProviderId.fromId(prefs.aiProvider)
        return buildProvider(providerId)
    }

    suspend fun askQuestion(prompt: String, history: List<me.phone.action.data.model.ChatMessage>): AiResult {
        val prefs = settings.preferencesFlow.first()
        val providerId = AiProviderId.fromId(prefs.aiProvider)
        if (providerId == AiProviderId.LOCAL) {
            return AiResult.Error("No cloud AI provider is configured. Open AI Models to select a provider and add your API key.")
        }
        val provider = buildProvider(providerId)
            ?: return AiResult.Error("Provider unavailable.")
        val model = modelFor(providerId, prefs)
        val enrichedHistory = history
        return provider.generate(
            AiRequest(
                prompt = prompt,
                history = enrichedHistory,
                systemInstruction = AiActionParser.systemPrompt()
            ),
            model = model
        )
    }

    suspend fun testProvider(provider: AiProviderId, model: String? = null): ConnectionTestResult {
        val aiProvider = when (provider) {
            AiProviderId.LOCAL -> return ConnectionTestResult(true, "Local commands do not require network AI.")
            AiProviderId.OPENAI -> OpenAiProvider(
                apiKeyProvider = { getApiKeyFor(AiProviderId.OPENAI) },
                baseUrl = customBaseUrlOr(prefsFlowValue(), "https://api.openai.com/v1"),
                defaultModel = model?.takeIf { it.isNotBlank() } ?: prefsFlowValue().aiModelOpenAi
            )
            AiProviderId.GEMINI -> GeminiProvider(
                apiKeyProvider = { getApiKeyFor(AiProviderId.GEMINI) },
                defaultModel = model?.takeIf { it.isNotBlank() } ?: prefsFlowValue().aiModelGemini
            )
            AiProviderId.ANTHROPIC -> AnthropicProvider(
                apiKeyProvider = { getApiKeyFor(AiProviderId.ANTHROPIC) },
                defaultModel = model?.takeIf { it.isNotBlank() } ?: prefsFlowValue().aiModelAnthropic
            )
        }
        return aiProvider.testConnection()
    }
}
