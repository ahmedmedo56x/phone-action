package me.phone.action.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.phone.action.core.ai.AiCoordinator
import me.phone.action.core.ai.ConnectionTestResult
import me.phone.action.core.execution.TaskOrchestrator
import me.phone.action.core.permissions.AppPermission
import me.phone.action.core.permissions.PermissionManager
import me.phone.action.core.permissions.PermissionSnapshot
import me.phone.action.core.update.ApkUpdateManager
import me.phone.action.core.update.UpdateStatus
import me.phone.action.core.voice.TtsController
import me.phone.action.data.datastore.CredentialStore
import me.phone.action.data.datastore.SettingsDataStore
import me.phone.action.data.model.AiProviderId
import me.phone.action.data.model.AppPreferences
import me.phone.action.data.model.Routine
import me.phone.action.data.model.SetupProgress
import me.phone.action.data.repository.ConversationRepository
import me.phone.action.data.repository.HistoryRepository
import me.phone.action.data.repository.RoutineRepository
import me.phone.action.service.IncomingCommandBus
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val settings: SettingsDataStore,
    private val credentials: CredentialStore,
    private val orchestrator: TaskOrchestrator,
    val aiCoordinator: AiCoordinator,
    val permissionManager: PermissionManager,
    private val tts: TtsController,
    private val routineRepository: RoutineRepository,
    private val conversationRepository: ConversationRepository,
    private val historyRepository: HistoryRepository,
    val updateManager: ApkUpdateManager
) : ViewModel() {

    val appPreferences: StateFlow<AppPreferences> = settings.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

    val setupProgress: StateFlow<SetupProgress> = settings.setupFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, SetupProgress())

    val permissions = MutableStateFlow<List<PermissionSnapshot>>(emptyList())
    val aiTestState = MutableStateFlow<Pair<String, Boolean>?>(null)
    val aiTestDetail = MutableStateFlow<String?>(null)
    val aiTesting = MutableStateFlow(false)
    val diagnostics = MutableStateFlow<List<String>>(emptyList())
    val micTestResult = MutableStateFlow<String?>(null)

    // Re-exposed orchestrator state for screens
    val assistantState = orchestrator.assistantState
    val liveTranscript = orchestrator.liveTranscript
    val lastResponse = orchestrator.lastResponse
    val errorMessage = orchestrator.errorMessage
    val currentTask = orchestrator.currentTask
    val pendingConfirmation = orchestrator.pendingConfirmation
    val messages: StateFlow<List<me.phone.action.data.model.ChatMessage>> = orchestrator.messages
    val history: StateFlow<List<me.phone.action.data.model.HistoryItem>> = orchestrator.history
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val routines: StateFlow<List<Routine>> = orchestrator.routines
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val updateStatus: StateFlow<UpdateStatus> = updateManager.status
    val ttsSpeaking: StateFlow<Boolean> = tts.speaking
    val emergencyShutdownActive: StateFlow<Boolean> = orchestrator.emergencyShutdownActive
    val ttsInitialized: StateFlow<Boolean> = tts.initialized

    fun clearError() {
        viewModelScope.launch { orchestrator.clearError() }
    }

    init {
        refreshPermissions()
        viewModelScope.launch {
            IncomingCommandBus.pendingCommand.collect { pending ->
                if (!pending.isNullOrBlank()) {
                    IncomingCommandBus.consumeCommand()
                    submitCommand(pending)
                }
            }
        }
        viewModelScope.launch {
            IncomingCommandBus.listenRequested.collect { requested ->
                if (requested) {
                    IncomingCommandBus.consumeListeningRequest()
                    startListening()
                }
            }
        }
    }

    fun refreshPermissions() {
        permissions.value = permissionManager.snapshotAll()
    }

    fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
        viewModelScope.launch { settings.updatePreferences(transform) }
    }

    fun updateSetup(transform: (SetupProgress) -> SetupProgress) {
        viewModelScope.launch { settings.updateSetup(transform) }
    }

    fun goToSetupStep(step: Int) {
        updateSetup { me.phone.action.data.model.SetupStateMachine.goToStep(it, step) }
    }

    fun markSetupStepDone(step: Int, done: Boolean = true, skipped: Boolean = false) {
        updateSetup { me.phone.action.data.model.SetupStateMachine.markStepDone(it, step, done, skipped) }
    }

    fun finishSetup(onDone: () -> Unit = {}) {
        viewModelScope.launch {
            settings.completeSetup()
            onDone()
        }
    }

    fun replaySetup() {
        viewModelScope.launch { settings.resetSetupProgress() }
    }

    // AI Configuration
    fun hasApiKey(provider: AiProviderId): Boolean = credentials.getApiKey(provider.id)?.isNotBlank() == true

    fun saveApiKey(provider: AiProviderId, key: String) {
        credentials.saveApiKey(provider.id, key)
    }

    fun clearApiKey(provider: AiProviderId) {
        credentials.clearApiKey(provider.id)
    }

    fun setProvider(provider: AiProviderId) {
        updatePreferences { it.copy(aiProvider = provider.id) }
    }

    fun setModelForProvider(provider: AiProviderId, model: String) {
        updatePreferences {
            when (provider) {
                AiProviderId.OPENAI -> it.copy(aiModelOpenAi = model)
                AiProviderId.GEMINI -> it.copy(aiModelGemini = model)
                AiProviderId.ANTHROPIC -> it.copy(aiModelAnthropic = model)
                AiProviderId.LOCAL -> it
            }
        }
    }

    fun testConnection(provider: AiProviderId, model: String? = null) {
        if (aiTesting.value) return
        viewModelScope.launch {
            aiTesting.value = true
            aiTestDetail.value = "Testing connection…"
            val result: ConnectionTestResult = aiCoordinator.testProvider(provider, model)
            aiTestState.value = provider.id to result.success
            aiTestDetail.value = result.message
            aiTesting.value = false
        }
    }

    fun runSpeechTest() {
        val prefs = appPreferences.value
        tts.updateSettings(prefs.recognitionLanguage, prefs.ttsRate, prefs.ttsPitch)
        val text = if (prefs.recognitionLanguage.startsWith("ar")) "أهلاً بك في Phone Action. الصوت جاهز." else "Hello! Phone Action voice output is ready."
        viewModelScope.launch(Dispatchers.Main) {
            val ok = tts.speak(text)
            micTestResult.value = if (ok) "Speaking test phrase…" else (tts.statusMessage.value ?: "Speech synthesis is not ready.")
        }
    }

    fun runDiagnostics() {
        viewModelScope.launch {
            val list = mutableListOf<String>()
            val recogOk = orchestrator.speechRecognizer.isAvailable()
            list.add("Speech recognition service: ${if (recogOk) "Available" else "Unavailable on this device"}")
            list.add("TTS engine initialized: ${if (tts.initialized.value) "Yes" else "No / still initializing"}")
            list.add("Microphone permission: ${if (permissionManager.check(AppPermission.MICROPHONE)) "Granted" else "Denied"}")
            list.add("Overlay permission: ${if (permissionManager.check(AppPermission.OVERLAY)) "Granted" else "Denied"}")
            list.add("Accessibility service enabled: ${if (permissionManager.check(AppPermission.ACCESSIBILITY)) "Yes" else "No"}")
            list.add("Modify system settings: ${if (permissionManager.check(AppPermission.WRITE_SETTINGS)) "Granted" else "Denied"}")
            list.add("App version: ${updateManager.currentVersionName()} (${updateManager.currentVersionCode()})")
            list.add("Storage free: ${android.os.Environment.getDataDirectory().freeSpace / (1024 * 1024)} MB")
            diagnostics.value = list
        }
    }

    fun saveGithubToken(token: String) {
        if (token.isBlank()) {
            // Only remove github token, not AI keys
            credentials.clearGithubToken()
        } else {
            credentials.saveGithubToken(token)
        }
    }

    fun clearGithubToken() = credentials.clearGithubToken()

    fun hasGithubToken(): Boolean = credentials.getGithubToken() != null

    // History & privacy
    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch { historyRepository.delete(id) }
    }

    fun clearConversations() {
        viewModelScope.launch { conversationRepository.clearAll() }
    }

    fun clearHistory() {
        viewModelScope.launch { historyRepository.clearAll() }
    }

    fun submitCommand(text: String) = orchestrator.onCommand(text, fromVoice = false)
    fun startListening(lang: String? = null) = orchestrator.startListening(lang)
    fun stopListening() = orchestrator.stopListening()
    fun stopSpeaking() = orchestrator.stopSpeaking()
    fun cancelRequest() = orchestrator.cancelRequest()
    fun pauseAssistant() = orchestrator.pauseAssistant()
    fun resumeAssistant() = orchestrator.resumeAssistant()
    fun retryLast() = orchestrator.retryLastCommand()
    fun confirmPending(approved: Boolean) = orchestrator.confirmPendingAction(approved)
    fun emergencyShutdown() = orchestrator.emergencyShutdown()

    fun clearAllCredentials() {
        credentials.clearAll()
        updatePreferences { it.copy(aiProvider = "local") }
    }

    fun clearRoutines() {
        viewModelScope.launch {
            routines.value.forEach { routineRepository.delete(it.id) }
        }
    }

    fun explainScreen(question: String, useImage: Boolean = false) {
        viewModelScope.launch(Dispatchers.Main) {
            orchestrator.handleScreenExplanation(question, useImage)
        }
    }

    // Routines
    fun saveRoutine(routine: Routine, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            routineRepository.save(routine)
            onSaved()
        }
    }

    fun deleteRoutine(id: Long) {
        viewModelScope.launch { routineRepository.delete(id) }
    }

    fun runRoutine(id: Long) {
        orchestrator.executeRoutine(id)
    }
}
