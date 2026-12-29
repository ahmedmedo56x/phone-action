package me.phone.action.data.model

/**
 * Types of actions that the Phone Action execution engine knows how to execute.
 * This is an allowlist: AI or user input cannot request arbitrary code execution.
 */
enum class ActionType {
    OPEN_APP,
    OPEN_SETTINGS,
    VOLUME_UP,
    VOLUME_DOWN,
    VOLUME_MUTE,
    BRIGHTNESS_UP,
    BRIGHTNESS_DOWN,
    GO_HOME,
    GO_BACK,
    WEB_SEARCH,
    OPEN_URL,
    PREPARE_MESSAGE,
    MEDIA_PLAY_PAUSE,
    MEDIA_NEXT,
    MEDIA_PREVIOUS,
    RUN_ROUTINE,
    ANSWER_QUESTION,
    SCREEN_HELP
}

enum class ActionStatus {
    PENDING,
    VALIDATING,
    WAITING_CONFIRMATION,
    RUNNING,
    SUCCEEDED,
    FAILED,
    CANCELLED,
    SKIPPED
}

data class ActionRequest(
    val actionId: String,
    val type: ActionType,
    val parameters: Map<String, String> = emptyMap(),
    val requiredPermissions: List<String> = emptyList(),
    val isValid: Boolean = true,
    val validationMessage: String? = null,
    val requiresConfirmation: Boolean = false,
    val status: ActionStatus = ActionStatus.PENDING,
    val resultMessage: String? = null,
    val errorMessage: String? = null
) {
    fun withStatus(
        status: ActionStatus,
        result: String? = resultMessage,
        error: String? = errorMessage
    ): ActionRequest = copy(status = status, resultMessage = result, errorMessage = error)
}

enum class TaskState {
    IDLE,
    PLANNING,
    RUNNING,
    WAITING_CONFIRMATION,
    PAUSED,
    SUCCEEDED,
    FAILED,
    CANCELLED
}

data class TaskStep(
    val index: Int,
    val request: ActionRequest,
    val status: ActionStatus = request.status,
    val detail: String? = null
) {
    val isCompleted: Boolean get() = status == ActionStatus.SUCCEEDED || status == ActionStatus.SKIPPED
    val isPending: Boolean get() = status == ActionStatus.PENDING || status == ActionStatus.WAITING_CONFIRMATION
}

data class ExecutionTask(
    val id: String,
    val title: String,
    val description: String,
    val originalCommand: String,
    val steps: List<TaskStep> = emptyList(),
    val currentStepIndex: Int = -1,
    val state: TaskState = TaskState.IDLE,
    val startedAt: Long = System.currentTimeMillis(),
    val finishedAt: Long? = null,
    val resultSummary: String? = null,
    val errorMessage: String? = null,
    val isRoutine: Boolean = false
) {
    val completedCount: Int get() = steps.count { it.isCompleted }
    val pendingCount: Int get() = steps.count { it.isPending }
}

enum class AssistantState {
    IDLE,
    LISTENING,
    PROCESSING,
    RESPONDING,
    EXECUTING,
    WAITING_CONFIRMATION,
    ERROR,
    PAUSED
}

enum class MessageRole { USER, ASSISTANT, SYSTEM }

data class ChatMessage(
    val id: Long = 0L,
    val role: MessageRole,
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isError: Boolean = false
)

enum class HistoryFilter { ALL, SUCCESS, FAILED, CONVERSATIONS, COMMANDS, TASKS }

data class ProviderConfig(
    val providerId: String = "local",
    val modelName: String = "",
    val baseUrl: String = "",
    val hasApiKey: Boolean = false
)

enum class AiProviderId(val id: String, val defaultModel: String, val displayName: String) {
    LOCAL("local", "", "Local (no cloud AI)"),
    OPENAI("openai", "gpt-4o-mini", "OpenAI"),
    GEMINI("gemini", "gemini-2.0-flash", "Google Gemini"),
    ANTHROPIC("anthropic", "claude-3-5-haiku-latest", "Anthropic");

    companion object {
        fun fromId(id: String?): AiProviderId =
            entries.firstOrNull { it.id == id } ?: LOCAL
    }
}

data class Routine(
    val id: Long = 0L,
    val name: String,
    val description: String = "",
    val phrase: String = "",
    val commands: List<String> = emptyList(),
    val enabled: Boolean = true,
    val activationMethod: String = "voice_or_text",
    val createdAt: Long = System.currentTimeMillis(),
    val lastRunAt: Long? = null,
    val lastRunStatus: String? = null
)

data class SetupProgress(
    val currentStep: Int = 0,
    val welcomeDone: Boolean = false,
    val aiStepDone: Boolean = false,
    val aiSkipped: Boolean = false,
    val permissionsStepDone: Boolean = false,
    val voiceStepDone: Boolean = false,
    val controlStepDone: Boolean = false,
    val completed: Boolean = false,
    val visitedSteps: Set<Int> = emptySet()
)

data class AppPreferences(
    val themeMode: String = "system", // system, light, dark
    val languageTag: String = "system", // system, en, ar
    val recognitionLanguage: String = "en-US",
    val ttsEnabled: Boolean = true,
    val ttsRate: Float = 1.0f,
    val ttsPitch: Float = 1.0f,
    val continuousListening: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val confirmSensitiveActions: Boolean = true,
    val confirmAppLaunch: Boolean = false,
    val aiProvider: String = "local",
    val aiModelOpenAi: String = "gpt-4o-mini",
    val aiModelGemini: String = "gemini-2.0-flash",
    val aiModelAnthropic: String = "claude-3-5-haiku-latest",
    val customProxyUrl: String = "",
    val githubOwner: String = "ahmedmedo56x",
    val githubRepo: String = "phone-action",
    val githubToken: String = "",
    val githubWorkflowId: String = "debug-apk.yml"
)

data class HistoryItem(
    val id: Long,
    val type: String, // command, conversation, task, routine
    val title: String,
    val detail: String,
    val status: String, // success, failed, info
    val timestamp: Long,
    val isRoutine: Boolean = false
)
