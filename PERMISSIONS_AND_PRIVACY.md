# Permissions and Privacy

## Declared manifest permissions

| Permission | Why Phone Action declares it | When it is used |
|---|---|---|
| `android.permission.RECORD_AUDIO` | Real voice recognition via `SpeechRecognizer` | Only when you tap mic/listen (granted via runtime dialog) |
| `android.permission.INTERNET` | HTTPS calls to OpenAI, Gemini, Anthropic, and GitHub API for updates | AI requests, connection tests, update check/download |
| `android.permission.ACCESS_NETWORK_STATE` | Connectivity awareness for HTTP operations | AI and update networking |
| `android.permission.POST_NOTIFICATIONS` | Foreground service notifications on Android 13+ (floating assistant, screen capture) | Requested at runtime; shown when foreground services run |
| `android.permission.SYSTEM_ALERT_WINDOW` | Floating assistant bubble over other apps | Only when you enable Overlay permission and start the floating service |
| `android.permission.FOREGROUND_SERVICE` | Required for foreground services | Floating overlay and screen capture services |
| `android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION` | Android 14+ foreground service type for MediaProjection capture | `ScreenCaptureService` during screen capture |
| `android.permission.WRITE_SETTINGS` | Adjust screen brightness via `Settings.System` | Only after user grants Modify system settings and runs brightness command |
| `android.permission.REQUEST_INSTALL_PACKAGES` | Allows opening Android's package installer for verified APKs | Only when you tap Install in Settings; Android always shows its own confirmation dialog |
| `android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Optional exemption so overlay/listening sessions are not killed by aggressive battery savers | Opened via system intent when you tap the Battery Optimization row |
| `android.permission.WAKE_LOCK` | Keeps CPU awake briefly during active foreground assistant operations | Foreground service lifecycle |

Note on brightness and volume: `VOLUME_UP`, `VOLUME_DOWN`, and `VOLUME_MUTE` use `AudioManager.adjustStreamVolume`, which does not require `WRITE_SETTINGS` on standard Android builds. `BRIGHTNESS_UP` and `BRIGHTNESS_DOWN` require `WRITE_SETTINGS` and report a clear failure if it is not granted.

## Package visibility (`<queries>`)

Android 11+ package visibility rules require `<queries>` entries for:
- Launcher activities (`ACTION_MAIN` + `CATEGORY_LAUNCHER`) so Phone Action can find and launch installed apps by name
- Speech recognition services (`RecognitionService` / `RecognizerIntent`) so `SpeechRecognizer` can detect an installed recognition engine
- Browser `https` intents and TTS service intent (`TextToSpeechService` on Android 11+ for TTS engine binding)

Phone Action does not use `QUERY_ALL_PACKAGES`.

## Special access settings (user-controlled)

1. Accessibility (`PhoneActionAccessibilityService`)
   - Declared with `android:exported="false"` (or protected by `BIND_ACCESSIBILITY_SERVICE` permission) and standard accessibility service metadata.
   - Capabilities used: global Back, global Home, reading visible node text on explicit request.
   - Never performs clicks, text injection, gestures, or background automation.
   - Excludes password fields and fields with sensitive input hints from screen text summaries.
   - Can be revoked at any time in Android Settings -> Accessibility.

2. Display over other apps (`SYSTEM_ALERT_WINDOW`)
   - Checked via `Settings.canDrawOverlays(context)` before starting `FloatingAssistantService`.
   - Stopped by closing the bubble, tapping Stop in Phone Control, or Android's app settings.

3. MediaProjection (screen capture)
   - Requires explicit system consent dialog each time capture is initiated.
   - `ScreenCaptureService` runs as a foreground service with `mediaProjection` type and an ongoing notification.
   - Captures a single JPEG frame in memory; base64 string is kept in memory (`ScreenCaptureState`), never saved to disk or photo gallery.

## Data storage and encryption

| Data | Location | Protection |
|---|---|---|
| OpenAI, Gemini, Anthropic API keys | `EncryptedSharedPreferences` file `secure_credentials` via `CredentialStore` | AES256_GCM value encryption, AES256_SIV key encryption backed by Android Keystore master key |
| GitHub personal access token | `EncryptedSharedPreferences` (`github_token`) | Same as above |
| Theme, language, TTS settings, confirmation flags, model names, proxy URL, GitHub owner/repo/workflow, setup progress | Preferences DataStore `settings` | Private app sandbox |
| Chat messages, execution history, routines | Room SQLite database `phone_action.db` (no schema export) | Private app sandbox |
| Verified downloaded update APKs | Private `filesDir/updates/` (and cache temp files removed after verification) | Private app sandbox |
| Delivered `Phone-Action.apk` | Public `Download/Phone-Action.apk` via MediaStore | Standard user-visible Downloads collection |

Backup and data extraction: `android:dataExtractionRules` and `fullBackupContent` rules exclude `secure_credentials` and DataStore preferences from cloud backup/restore so API keys and tokens are never transferred to another device via Android backup.

## Network destinations

Only destinations implied by your configuration are contacted:
- `https://api.openai.com` (OpenAI chat completions)
- `https://generativelanguage.googleapis.com` (Gemini generateContent)
- `https://api.anthropic.com` (Anthropic messages)
- `https://api.github.com` and GitHub artifact redirect hosts (update check and download)
- Custom proxy URL only if you explicitly enter one in AI Models

No analytics SDKs, advertising SDKs, or third-party tracking SDKs are included.

## Deleting your data

In **Security & Privacy**:
- **Delete conversations**: clears `messages` table.
- **Delete history**: clears `history` table.
- **Delete stored API keys & tokens**: clears `CredentialStore` entries and switches AI provider back to Local.
- Uninstalling the app removes its private sandbox, Room database, DataStore, and EncryptedSharedPreferences. Files placed in public `Download/` remain until removed by the user or verified Phone Action cleanup.

## Additional entry points added for Phone Dive parity

- Notification access (`PhoneActionNotificationService`, protected by `android.permission.BIND_NOTIFICATION_LISTENER_SERVICE`): disabled until the user explicitly enables it under Android Settings -> Notification access. Notifications read from `onNotificationPosted` / `activeNotifications` are stored only in the in-memory `NotificationInbox` (at most 50 items, title, text, package name, timestamp) and cleared when the listener disconnects or is destroyed. They are never written to Room/DataStore and are never sent to a cloud AI provider automatically.
- Voice interaction (`PhoneActionVoiceInteractionService` and `PhoneActionSessionService`, protected by `android.permission.BIND_VOICE_INTERACTION`): the system binds to this service only if the user chooses Phone Action as the default digital assistant app. A session starts listening only after the user invokes the assistant gesture and brings MainActivity to the foreground.
- Quick Settings tile (`StartTile`, protected by `android.permission.BIND_QUICK_SETTINGS_TILE`): runs only when the user taps the tile after adding it in Quick Settings.
- Home widget (`PhoneActionWidget`): receives `APPWIDGET_UPDATE` and tap broadcasts; only opens MainActivity and requests listening when tapped.
- Text selection action (`TextActionActivity`, `android.intent.action.PROCESS_TEXT`): receives only the text the user selected and explicitly sent to Phone Action from another app.
