# Phone Action

Phone Action is a native Android voice-controlled assistant written in Kotlin with Jetpack Compose and Material 3. Its package name is `me.phone.action` in all build variants, and its distributed APK filename is always `Phone-Action.apk`.

Phone Action executes real, allowlisted Android actions (opening apps and settings, volume, brightness, web search, URLs, home/back navigation, media keys, message drafts, and user-defined routines) without requiring an AI provider. An optional cloud AI provider (OpenAI, Google Gemini, or Anthropic) adds question answering, natural-language action planning, and screen assistance.

## Core properties

- Package ID: `me.phone.action` (debug and release)
- APK filename: `Phone-Action.apk`
- Languages: English and Arabic with full RTL/LTR layout direction handling
- Minimum SDK: 26 (Android 8.0); Target and Compile SDK: 35
- UI: Jetpack Compose, Material 3, Navigation Compose, single-page home layout (Phone Dive-inspired) with no bottom tab bar and an expandable advanced tools section
- Dependency injection: Hilt
- Persistence: Room (`phone_action.db`), Preferences DataStore (`settings`), EncryptedSharedPreferences (`secure_credentials`)
- No emojis are used anywhere in application strings or user-facing output.
- No hardcoded API keys, no fake or demo AI responses, and no shell-command execution.
- No silent APK installation: installing always opens Android's system package installer prompt.

## Main areas in the app

| Area | What it does |
|---|---|
| Setup Wizard (6 steps) | Welcome, AI provider, Permissions, Voice test, Phone control, Review. Progress persists across app restarts. |
| Home (single-page layout) | Phone Dive-inspired unified page: status and mic button, text command box, setup progress card, AI model/API key editor, voice settings, behavior toggles, essential permissions, notification access, widget/tile shortcuts, expandable advanced tools, and recent activity. |
| Voice Assistant | Real `SpeechRecognizer` input, live partial transcript, TTS playback controls, pause/resume, retry, pending confirmation dialog. |
| Actions | Categorized quick actions, app launcher search, settings shortcuts, URL opener, message-draft composer, routine shortcuts. |
| Screen Assistant | Consent-based MediaProjection screenshot explanation via cloud AI vision, or accessibility text-only reading (excludes password fields). |
| History | Persistent Room history of executed actions, routines, and AI tasks with status and detail, search and delete. |
| Automation (Routines) | User-defined named command sequences with optional trigger phrases, enable/disable switch, run now, edit, delete. |
| AI Models | Configure OpenAI, Gemini, Anthropic, or Local-only mode. Save/clear API keys in encrypted storage, select model, test real HTTP connection, optional custom proxy URL. |
| Phone Control | Permission status and direct system-settings shortcuts, floating overlay toggle, accessibility status, quick capability buttons, diagnostics. |
| Settings | Theme (system/light/dark), language (system/English/Arabic), TTS rate/pitch/test, recognition language, confirmation preferences, GitHub update source and token, check/download/deliver updates, version info. |
| Security & Privacy | Confirmation switches, permission overview, delete conversations/history/API keys, privacy details, Emergency Shutdown and explicit Re-enable. |

## Platform integrations (Phone Dive parity)

- Accessibility service (`PhoneActionAccessibilityService`) for optional phone control.
- Quick Settings tile (`StartTile`) to toggle the floating assistant or open voice listening.
- Home screen widget (`PhoneActionWidget`) to start voice interaction from the launcher.
- Text selection action (`TextActionActivity` for `PROCESS_TEXT`) to explain, summarize, or send selected text to the assistant.
- Voice interaction service (`PhoneActionVoiceInteractionService` and `PhoneActionSessionService`) so Phone Action can be selected as the system assistant app.
- Notification listener (`PhoneActionNotificationService`) with opt-in notification access; summaries stay in memory only.

## Safety model

1. Allowlisted execution only: `ActionType` defines 18 action types (15 device action types plus `RUN_ROUTINE`, `ANSWER_QUESTION`, and `SCREEN_HELP` orchestration types). AI output is parsed strictly against the executable action allowlist; unknown action names (such as shell execution or arbitrary code) are discarded and never run.
2. No shell execution: the app never executes `sh`, `su`, shell scripts, or downloaded executable code.
3. Confirmation gates: sensitive actions (opening external URLs, message drafts, and any action flagged by settings) go through a confirmation dialog (`GlobalConfirmationDialog`) before execution. App-launch confirmation is optional in Security settings.
4. Message preparation does not send: `PREPARE_MESSAGE` opens an SMS composer or Android share sheet pre-filled with text. The user must press Send in the messaging app.
5. Screen access requires explicit consent: screen capture uses Android's MediaProjection consent dialog for each capture session and processes a single JPEG frame in memory (base64) without writing screenshots to disk. Accessibility text reading excludes password/PIN fields and runs only when requested.
6. Emergency Shutdown blocks commands and microphone activation until the user explicitly taps Re-enable assistant.

## AI providers

Phone Action works immediately in **Local** mode with zero configuration for device commands. For natural conversation and screen vision, choose a provider in AI Models (or the AI provider step in the Setup Wizard):

- OpenAI (`https://api.openai.com/v1/chat/completions`, default model `gpt-4o-mini`)
- Google Gemini (`https://generativelanguage.googleapis.com/v1beta/models/<model>:generateContent`, default model `gemini-2.0-flash`)
- Anthropic (`https://api.anthropic.com/v1/messages`, default model `claude-3-5-haiku-latest`)

If a cloud request fails (missing key, network error, non-200 HTTP status, quota error), the app reports the real HTTP error and never fabricates a response.

## Building and getting the APK

Android builds run on GitHub Actions (`ubuntu-latest`) with JDK 17:

- `.github/workflows/android-ci.yml`: unit tests, lint, debug assembly, package-name verification via `aapt`, uploads `Phone-Action-apk` artifact containing `Phone-Action.apk`.
- `.github/workflows/debug-apk.yml`: unit tests, debug assembly, package-name verification, uploads `Phone-Action-apk` artifact containing `Phone-Action.apk`. This is also the workflow the in-app update checker queries by default.
- `.github/workflows/release.yml`: release unit tests, release lint, release assembly (signed when `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` secrets are configured; otherwise unsigned with a warning annotation).

See `BUILD_GUIDE.md`, `GITHUB_ACTIONS.md`, and `APK_DELIVERY.md` for full details.

## Documentation map

- `PROJECT_ARCHITECTURE.md` — module and layer design, data flow, threading, storage
- `FEATURES.md` — complete feature list and real behavior limits
- `SETUP_GUIDE.md` — installing and configuring the app on a phone
- `BUILD_GUIDE.md` — local and CI build instructions, signing, version overrides
- `GITHUB_ACTIONS.md` — workflows, artifacts, secrets, and in-app updates
- `PERMISSIONS_AND_PRIVACY.md` — every permission, why it is needed, and data handling
- `TESTING.md` — unit tests, lint, CI verification, and how to run tests
- `IMPLEMENTATION_STATUS.md` — honest implementation and verification status
- `APK_DELIVERY.md` — safe delivery and replacement rules for `Phone-Action.apk`
