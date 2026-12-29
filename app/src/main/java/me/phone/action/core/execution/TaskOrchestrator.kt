package me.phone.action.core.execution

import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.phone.action.core.ai.AiActionParser
import me.phone.action.core.ai.AiCoordinator
import me.phone.action.core.ai.AiResult
import me.phone.action.core.permissions.AppPermission
import me.phone.action.core.permissions.PermissionManager
import me.phone.action.core.voice.SpeechRecognizerController
import me.phone.action.core.voice.TtsController
import me.phone.action.data.datastore.CredentialStore
import me.phone.action.data.datastore.SettingsDataStore
import me.phone.action.data.model.ActionRequest
import me.phone.action.data.model.ActionStatus
import me.phone.action.data.model.ActionType
import me.phone.action.data.model.AppPreferences
import me.phone.action.data.model.AssistantState
import me.phone.action.data.model.ChatMessage
import me.phone.action.data.model.ExecutionTask
import me.phone.action.data.model.HistoryFilter
import me.phone.action.data.model.MessageRole
import me.phone.action.data.model.TaskState
import me.phone.action.data.model.TaskStep
import me.phone.action.data.repository.ConversationRepository
import me.phone.action.data.repository.HistoryRepository
import me.phone.action.data.repository.RoutineRepository
import java.util.UUID

/**
 * Central business-logic coordinator. Lives as an application-scoped singleton.
 * Presentation (ViewModels) observes StateFlows and calls methods on it.
 */
class TaskOrchestrator(
    private val context: Context,
    private val settings: SettingsDataStore,
    private val credentials: CredentialStore,
    private val aiCoordinator: AiCoordinator,
    private val permissionManager: PermissionManager,
    private val executionEngine: ExecutionEngine,
    private val conversationRepo: ConversationRepository,
    private val historyRepo: HistoryRepository,
    private val routineRepo: RoutineRepository,
    val speechRecognizer: SpeechRecognizerController,
    val tts: TtsController
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _assistantState = MutableStateFlow(AssistantState.IDLE)
    val assistantState: StateFlow<AssistantState> = _assistantState.asStateFlow()

    private val _liveTranscript = MutableStateFlow("")
    val liveTranscript: StateFlow<String> = _liveTranscript.asStateFlow()

    private val _lastResponse = MutableStateFlow<String?>(null)
    val lastResponse: StateFlow<String?> = _lastResponse.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _currentTask = MutableStateFlow<ExecutionTask?>(null)
    val currentTask: StateFlow<ExecutionTask?> = _currentTask.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<ActionRequest?>(null)
    val pendingConfirmation: StateFlow<ActionRequest?> = _pendingConfirmation.asStateFlow()

    private val _isListeningContinuous = MutableStateFlow(false)
    val isListeningContinuous: StateFlow<Boolean> = _isListeningContinuous.asStateFlow()

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    val messages: StateFlow<List<ChatMessage>> = conversationRepo.observeMessages()
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val history = historyRepo.items

    val routines = routineRepo.routines

    private var activeJob: Job? = null
    private val confirmationMutex = Mutex()
    private var confirmationDeferred: CompletableDeferred<Boolean>? = null
    private var lastUserCommand: String? = null
    private val _emergencyShutdownActive = MutableStateFlow(false)
    val emergencyShutdownActive: StateFlow<Boolean> = _emergencyShutdownActive.asStateFlow()

    init {
        speechRecognizer.addFinalResultListener { recognized ->
            val clean = recognized.trim()
            if (clean.isNotBlank() && !isPausedNow()) {
                _liveTranscript.value = clean
                onCommand(clean, fromVoice = true)
            }
        }
    }

    val preferences: StateFlow<AppPreferences> = settings.preferencesFlow
        .stateIn(scope, SharingStarted.Eagerly, AppPreferences())

    fun clearError() {
        _errorMessage.value = null
    }

    fun clearResponse() {
        _lastResponse.value = null
    }

    private fun isPausedNow(): Boolean = _isPaused.value

    fun pauseAssistant() {
        _isPaused.value = true
        _assistantState.value = AssistantState.PAUSED
        speechRecognizer.cancelListening()
        tts.stopSpeaking()
    }

    fun resumeAssistant() {
        _emergencyShutdownActive.value = false
        _isPaused.value = false
        clearError()
        _assistantState.value = AssistantState.IDLE
    }

    fun startListening(languageOverride: String? = null) {
        clearError()
        if (_emergencyShutdownActive.value) {
            _errorMessage.value = "Emergency shutdown is active. Tap Resume in Security & Privacy or Voice to re-enable the assistant."
            return
        }
        _isPaused.value = false
        if (!permissionManager.check(AppPermission.MICROPHONE)) {
            _errorMessage.value = "Microphone permission is required for voice input."
            _assistantState.value = AssistantState.ERROR
            return
        }
        if (!speechRecognizer.isAvailable()) {
            _errorMessage.value = "Speech recognition is not available on this device."
            _assistantState.value = AssistantState.ERROR
            return
        }
        val prefs = preferences.value
        speechRecognizer.languageTag = languageOverride ?: prefs.recognitionLanguage
        tts.stopSpeaking()
        _liveTranscript.value = ""
        _assistantState.value = AssistantState.LISTENING
        speechRecognizer.startListening(prefs.continuousListening)
        _isListeningContinuous.value = prefs.continuousListening
    }

    fun stopListening() {
        _isListeningContinuous.value = false
        speechRecognizer.stopListening()
        if (_assistantState.value == AssistantState.LISTENING) {
            _assistantState.value = AssistantState.PROCESSING
        }
    }

    fun stopSpeaking() {
        tts.stopSpeaking()
        if (_assistantState.value == AssistantState.RESPONDING) {
            _assistantState.value = AssistantState.IDLE
        }
    }

    fun cancelRequest() {
        _pendingConfirmation.value = null
        confirmationDeferred?.complete(false)
        confirmationDeferred = null
        activeJob?.cancel()
        speechRecognizer.cancelListening()
        tts.stopSpeaking()
        executionEngine.cancelAll()
        scope.launch {
            val current = _currentTask.value
            if (current != null && (current.state == TaskState.RUNNING || current.state == TaskState.WAITING_CONFIRMATION || current.state == TaskState.PLANNING)) {
                val updatedSteps = current.steps.map { step ->
                    if (step.status == ActionStatus.PENDING || step.status == ActionStatus.WAITING_CONFIRMATION || step.status == ActionStatus.RUNNING) {
                        step.copy(status = ActionStatus.CANCELLED, detail = "Cancelled by user.")
                    } else step
                }
                _currentTask.value = current.copy(
                    steps = updatedSteps,
                    state = TaskState.CANCELLED,
                    finishedAt = System.currentTimeMillis(),
                    errorMessage = "Cancelled by user."
                )
            }
            _assistantState.value = AssistantState.IDLE
        }
    }

    fun emergencyShutdown() {
        _emergencyShutdownActive.value = true
        _isListeningContinuous.value = false
        cancelRequest()
        tts.stopSpeaking()
        speechRecognizer.cancelListening()
        scope.launch {
            settings.disableContinuousAndFloatingPrefs()
            context.stopService(android.content.Intent(context, me.phone.action.service.FloatingAssistantService::class.java))
        }
        _assistantState.value = AssistantState.IDLE
        _lastResponse.value = "Emergency shutdown executed. Microphone, speech output, and floating window stopped."
    }

    fun isEmergencyShutdownActive(): Boolean = _emergencyShutdownActive.value

    fun confirmPendingAction(approved: Boolean) {
        _pendingConfirmation.value = null
        confirmationDeferred?.complete(approved)
        confirmationDeferred = null
    }

    /** Main entry point for both voice transcripts and typed commands. */
    fun onCommand(text: String, fromVoice: Boolean = false) {
        if (_emergencyShutdownActive.value) {
            _errorMessage.value = "Emergency shutdown is active. Re-enable the assistant before running commands."
            return
        }
        _isPaused.value = false
        val clean = text.trim()
        if (clean.isBlank()) return

        lastUserCommand = clean
        _errorMessage.value = null

        activeJob?.cancel()
        confirmationDeferred?.complete(false)
        confirmationDeferred = null

        activeJob = scope.launch {
            handleCommand(clean, fromVoice)
        }
    }

    fun retryLastCommand() {
        lastUserCommand?.let { onCommand(it, fromVoice = false) }
    }

    private suspend fun handleCommand(command: String, fromVoice: Boolean) {
        val prefs = settings.preferencesFlow.first()
        tts.updateSettings(prefs.recognitionLanguage, prefs.ttsRate, prefs.ttsPitch)
        speechRecognizer.languageTag = prefs.recognitionLanguage

        withContext(Dispatchers.Main) { conversationRepo.addMessage(MessageRole.USER, command) }

        // 1. Check saved routine activation phrases first (exact/normalized match)
        val enabledRoutines = routineRepo.getEnabled()
        val routineMatch = enabledRoutines.firstOrNull { r ->
            val phrase = r.phrase.trim().lowercase()
            phrase.isNotBlank() && (command.lowercase() == phrase || command.lowercase() == "run $phrase" || command.lowercase() == "تشغيل $phrase")
        }
        if (routineMatch != null) {
            executeRoutineInternal(routineMatch.id, command)
            return
        }

        // 2. Interpret command locally (allowlisted intent interpreter)
        val plan = CommandInterpreter.interpret(
            command,
            sensitiveConfirm = prefs.confirmSensitiveActions,
            appConfirm = prefs.confirmAppLaunch
        )

        when (plan.kind) {
            CommandInterpreter.Kind.EMPTY -> return
            CommandInterpreter.Kind.SINGLE_ACTION, CommandInterpreter.Kind.MULTI_STEP -> {
                executeActionsPlan(
                    title = if (plan.kind == CommandInterpreter.Kind.MULTI_STEP) "Multi-step command" else plan.actions.first().type.toFriendlyTitle(),
                    description = "From: $command",
                    originalCommand = command,
                    actions = plan.actions,
                    isRoutine = false,
                    prefs = prefs
                )
            }
            CommandInterpreter.Kind.SCREEN_HELP -> {
                handleScreenExplanation(question = command, useImage = false)
            }
            CommandInterpreter.Kind.AI_QUESTION -> {
                handleAiQuestion(command, fromVoice)
            }
        }
    }

    private suspend fun handleAiQuestion(question: String, fromVoice: Boolean) {
        val prefs = settings.preferencesFlow.first()
        val providerId = me.phone.action.data.model.AiProviderId.fromId(prefs.aiProvider)

        if (providerId == me.phone.action.data.model.AiProviderId.LOCAL || !aiCoordinator.hasApiKey(providerId)) {
            val msg = if (providerId == me.phone.action.data.model.AiProviderId.LOCAL) {
                "That looks like a question rather than a phone command. Configure an AI provider in AI Models to ask open-ended questions. You can still say things like \"Open WhatsApp\", \"Volume up\", \"Go home\", or \"Search for...\"."
            } else {
                "No API key is saved for $providerId. Add your key in AI Models, or continue with phone commands like \"Open Settings\"."
            }
            _assistantState.value = AssistantState.RESPONDING
            conversationRepo.addMessage(MessageRole.ASSISTANT, msg)
            historyRepo.record("conversation", question, msg, "info")
            _lastResponse.value = msg
            if (prefs.ttsEnabled) {
                speakAndAwaitEnd(msg)
            }
            _assistantState.value = AssistantState.IDLE
            return
        }

        _assistantState.value = AssistantState.PROCESSING
        val history = conversationRepo.getRecentContext(10).dropLast(1) // exclude just-added user message
        val result = aiCoordinator.askQuestion(question, history)
        when (result) {
            is AiResult.Success -> {
                val parsed = AiActionParser.parse(result.response.text, defaultConfirm = prefs.confirmSensitiveActions)
                if (parsed.actions.isNotEmpty()) {
                    val summary = parsed.spokenText.ifBlank { "I prepared ${parsed.actions.size} action(s)." }
                    if (summary.isNotBlank()) {
                        _assistantState.value = AssistantState.RESPONDING
                        conversationRepo.addMessage(MessageRole.ASSISTANT, summary)
                    }
                    executeActionsPlan(
                        title = "AI proposed actions",
                        description = question,
                        originalCommand = question,
                        actions = parsed.actions,
                        isRoutine = false,
                        prefs = prefs,
                        prefixNote = parsed.spokenText
                    )
                } else {
                    val reply = result.response.text
                    _lastResponse.value = reply
                    conversationRepo.addMessage(MessageRole.ASSISTANT, reply)
                    historyRepo.record("conversation", question, reply, "success")
                    _assistantState.value = AssistantState.RESPONDING
                    if (prefs.ttsEnabled) speakAndAwaitEnd(reply)
                    _assistantState.value = AssistantState.IDLE
                }
            }
            is AiResult.Error -> {
                _errorMessage.value = result.message
                _assistantState.value = AssistantState.ERROR
                conversationRepo.addMessage(MessageRole.ASSISTANT, "AI error: ${result.message}", isError = true)
                historyRepo.record("conversation", question, result.message, "failed")
            }
        }
    }

    private suspend fun speakAndAwaitEnd(text: String) {
        val ttsJob = scope.coroutineContext[Job]
        withContext(Dispatchers.Main) {
            tts.speak(text)
        }
        // Poll speaking state briefly until TTS finishes (or timeout at text-length dependent bound)
        val maxWaitMs = (text.length * 95L).coerceIn(1500L, 30000L)
        var waited = 0L
        // Small grace period for utterance start
        kotlinx.coroutines.delay(250)
        while (tts.speaking.value && waited < maxWaitMs) {
            kotlinx.coroutines.delay(150)
            waited += 150
        }
    }

    private suspend fun executeActionsPlan(
        title: String,
        description: String,
        originalCommand: String,
        actions: List<ActionRequest>,
        isRoutine: Boolean,
        prefs: AppPreferences,
        prefixNote: String = "",
        routineId: Long? = null
    ) {
        executionEngine.resetCancellation()
        _assistantState.value = AssistantState.EXECUTING

        val steps = actions.mapIndexed { index, req ->
            val validated = executionEngine.validate(req)
            TaskStep(index = index, request = validated, status = validated.status.takeIf { !validated.isValid } ?: ActionStatus.PENDING)
        }

        val task = ExecutionTask(
            id = UUID.randomUUID().toString(),
            title = title,
            description = description,
            originalCommand = originalCommand,
            steps = steps,
            currentStepIndex = -1,
            state = TaskState.RUNNING,
            isRoutine = isRoutine
        )
        _currentTask.value = task

        var anyFailure = false
        var failureSummary: String? = null
        val spokenNotes = mutableListOf<String>()

        for ((index, step) in steps.withIndex()) {
            if (activeJob?.isCancelled == true) break

            val currentReq = step.request
            if (!currentReq.isValid || step.status == ActionStatus.FAILED) {
                _currentTask.value = _currentTask.value?.let { t ->
                    t.copy(
                        currentStepIndex = index,
                        steps = t.steps.mapIndexed { i, s ->
                            if (i == index) s.copy(status = ActionStatus.FAILED, detail = currentReq.validationMessage ?: "Invalid action parameters.") else s
                        }
                    )
                }
                anyFailure = true
                failureSummary = currentReq.validationMessage
                continue
            }

            // Confirmation handling
            if (currentReq.requiresConfirmation && prefs.confirmSensitiveActions) {
                val deferred = CompletableDeferred<Boolean>()
                confirmationMutex.withLock {
                    confirmationDeferred = deferred
                }
                _currentTask.value = _currentTask.value?.let { t ->
                    t.copy(
                        state = TaskState.WAITING_CONFIRMATION,
                        currentStepIndex = index,
                        steps = t.steps.mapIndexed { i, s -> if (i == index) s.copy(status = ActionStatus.WAITING_CONFIRMATION) else s }
                    )
                }
                _assistantState.value = AssistantState.WAITING_CONFIRMATION
                _pendingConfirmation.value = currentReq

                val approved = try {
                    deferred.await()
                } catch (e: Exception) {
                    false
                }
                _pendingConfirmation.value = null

                if (!approved) {
                    _currentTask.value = _currentTask.value?.let { t ->
                        val updated = t.steps.mapIndexed { i, s ->
                            when {
                                i == index -> s.copy(status = ActionStatus.CANCELLED, detail = "Not confirmed by user.")
                                s.status == ActionStatus.PENDING -> s.copy(status = ActionStatus.SKIPPED)
                                else -> s
                            }
                        }
                        t.copy(steps = updated, state = TaskState.CANCELLED, finishedAt = System.currentTimeMillis(), errorMessage = "Cancelled at confirmation step.")
                    }
                    conversationRepo.addMessage(MessageRole.ASSISTANT, "Action cancelled — confirmation was declined.")
                    historyRepo.record("task", title, "User declined confirmation.", "failed", isRoutine)
                    routineId?.let { routineRepo.recordResult(it, false) }
                    _assistantState.value = AssistantState.IDLE
                    return
                }
            }

            _currentTask.value = _currentTask.value?.let { t ->
                t.copy(
                    state = TaskState.RUNNING,
                    currentStepIndex = index,
                    steps = t.steps.mapIndexed { i, s -> if (i == index) s.copy(status = ActionStatus.RUNNING) else s }
                )
            }
            _assistantState.value = AssistantState.EXECUTING

            val result = withContext(Dispatchers.Main) {
                executionEngine.execute(currentReq)
            }

            if (result.status == ActionStatus.SUCCEEDED || result.status == ActionStatus.SKIPPED) {
                result.resultMessage?.let { spokenNotes.add(it) }
            } else {
                anyFailure = true
                failureSummary = result.errorMessage
                result.errorMessage?.let { spokenNotes.add("Step ${index + 1} failed: $it") }
            }

            _currentTask.value = _currentTask.value?.let { t ->
                t.copy(
                    steps = t.steps.mapIndexed { i, s ->
                        if (i == index) s.copy(status = result.status, request = result, detail = result.resultMessage ?: result.errorMessage) else s
                    }
                )
            }
        }

        val finalState = if (activeJob?.isCancelled == true) TaskState.CANCELLED else if (anyFailure) TaskState.FAILED else TaskState.SUCCEEDED
        val summary = when {
            finalState == TaskState.CANCELLED -> "Task cancelled."
            anyFailure -> "Completed with errors: ${failureSummary ?: "one or more steps failed"}"
            else -> spokenNotes.filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Done." }
        }

        _currentTask.value = _currentTask.value?.let {
            it.copy(
                state = finalState,
                finishedAt = System.currentTimeMillis(),
                resultSummary = if (!anyFailure) summary else it.resultSummary,
                errorMessage = if (anyFailure) summary else null
            )
        }

        if (prefixNote.isNotBlank()) {
            conversationRepo.addMessage(MessageRole.ASSISTANT, prefixNote)
        }
        conversationRepo.addMessage(MessageRole.ASSISTANT, summary, isError = finalState != TaskState.SUCCEEDED)

        historyRepo.record(
            type = if (isRoutine) "routine" else if (actions.size > 1) "task" else "command",
            title = title,
            detail = "Request: $originalCommand\nResult: $summary",
            status = if (finalState == TaskState.SUCCEEDED) "success" else "failed",
            isRoutine = isRoutine
        )

        routineId?.let { routineRepo.recordResult(it, finalState == TaskState.SUCCEEDED) }

        _lastResponse.value = summary
        if (prefs.ttsEnabled) {
            _assistantState.value = AssistantState.RESPONDING
            speakAndAwaitEnd(summary)
        }
        if (_assistantState.value != AssistantState.ERROR) {
            _assistantState.value = AssistantState.IDLE
        }
    }

    fun executeRoutine(routineId: Long) {
        scope.launch {
            executeRoutineInternal(routineId, "User tapped Run")
        }
    }

    fun executeRoutineByName(name: String) {
        scope.launch {
            val match = routineRepo.getEnabled().firstOrNull { it.name.equals(name, ignoreCase = true) || it.name.contains(name, ignoreCase = true) }
            if (match != null) executeRoutineInternal(match.id, "Routine name: $name")
            else {
                _errorMessage.value = "No enabled routine named \"$name\"."
            }
        }
    }

    private suspend fun executeRoutineInternal(routineId: Long, trigger: String) {
        val all = routineRepo.routines.first()
        val routine = all.firstOrNull { it.id == routineId }
        if (routine == null || !routine.enabled) {
            _errorMessage.value = "Routine is not available or disabled."
            return
        }
        if (routine.commands.isEmpty()) {
            _errorMessage.value = "Routine \"${routine.name}\" has no commands."
            return
        }

        conversationRepo.addMessage(MessageRole.USER, "Run routine: ${routine.name}")

        val prefs = settings.preferencesFlow.first()
        val actions = mutableListOf<ActionRequest>()
        routine.commands.forEach { cmd ->
            val plan = CommandInterpreter.interpret(cmd, prefs.confirmSensitiveActions, prefs.confirmAppLaunch)
            when (plan.kind) {
                CommandInterpreter.Kind.SINGLE_ACTION, CommandInterpreter.Kind.MULTI_STEP -> {
                    actions.addAll(plan.actions)
                }
                CommandInterpreter.Kind.SCREEN_HELP -> {
                    actions.add(ActionRequest(UUID.randomUUID().toString(), ActionType.SCREEN_HELP))
                }
                CommandInterpreter.Kind.AI_QUESTION -> {
                    // Skip AI questions inside routines? No - keep predictable: reject non-action steps cleanly.
                    actions.add(
                        ActionRequest(
                            actionId = UUID.randomUUID().toString(),
                            type = ActionType.WEB_SEARCH,
                            parameters = mapOf("query" to cmd),
                            isValid = false,
                            validationMessage = "Routine step \"$cmd\" is a question, not an allowlisted device action. Use a search action like \"search for $cmd\"."
                        )
                    )
                }
                CommandInterpreter.Kind.EMPTY -> Unit
            }
        }

        executeActionsPlan(
            title = routine.name,
            description = routine.description.ifBlank { "Routine sequence" },
            originalCommand = trigger,
            actions = actions,
            isRoutine = true,
            prefs = prefs,
            routineId = routine.id
        )
    }

    suspend fun handleScreenExplanation(question: String, useImage: Boolean) {
        val prefs = settings.preferencesFlow.first()
        _assistantState.value = AssistantState.PROCESSING

        val summary = me.phone.action.service.PhoneActionAccessibilityService.instance?.readCurrentScreen()

        if (useImage) {
            val imgB64 = me.phone.action.service.ScreenCaptureState.state.value.imageBase64
            if (imgB64 == null) {
                val msg = "No screen capture is available yet. Tap 'Capture screen for help' and approve the system prompt."
                conversationRepo.addMessage(MessageRole.ASSISTANT, msg)
                _assistantState.value = AssistantState.ERROR
                _errorMessage.value = msg
                return
            }
            val providerId = me.phone.action.data.model.AiProviderId.fromId(prefs.aiProvider)
            val provider = aiCoordinator.buildProvider(providerId)
            if (provider == null || !aiCoordinator.hasApiKey(providerId)) {
                val msg = "Explaining a captured screenshot requires a cloud AI provider with an API key. Add one in AI Models."
                conversationRepo.addMessage(MessageRole.ASSISTANT, msg)
                _lastResponse.value = msg
                _assistantState.value = AssistantState.IDLE
                return
            }
            val model = aiCoordinator.modelFor(providerId, prefs)
            val prompt = "Explain clearly what is shown on this Android screen and how to use it. Answer in the user's language (Arabic or English). Question: $question"
            val res = provider.generate(
                me.phone.action.core.ai.AiRequest(
                    prompt = prompt,
                    imageBase64 = imgB64
                ),
                model = model
            )
            when (res) {
                is AiResult.Success -> {
                    conversationRepo.addMessage(MessageRole.ASSISTANT, res.response.text)
                    _lastResponse.value = res.response.text
                    historyRepo.record("screen", "Screen screenshot explanation", res.response.text, "success")
                    if (prefs.ttsEnabled) {
                        _assistantState.value = AssistantState.RESPONDING
                        speakAndAwaitEnd(res.response.text)
                    }
                    _assistantState.value = AssistantState.IDLE
                }
                is AiResult.Error -> {
                    _errorMessage.value = res.message
                    _assistantState.value = AssistantState.ERROR
                    conversationRepo.addMessage(MessageRole.ASSISTANT, res.message, isError = true)
                }
            }
            return
        }

        // Text-based screen help via accessibility tree (no screenshot needed)
        if (summary == null) {
            val msg = "Screen reading is unavailable. Enable Phone Action in Accessibility settings (Phone Control screen) so it can read visible on-screen text. Password fields are never read."
            conversationRepo.addMessage(MessageRole.ASSISTANT, msg)
            _lastResponse.value = msg
            _errorMessage.value = msg
            _assistantState.value = AssistantState.ERROR
            return
        }

        if (summary.isEmpty) {
            val msg = "No readable text is currently exposed on screen by ${summary.appPackage ?: "the foreground app"}. Some apps do not expose text to accessibility services."
            conversationRepo.addMessage(MessageRole.ASSISTANT, msg)
            _lastResponse.value = msg
            _assistantState.value = AssistantState.IDLE
            return
        }

        val localContext = buildString {
            append("App: ${summary.appPackage ?: "unknown"}\n")
            append("Visible text:\n")
            summary.lines.take(60).forEach { append("- ").append(it).append("\n") }
            if (summary.clickableLabels.isNotEmpty()) {
                append("Buttons/clickable elements: ").append(summary.clickableLabels.take(25).joinToString(", ")).append("\n")
            }
        }

        val providerId = me.phone.action.data.model.AiProviderId.fromId(prefs.aiProvider)
        if (providerId != me.phone.action.data.model.AiProviderId.LOCAL && aiCoordinator.hasApiKey(providerId)) {
            val history = conversationRepo.getRecentContext(6)
            val fullPrompt = "Screen context:\n$localContext\n\nUser request: $question"
            val result = aiCoordinator.askQuestion(fullPrompt, history)
            when (result) {
                is AiResult.Success -> {
                    val parsed = AiActionParser.parse(result.response.text)
                    val reply = parsed.spokenText.ifBlank { result.response.text }
                    conversationRepo.addMessage(MessageRole.ASSISTANT, reply)
                    _lastResponse.value = reply
                    historyRepo.record("screen", "Screen help: $question", reply, "success")
                    if (prefs.ttsEnabled) {
                        _assistantState.value = AssistantState.RESPONDING
                        speakAndAwaitEnd(reply)
                    }
                    _assistantState.value = AssistantState.IDLE
                    return
                }
                is AiResult.Error -> {
                    // Fall through to local summary and report AI failure clearly
                    conversationRepo.addMessage(MessageRole.ASSISTANT, "AI screen analysis failed (${result.message}). Showing local text summary instead.", isError = true)
                }
            }
        }

        // Local, honest summary without AI
        val localSummary = buildString {
            append("Foreground app: ${summary.appPackage ?: "unknown"}. ")
            append("Found ${summary.lines.size} visible text items. ")
            summary.lines.take(15).forEach { append("\n• $it") }
            if (summary.lines.size > 15) append("\n… and ${summary.lines.size - 15} more items.")
            if (summary.sensitiveExcludedCount > 0) append("\n(${summary.sensitiveExcludedCount} sensitive/password field(s) excluded).")
            append("\n\nTip: Configure an AI provider in AI Models for natural-language explanations and contextual answers.")
        }
        conversationRepo.addMessage(MessageRole.ASSISTANT, localSummary)
        _lastResponse.value = localSummary
        historyRepo.record("screen", "Screen help: $question", localSummary, "success")
        if (prefs.ttsEnabled) {
            _assistantState.value = AssistantState.RESPONDING
            speakAndAwaitEnd(localSummary)
        }
        _assistantState.value = AssistantState.IDLE
    }

    private fun ActionType.toFriendlyTitle(): String = when (this) {
        ActionType.OPEN_APP -> "Open app"
        ActionType.OPEN_SETTINGS -> "Open settings"
        ActionType.VOLUME_UP -> "Increase volume"
        ActionType.VOLUME_DOWN -> "Decrease volume"
        ActionType.VOLUME_MUTE -> "Mute volume"
        ActionType.BRIGHTNESS_UP -> "Increase brightness"
        ActionType.BRIGHTNESS_DOWN -> "Decrease brightness"
        ActionType.GO_HOME -> "Go home"
        ActionType.GO_BACK -> "Go back"
        ActionType.WEB_SEARCH -> "Web search"
        ActionType.OPEN_URL -> "Open URL"
        ActionType.PREPARE_MESSAGE -> "Prepare message"
        ActionType.MEDIA_PLAY_PAUSE -> "Play / Pause media"
        ActionType.MEDIA_NEXT -> "Next track"
        ActionType.MEDIA_PREVIOUS -> "Previous track"
        ActionType.RUN_ROUTINE -> "Run routine"
        ActionType.ANSWER_QUESTION -> "Answer question"
        ActionType.SCREEN_HELP -> "Screen help"
    }
}
