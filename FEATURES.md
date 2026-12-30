# Features

This document describes what Phone Action actually implements and where real Android platform boundaries apply.

## 1. Local command execution (no API key required)

`CommandInterpreter` handles these commands offline in English and Arabic:

| Capability | Example English | Example Arabic | Android mechanism |
|---|---|---|---|
| Open known app | "Open WhatsApp" | "افتح واتساب" | Package lookup map or installed-app label search -> `getLaunchIntentForPackage` |
| Open app by label | "Open Chrome" | "افتح الكاميرا" (mapped labels) | Launch intent for resolved package |
| Open settings page | "Open Wi-Fi settings", "Open Bluetooth settings" | "افتح إعدادات الواي فاي" | `Settings.*_SETTINGS` action intents |
| Volume up / down / mute | "Volume up", "Mute" | "ارفع الصوت", "كتم الصوت" | `AudioManager.adjustStreamVolume` on `STREAM_MUSIC` |
| Brightness up / down | "Increase brightness" | "زيادة السطوع" | `Settings.System.SCREEN_BRIGHTNESS` (requires Write Settings permission) |
| Home / Back | "Go home", "Go back" | "الشاشة الرئيسية", "رجوع" | `CATEGORY_HOME` intent for Home; Accessibility global action or Back intent fallback for Back |
| Web search | "Search for Android 15" | "ابحث عن الطقس" | Browser query URL intent (`https://www.google.com/search?q=...`) |
| Open URL | "https://example.com" | URL text | `ACTION_VIEW` with scheme whitelist (`http`/`https` only); confirmation-gated by default |
| Media keys | "Play pause", "Next track" | "تشغيل", "المقطع التالي" | `AudioManager.dispatchMediaKeyEvent` |
| Prepare message | "Send message hello" | "اكتب رسالة مرحبا" | `ACTION_SENDTO` (`smsto:`) or `ACTION_SEND` chooser. Never auto-sends. Confirmation-gated. |
| Multi-step chains | "Volume up and then open WhatsApp" | Multi-command connectors | Sequential execution via `TaskOrchestrator` |

Unsupported or unrecognized natural-language requests fall into `AI_QUESTION`. In Local mode with no cloud provider configured, the app responds honestly that cloud AI is needed for open-ended questions while device commands still work.

## 2. Cloud AI providers (OpenAI, Gemini, Anthropic)

- Real HTTPS calls via OkHttp. No mock responses and no hardcoded keys.
- API keys stored in `EncryptedSharedPreferences` (`CredentialStore`) and attached per request.
- Model names configurable per provider.
- Optional custom base/proxy URL per configuration (`customProxyUrl`); a security note in AI Models warns that traffic sent through a third-party proxy is visible to the proxy operator.
- `testConnection` performs a minimal real request and reports either success with model detail or the exact failure reason / HTTP status.
- AI responses requesting actions are constrained to JSON with allowlisted action names (`open_app`, `open_settings`, `volume_up`, `volume_down`, `volume_mute`, `brightness_up`, `brightness_down`, `go_home`, `go_back`, `web_search`, `open_url`, `prepare_message`, `media_play_pause`, `media_next`, `media_previous`). Non-allowlisted action names are dropped.

## 3. Voice input and speech output

- Real Android `SpeechRecognizer` via `SpeechRecognizerController` with partial results and language tag selection (`en-US`, `ar-SA`, `ar-EG`).
- Real `TextToSpeech` via `TtsController` with toggle, rate slider (0.5x-2.0x), pitch slider (0.5-1.8), and Test Speech button.
- Microphone and speech test in Setup Wizard step 4 and Settings.
- Continuous-listening preference available in Settings.
- Voice requires Google Speech Services or another installed recognition service and the `RECORD_AUDIO` runtime permission.

## 4. Six-step persistent setup wizard

Steps:
0. Welcome — capabilities, limits, privacy summary.
1. AI provider — Local, OpenAI, Gemini, Anthropic; save key and test connection; "Continue without AI" option.
2. Permissions — microphone, notifications, overlay, accessibility, write settings, battery optimization with live status and direct settings buttons.
3. Voice — recognition language, TTS test, microphone listening test with live transcript.
4. Phone Control — floating overlay launch, accessibility status, write-settings status, confirmation toggles.
5. Review — per-step completion status, provider and language summary, Finish button.

Persistence: `SetupProgress` (current step, visited steps, per-step booleans, completion flag) is saved in Preferences DataStore after each transition and survives process death and app restarts. Setup can be replayed from Settings.

## 5. Floating overlay assistant

- Optional foreground service showing a small draggable Compose bubble above other apps (`SYSTEM_ALERT_WINDOW`).
- Bubble actions: mic (starts listening / command flow), stop (cancels speech/task), open Phone Action, close overlay.
- Tied to `FloatingAssistantService` lifecycle and `FloatingOverlayState.running`; can be stopped from the bubble or Phone Control.

## 6. Consent-based screen assistance

Two explicit, user-initiated modes:

1. Screenshot vision (`MainViewModel.explainScreen(question, useImage = true)`):
   - User taps "Capture screen" which launches Android's system `MediaProjection` consent dialog via `MainActivity`.
   - `ScreenCaptureService` (foreground service of type `mediaProjection`) captures one JPEG frame in memory and stores it base64-encoded in `ScreenCaptureState` (not written to disk).
   - Tapping Explain sends that captured frame to the active cloud AI provider's vision endpoint with the user's question.
   - Sending screen pixels to OpenAI/Gemini/Anthropic requires a configured cloud API key; in Local mode without a key the app states this clearly.
2. Accessibility text mode (`MainViewModel.explainScreen(question, useImage = false)`):
   - Calls `PhoneActionAccessibilityService.readCurrentScreen()` after the user enables the service in Android Accessibility settings.
   - Traverses visible text nodes, skipping password/sensitive fields (and counting excluded nodes).
   - Sends text context to the configured cloud AI provider if one is selected with an API key, and otherwise (or if the AI request fails, with an explicit notice) presents an on-device summary of visible text items and app package.

## 7. Automation routines

- Create, edit, enable/disable, run immediately, and delete named routines.
- Fields: name, description, trigger phrase, ordered command lines (one per line), enabled flag.
- Trigger phrases are matched in `CommandInterpreter`/`TaskOrchestrator` before generic parsing.
- Routines execute through the exact same validation, permission, and confirmation pipeline as individual commands. Execution results update `lastRunAt`/`lastRunStatus` and History.
- Activation method is user-driven (tapping Run or saying/typing the trigger phrase in the assistant). Phone Action does not run background cron triggers or silently listen in the background for wake words.

## 8. History and conversation persistence

- Room database `phone_action.db` with tables for chat messages, execution history, and routines.
- History records action type, title, detail/status, timestamp, and routine flag.
- History screen supports filtering/searching and per-item or bulk deletion.
- Security screen provides confirmed deletion of conversations, history, and stored API keys/tokens.

## 9. Security, privacy, and emergency controls

- Sensitive actions (external URLs, prepared messages, flagged AI actions) require confirmation via dialog unless disabled by the user.
- Optional app-launch confirmation (`confirmAppLaunch`).
- Emergency Shutdown immediately cancels ongoing execution, stops TTS and speech recognition, and blocks new commands and microphone starts until the user explicitly taps Re-enable assistant.
- No emojis in UI strings, notifications, or assistant fallback text.

## 10. In-app update check and safe APK delivery

- Checks GitHub Actions for latest successful run of the configured workflow (default `debug-apk.yml` in `ahmedmedo56x/phone-action`).
- Optional GitHub personal access token stored in `CredentialStore` (required by GitHub for artifact downloads via REST API).
- Downloads artifact zip, extracts the APK, verifies package name `me.phone.action` and matching signing certificate against the installed app.
- Safe atomic-style replacement in Download: writes under a temporary name, verifies by reading back, removes only old `Phone-Action*` files whose package is verified as `me.phone.action`, renames new file to `Phone-Action.apk`, and never deletes unrelated Download files.
- Never installs silently: `launchInstallPrompt` opens `Intent.ACTION_VIEW` on a FileProvider URI so Android's installer confirmation dialog is always shown. On Android 8+, the user may also need to grant "Install unknown apps" for Phone Action.

## Explicit non-goals and platform limits

- Does not execute arbitrary shell commands, root commands, or downloaded scripts.
- Does not auto-click arbitrary UI elements or auto-type into other apps via Accessibility.
- Does not send SMS messages automatically; it prepares a draft for user review.
- Does not bypass Android's MediaProjection per-session consent dialog or package installer confirmation.
- Local mode does not provide general-purpose chat answers without a cloud provider.

## 11. Phone Dive-inspired unified screen layout

- The main interface is a single scrolling page with no bottom tab bar and no modal "More" sheet, mirroring Phone Dive's single-activity settings-style layout.
- Top row: app name, Setup shortcut, and Settings icon.
- Sections on Home, in order:
  1. Assistant status card with Mic (tap to speak / stop listening), Voice, and Floating assistant actions.
  2. Live transcript / assistant response card when present, plus text command input.
  3. Setup progress card with current step pill, progress bar, six step chips, and Continue/Open setup button.
  4. AI model and API key card: provider chips (Local, OpenAI, Google Gemini, Anthropic), model chips, API key save into encrypted storage, and real connection test.
  5. Voice card: recognition language chips (`en-US`, `ar-SA`, `ar-EG`), voice replies switch and test, speech rate chips, and continuous listening switch.
  6. Behavior toggles: assistant notifications and confirm-sensitive-actions switch.
  7. Essential permissions and continuity card: Accessibility, Microphone, Overlay, Notifications, Battery optimization, Write settings, Notification access (notification listener), and home-screen widget pin request, plus a Quick Settings tile hint.
  8. Quick command suggestion chips.
  9. Expandable advanced tools card linking to Voice, Actions, Screen, History, Automation, Phone Control, AI Models, Security & Privacy, and Settings screens. Those routes remain registered so deep links and advanced navigation never break.
  10. Recent activity summary when history exists.

## 12. Additional Android entry points

- `StartTile` (Quick Settings TileService, `TOGGLEABLE_TILE=true`): toggles the floating overlay when overlay permission is granted; otherwise launches MainActivity and requests listening using a PendingIntent on Android 14+.
- `PhoneActionWidget` (AppWidgetProvider with custom `me.phone.action.WIDGET_TAP` action): shows app title and tap-to-speak subtitle; tapping launches MainActivity with `EXTRA_START_LISTENING`. Home screen offers `requestPinAppWidget` to pin it.
- `TextActionActivity` (`PROCESS_TEXT` for `text/plain`, dialog theme, excluded from recents): displays the selected text and offers Explain/Summarize or Send to assistant. Commands are handed to `MainViewModel` via `IncomingCommandBus` (`me.phone.action.service.IncomingCommandBus`).
- `PhoneActionVoiceInteractionService` (`BIND_VOICE_INTERACTION`, `res/xml/assistant.xml`) and `PhoneActionSessionService` (`VoiceInteractionSessionService` on Android 12+): `PhoneActionVoiceSession` requests listening and brings MainActivity to the foreground.
- `PhoneActionNotificationService` (`NotificationListenerService`): reads active notifications only when the user explicitly grants notification access. `NotificationInbox` keeps the 50 most recent items in RAM only (cleared on disconnect/destroy) and never persists or uploads them automatically.
- Profile installer and AndroidX Startup (`InitializationProvider` and `ProfileInstallReceiver`) are included via `androidx.profileinstaller:profileinstaller` and existing dependencies.
