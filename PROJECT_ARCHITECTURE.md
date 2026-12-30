# Project Architecture

## Overview

Phone Action uses a single-activity, layered architecture with an independent action execution engine at its center. AI is an optional planning/answering layer above the engine, never a bypass around validation, permissions, or confirmation.

```
UI (Jetpack Compose screens + MainViewModel)
        |
        v
TaskOrchestrator (pipeline coordination, conversation, confirmation, TTS, routines)
        |                         |
        v                         v
CommandInterpreter          AiCoordinator -> AiProvider (OpenAI / Gemini / Anthropic)
(offline rule parser)             |
        |                         v
        |                   AiActionParser (allowlist JSON parser)
        |                         |
        +------------+------------+
                     v
              ExecutionEngine (validation, permissions, Android intents/APIs)
                     |
                     v
       Repositories -> Room (messages, history, routines)
       SettingsDataStore (preferences + setup progress)
       CredentialStore (EncryptedSharedPreferences: API keys, GitHub token)
```

## Package layout (`me.phone.action`)

- `TextActionActivity.kt`: dialog-themed `ComponentActivity` handling `android.intent.action.PROCESS_TEXT` (`text/plain`) with Explain/Summarize or Send to assistant actions.
- `widget/PhoneActionWidget.kt`: `AppWidgetProvider` rendering `res/layout/widget_phone_action.xml` (`res/xml/widget_phone_action.xml` metadata) and launching voice listening when tapped.
- `MainActivity.kt`: single `ComponentActivity`, Hilt entry point, collects theme/language preferences, applies locale via `attachBaseContext` (`LocalizedResourcesContext`, a `ContextWrapper` that overrides `getResources()`) while keeping `LocalContext` as the Activity itself, provides localized `LocalConfiguration` and `LayoutDirection` (`Rtl` for Arabic), recreates itself when `languageTag` changes, and handles the `MediaProjection` activity-result launcher and `phoneaction://` deep links.
- `PhoneActionApplication.kt`: `@HiltAndroidApp` application class.
- `di/AppModule.kt`: Hilt singleton bindings for DataStore, CredentialStore, Room database and DAOs, repositories, OkHttp, AI coordinator, permission manager, execution engine, speech/TTS controllers, orchestrator, and APK update manager.

### `data/`
- `model/Models.kt`: domain enums and data classes (`ActionType`, `ActionStatus`, `ActionRequest`, `TaskState`, `TaskStep`, `ExecutionTask`, `AssistantState`, `MessageRole`, `ChatMessage`, `HistoryFilter`, `ProviderConfig`, `AiProviderId`, `Routine`, `SetupProgress`, `AppPreferences`, `HistoryItem`).
- `model/SetupStateMachine.kt`: pure functions for setup step clamping, visited-step tracking, completion flags, and reset. Unit-tested on the JVM.
- `db/Entities.kt`, `Daos.kt`, `AppDatabase.kt`: Room schema version 1 (`messages`, `history`, `routines`). DAOs expose `Flow` streams for UI observation and `suspend` functions for writes.
- `datastore/SettingsDataStore.kt`: Preferences DataStore storing theme, language, recognition language, TTS settings, confirmation flags, provider/model selections, proxy URL, GitHub repo/workflow coordinates, and `SetupProgress` JSON.
- `datastore/CredentialStore.kt`: `EncryptedSharedPreferences` (`secure_credentials`, AES256_SIV keys / AES256_GCM values) storing `key_<providerId>` API keys and `github_token`. Never logged or written to DataStore/Room.
- `repository/Repositories.kt`: `ConversationRepository`, `HistoryRepository`, `RoutineRepository` map Room entities to domain models and bound command lines (`\n`-separated in SQLite).

### `core/ai/`
- `AiProvider.kt`: common interface (`id`, `displayName`, `testConnection`, `complete`, `analyzeImage`) and `AiResponse` model.
- `OpenAiProvider.kt`, `GeminiProvider.kt`, `AnthropicProvider.kt`: real OkHttp HTTP integrations with provider-specific request/response schemas, bearer or header API key authentication, vision payload support (base64 JPEG image blocks/parts), timeouts, and structured HTTP error reporting.
- `AiHttp.kt`: shared OkHttp client configuration and `kotlinx.serialization.json` helpers (JSON DSL only, no compiler serialization plugin required).
- `AiActionParser.kt`: parses model output into a spoken reply plus a strict allowlist of `ActionRequest`s. Supports raw JSON, JSON embedded in markdown code fences, and falls back to treating non-JSON output as a plain spoken answer with zero actions. Validates URLs (`http`/`https` only), required parameters, settings sections, and confirmation requirements.
- `AiCoordinator.kt`: routes to the configured provider (or reports Local mode), builds system instructions describing the allowlisted JSON schema, includes recent conversation history from Room, and delegates image analysis.

### `core/execution/`
- `CommandInterpreter.kt`: pure Kotlin offline command parser (English and Arabic) for open app, open settings sections, volume up/down/mute, brightness up/down, home/back, web search, URLs, media controls, message drafts, multi-step sequences (`and then`, `then`, `و` connectors), routine trigger phrases, screen-help requests, and general AI questions.
- `ExecutionEngine.kt`: validates `ActionRequest` parameters and URL schemes, checks runtime/special permissions, executes narrow Android intents and system APIs, reports `ActionStatus` (`SUCCEEDED`, `FAILED`, `CANCELLED`, etc.), and supports cancellation via `cancelAll()` / `resetCancellation()`.
- `TaskOrchestrator.kt`: owns `assistantState` (`IDLE`, `LISTENING`, `PROCESSING`, `RESPONDING`, `EXECUTING`, `WAITING_CONFIRMATION`, `PAUSED`, `ERROR`), `currentTask` with `TaskStep` items, `liveTranscript`, `lastResponse`, `pendingConfirmation` (`StateFlow<ActionRequest?>`, resolved via `confirmPendingAction(approved: Boolean)`), `errorMessage`, and `emergencyShutdownActive`. Connects speech recognition callbacks to `onCommand`, manages TTS utterance completion, runs multi-step tasks sequentially, persists history and chat messages, and matches routine trigger phrases.

### `core/voice/`
- `SpeechRecognizerController.kt`: wraps Android `SpeechRecognizer` (`RecognizerIntent` with partial results, configurable language tag), exposes listening state and transcript callbacks, checks recognition service availability, and releases resources properly.
- `TtsController.kt`: wraps `TextToSpeech`, applies user-configured speech rate and pitch, exposes `speaking` and `initialized` state flows, and invokes completion callbacks on utterance completion/error.

### `core/permissions/`
- `PermissionManager.kt`: maps `AppPermission` enum (`MICROPHONE`, `NOTIFICATIONS`, `OVERLAY`, `ACCESSIBILITY`, `BATTERY_OPTIMIZATION`, `WRITE_SETTINGS`) to checks, runtime request arrays, system settings intents, app-details intent, and speech-recognition service detection.

### `core/update/`
- `ApkUpdateManager.kt`: checks GitHub Actions REST API for the latest successful run of the configured workflow (`debug-apk.yml` by default), finds an APK artifact, downloads the artifact zip with progress, extracts the `.apk` entry with a size cap, verifies package name (`me.phone.action`) and signing certificate match via `PackageManager`, writes a new file to MediaStore Downloads (or direct file on Android 8/9) under a temporary name, verifies the written file by reading it back, cleans only verified old `Phone-Action*` APKs of package `me.phone.action`, and renames the new file to `Phone-Action.apk`. Installation always calls `Intent.ACTION_VIEW` via FileProvider so Android shows its installer confirmation UI.

### `service/`
- `FloatingAssistantService.kt`: optional foreground overlay service (`SYSTEM_ALERT_WINDOW`) displaying a draggable Compose bubble with mic, stop, open-app, and close buttons. Uses `TYPE_APPLICATION_OVERLAY` and a foreground notification channel. Exposes `FloatingOverlayState.running`.
- `ScreenCaptureService.kt`: foreground service (`mediaProjection` type on Android 10+/14+) holding a MediaProjection session, capturing a single frame via `ImageReader`/`VirtualDisplay` into an in-memory `Bitmap` compressed as JPEG base64 in `ScreenCaptureState` (`capturing`, `hasFrame`, `error`, `base64Frame`). Never writes screenshots to storage. Must be started via `startForegroundService` with the MediaProjection result data supplied by `MainActivity`.
- `PhoneActionAccessibilityService.kt`: user-enabled accessibility service limited to global Back (`GLOBAL_ACTION_BACK`), global Home (`GLOBAL_ACTION_HOME`), and explicit text-tree reading (`readCurrentScreen()`) that skips password fields and sensitive hints and summarizes visible text, clickable labels, package name, and line count. Performs no automated clicks, typing, or gesture injection.
- `StartTile.kt`: `TileService` (`android.service.quicksettings.action.QS_TILE`, `TOGGLEABLE_TILE=true`) toggling the floating overlay or launching MainActivity to listen via `PendingIntent.startActivityAndCollapse` on Android 14+.
- `PhoneActionNotificationService.kt`: `NotificationListenerService` maintaining `NotificationInbox` (in-memory `StateFlow` of up to 50 recent notifications, cleared on disconnect/destroy; nothing persisted or uploaded automatically).
- `PhoneActionVoiceInteractionService.kt`, `PhoneActionSessionService.kt`, `PhoneActionVoiceSession.kt`: system assistant integration (`VoiceInteractionService`, `VoiceInteractionSessionService` on API 31+, `VoiceInteractionSession` fallback) configured by `res/xml/assistant.xml`. Session requests listening through `IncomingCommandBus` and brings MainActivity to the foreground.
- `IncomingCommandBus.kt`: in-memory singleton bridging user-initiated commands and listen requests from external entry points (tile, widget, text action, voice session, MainActivity intents) into `MainViewModel`.

### `ui/`
- `MainViewModel.kt`: `@HiltViewModel` exposing StateFlows and command methods to all screens.
- `components/Components.kt`: shared Material 3 building blocks (`PhoneActionCard`, `SectionHeader`, `StatusPill`, `StateOrb`, `EmptyState`, `InfoRow`, `PermissionStatusRow`, `GlobalConfirmationDialog`, `ErrorBanner`, state label/color helpers).
- `theme/`: Material 3 color schemes and shapes (light, dark, dynamic-friendly palette).
- `screens/`: `HomeScreen`, `VoiceAssistantScreen`, `ActionsScreen`, `ScreenAssistantScreen`, `HistoryScreen`, `AiModelsScreen`, `PhoneControlScreen`, `AutomationScreen`, `SettingsScreen`, `SecurityPrivacyScreen`, `SetupWizardScreen`.
- `navigation/PhoneActionNavHost.kt`: Navigation Compose graph using a Phone Dive-inspired single-page structure (Home + Setup as primary destinations, no bottom tab bar or More sheet; additional routes Voice, Actions, Screen, History, Automation, Models, Phone Control, Settings, and Security stay registered for the Home advanced-tools section and deep links), global confirmation dialog, global emergency-shutdown banner, setup gating with null-destination guards, and deep-link routing.

## Threading and concurrency

- UI runs on the main thread and collects `StateFlow`/`Flow` via `collectAsState()`.
- Network calls run on `Dispatchers.IO` via OkHttp synchronous calls wrapped in `withContext(Dispatchers.IO)` and bounded by connect/read/write timeouts.
- Room writes use `suspend` functions executed on Room's query executor.
- `ApkUpdateManager` serializes download/deliver operations with a `Mutex` so concurrent update taps cannot corrupt files.

## Localization and RTL

`values/strings.xml` (English) and `values-ar/strings.xml` (Arabic) contain the same key set. `LocaleResolver` maps `AppPreferences.languageTag` (`system`, `en`, `ar`) to a `Locale`.

Two invariants are enforced so localization and Hilt work together:
1. `LocalContext` is never replaced with the raw result of `Context.createConfigurationContext()` (which returns an `android.app.ContextImpl` and causes `HiltViewModelFactory` to throw `IllegalStateException: Expected an activity context`). `LocalContext` remains `MainActivity` (`ComponentActivity`).
2. Locale resources are applied on the Activity's base context in `attachBaseContext` using `LocalizedResourcesContext` (`ContextWrapper` overriding `getResources()`). `SettingsDataStore` maintains a synchronous SharedPreferences mirror (`phone_action_ui_locale`) of `languageTag` so `attachBaseContext` can read it before asynchronous DataStore emits. Compose's `stringResource` reads `LocalContext.current.resources`, so strings, `context.getString`, `LocalConfiguration`, and `LayoutDirection` all resolve consistently in Arabic (RTL) and English (LTR). Changing language in Settings triggers `Activity.recreate()` (guarded by `rememberSaveable` against initial-composition recreation loops).
