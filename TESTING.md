# Testing

## Test strategy

Phone Action tests deterministic core logic on the JVM with JUnit 4 and MockK so tests run quickly on GitHub-hosted Ubuntu runners without an emulator.

Android lint is enforced with `abortOnError = true` and `warningsAsErrors = false` in `app/build.gradle.kts`. Any `Error`-severity lint finding fails `lintDebug` and `lintRelease` (and therefore CI). Warnings are reported and uploaded for inspection.

### Test suites (`app/src/test/java/me/phone/action/`)

1. `CommandInterpreterTest.kt` (12 tests)
   - Empty/blank input handling
   - English and Arabic app-open commands (`Open WhatsApp`, `افتح واتساب`) resolving to package `com.whatsapp`
   - App-launch confirmation flag propagation
   - Volume up/down/mute in English and Arabic
   - Home/Back in English and Arabic, Wi-Fi settings action resolution
   - Web search query extraction in English and Arabic
   - HTTP/HTTPS URL detection
   - Multi-step sequence splitting (`volume up and then open whatsapp`)
   - Open-ended question routing to `AI_QUESTION`
   - Screen question routing to `SCREEN_HELP`
   - Special app sentinels (`gallery` in English and Arabic `معرض`, `files`, `camera`) mapping to the `package` parameter keys that `ExecutionEngine` dispatches

2. `AiActionParserTest.kt` (8 tests)
   - Plain-text answers produce zero actions and preserve spoken text
   - Valid JSON (`reply` + `actions`) parsing with parameter mapping
   - Markdown code-fenced JSON extraction
   - Dropping non-allowlisted actions (`shell_exec`, `run_code`)
   - Rejecting `javascript:` URLs (`isValid == false` with validation message)
   - Normalizing `open_settings` section (`wifi`) to `android.settings.WIFI_SETTINGS`
   - Confirmation flag behavior for sensitive vs non-sensitive action types
   - Missing required parameter detection (`web_search` with empty query)

3. `RepositoriesTest.kt` (3 tests)
   - Fake in-memory DAOs implementing `MessageDao`, `HistoryDao`, `RoutineDao`
   - `ConversationRepository`: message insertion, role mapping, ordering, clearing
   - `HistoryRepository`: recording, ordering, delete-by-id, clear-all
   - `RoutineRepository`: command-line serialization/deserialization, enabled filtering, update, run-result recording (`lastRunStatus`, `lastRunAt`), deletion

4. `SetupStateMachineTest.kt` (5 tests)
   - Initial step 0 and `completed == false`
   - Step navigation clamping (`-3 -> 0`, `99 -> 5`) and visited-step tracking
   - Per-step completion flags and advancement through steps 0 to 4
   - Step 5 completion does not advance beyond review
   - `complete` marks all steps done and `reset` clears progress

5. `LocaleResolverTest.kt` (5 tests, added with the locale context crash fix)
   - `en` maps to English locale
   - `ar` maps to Arabic locale and `isRtl == true`
   - `system`, `null`, and unknown tags return `null` override and preserve system locale
   - Tags are trimmed and case-insensitive (`" AR "`, `"EN"`)
   - Non-Arabic system locales stay LTR

6. `ExecutionEngineValidationTest.kt` (5 tests)
   - Uses MockK `Context` and `PermissionManager`
   - URL scheme allowlist (`http`/`https` accepted; `javascript:`, `file:`, `intent:` rejected)
   - Required parameter validation (`OPEN_APP`, `WEB_SEARCH`, `OPEN_SETTINGS`, `PREPARE_MESSAGE`, `RUN_ROUTINE`)
   - Permission prerequisites surfaced in `validationMessage` (`WRITE_SETTINGS` for brightness, `ACCESSIBILITY` for Back)
   - Cancellation state causes `execute` to return `ActionStatus.CANCELLED`
   - Missing `WRITE_SETTINGS` causes brightness `execute` to return `ActionStatus.FAILED` with error message

## What is not covered by automated tests here

- Instrumented Android tests (`androidTest`, Espresso, Compose UI test) are `NOT IMPLEMENTED` and not run.
- Unit tests run on the JVM with fake DAOs and mocked `Context`; they do not boot Android, open a real Room SQLite database, open a microphone, initialize a TTS engine, show a `MediaProjection` dialog, or call live OpenAI/Gemini/Anthropic endpoints.
- Physical-device and cloud-key runtime verification status is tracked honestly in `IMPLEMENTATION_STATUS.md`.

## Running tests and lint locally

Requires JDK 17 and Android SDK 35 (`local.properties` with `sdk.dir`):

```bash
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew testReleaseUnitTest lintRelease
```

Reports:
- Unit test HTML report: `app/build/reports/tests/testDebugUnitTest/index.html`
- Unit test XML results: `app/build/test-results/testDebugUnitTest/`
- Lint HTML report: `app/build/reports/lint-results-debug.html`
- Lint XML report: `app/build/reports/lint-results-debug.xml`

## Running in GitHub Actions

- `android-ci.yml` runs `testDebugUnitTest`, `lintDebug` (`abortOnError = true`), and `assembleDebug`, then asserts `package: name='me.phone.action'` via `aapt` before uploading `Phone-Action-apk` (`dist/Phone-Action.apk`).
- `debug-apk.yml` runs `testDebugUnitTest` before `assembleDebug` (an APK artifact is only uploaded when unit tests pass) and verifies package identity with `aapt`.
- `release.yml` runs `testReleaseUnitTest lintRelease` before `assembleRelease` and handles both `app-release.apk` (signed) and `app-release-unsigned.apk` (unsigned with warning annotation).
- Diagnostic artifacts uploaded by CI:
  - `unit-test-reports` (`android-ci.yml`, `if: always()`): HTML and XML unit test results, 7-day retention.
  - `lint-reports` (`android-ci.yml`, `if: always()`): `lint-results-debug.html` and `.xml`, 7-day retention.
  - `release-test-reports` (`release.yml`, `if: always()`): release test HTML/XML and `lint-results-release.html`/`.xml`, 7-day retention.

## Verified execution record

Verified on commit `ce92007098ed3d38bff8bf22fce62f3313ac4cd2` (GitHub-hosted `ubuntu-latest`, JDK 17 Temurin):

| Workflow | Run ID | Unit tests | Lint (`abortOnError = true`) | Package check (`aapt`) | Result |
|---|---|---|---|---|---|
| `android-ci.yml` | `52599999949` | 33 run, 0 failures, 0 errors, 0 skipped (`VERIFIED` from XML) | `lintDebug`: 0 errors, 91 warnings (`VERIFIED` from XML) | `me.phone.action` `1.0.6-debug` | `VERIFIED` success |
| `debug-apk.yml` | `52600000011` | 33 run, 0 failures, 0 errors, 0 skipped (`VERIFIED` task success) | Not run in this workflow (covered by `android-ci.yml`) | `me.phone.action` `1.0.6-debug` | `VERIFIED` success |
| `release.yml` | `52600014490` | 33 run, 0 failures, 0 errors, 0 skipped (`VERIFIED` from XML) | `lintRelease`: 0 errors, 91 warnings (`VERIFIED` from XML) | `me.phone.action` `1.0.0` (unsigned, warning annotation) | `VERIFIED` success |

APK hashes of downloaded artifacts verified locally with Python `zipfile.testzip()` (all returned `None`, no bad entries), size 20,116,340 bytes for both debug APKs, and SHA-256 matched to CI `sha256sum` logs:
- `android-ci.yml` run `52599999949` `Phone-Action.apk`: `7df328e66c80811f0246fc932e3a71582c121011681ef35e452eda0d95cd74a3`
- `debug-apk.yml` run `52600000011` `Phone-Action.apk`: `d8df08b1647a73a496ce88513dd53e1d0e975bde57a140981218025080479168`

Debug APK hashes differ across jobs because GitHub-hosted runners create fresh ephemeral debug keystores per job; package name and `versionNameSuffix="-debug"` behavior are identical.

To re-inspect these runs with GitHub CLI:

```bash
gh run view 52599999949 --repo ahmedmedo56x/phone-action
gh run view 52600000011 --repo ahmedmedo56x/phone-action
gh run view 52600014490 --repo ahmedmedo56x/phone-action
gh run download 52599999949 --repo ahmedmedo56x/phone-action -n lint-reports --dir lint-out
gh run download 52599999949 --repo ahmedmedo56x/phone-action -n unit-test-reports --dir test-out
```

### Crash-fix verification on commit `b538d8b1020374023955e1b4b32e95cdaac76d61`

| Workflow | Run ID | Result |
|---|---|---|
| `android-ci.yml` | `52603860543` | `VERIFIED` success: 38 tests across 6 suites (0 failures, 0 errors, 0 skipped in XML), `lintDebug` 0 errors / 91 warnings with `abortOnError = true`, `aapt` package `me.phone.action` |
| `debug-apk.yml` | `52603860701` | `VERIFIED` success: tests passed, `me.phone.action` `1.0.9-debug`, SHA-256 `16a3192e9615234697ac1b3a496a4d4c1538b2230c6bee32d390ae2db77dfe9b` (matched downloaded artifact and installed package) |

### Crash-fix verification on commit `abd54f2...`

| Workflow | Run ID | Result |
|---|---|---|
| `android-ci.yml` | `52609458713` | `VERIFIED` success: 38 tests across 6 suites (0 failures, 0 errors, 0 skipped in XML), `lintDebug` 0 errors / 91 warnings with `abortOnError = true`, `aapt` package `me.phone.action` |
| `debug-apk.yml` | `52609458779` | `VERIFIED` success: tests passed, `me.phone.action` `1.0.12-debug`, SHA-256 `d3a89c8843957eeffa194f5d3913be4593ba3879f8c4e767302717e168093e6b` (matched downloaded artifact) |

### Physical-device verification via ADB (Samsung `SM-X216B`, Android 16 / API 36)

Tested with explicit user permission over wireless ADB (`termux-adb`; pairing port was discovered via mDNS because the user-supplied port `42435` is `_adb-tls-connect`, while `_adb-tls-pairing` was on a different port):

- Bug reproduced from device logs: `IllegalStateException: Expected an activity context for creating a HiltViewModelFactory but instead found: android.app.ContextImpl` at `HiltViewModelFactory.create` from `PhoneActionNavHost`. Root cause: `MainActivity` previously replaced `LocalContext` with `createConfigurationContext()`'s `ContextImpl`.
- After installing the fixed `1.0.9-debug` APK: launched `MainActivity`, process stayed alive with the same PID, `topResumedActivity` was `me.phone.action/.MainActivity`, and `logcat -b crash` was empty (`VERIFIED`).
- UI Automator dump on device: Setup Wizard rendered in Arabic with RTL bounds (`إعداد Phone Action`, `الخطوة ٢ من ٦`, Arabic chips right-to-left) (`VERIFIED`).
- Real user interaction on device confirmed working: user progressed to wizard step 3 (`أذونات الهاتف`), granted microphone, notifications, and overlay permissions from inside the app (all showed `ممنوح`), and opened system Accessibility settings (`VERIFIED` from UI Automator snapshot). No `me.phone.action` crash occurred (`crash buffer` = 0 bytes).
- One background process termination was recorded by Android as `reason=3 (LOW_MEMORY)` with `importance=400` (cached background process under memory pressure while the user was outside the app), not `reason=4 (APP CRASH)`.

### Second crash (navigation before NavHost graph set) and its status

Reproduced on the tablet (see `IMPLEMENTATION_STATUS.md` section 4): `IllegalArgumentException: Cannot navigate to setup. Navigation graph has not been set for NavController`.

- Fixed in commit `abd54f2`: null-graph guards in the setup-gating and deep-link `LaunchedEffect`s, and `NavHost` start destination now computed from the explicit deep link (if any) or `Routes.SETUP` while setup is incomplete.
- Verification: `android-ci.yml` run `52609458713` and `debug-apk.yml` run `52609458779` (see above). The corrected build could not be installed on the tablet because the tablet storage was full; on-device re-verification of this fix is blocked by environment (storage).

Still unverified on device (not claimed as tested): speech recognition results from the microphone, audible TTS output, MediaProjection screenshot vision, live cloud AI calls with a user API key, accessibility text reading (the user has not yet enabled `me.phone.action` in Accessibility settings), and the setup-gating fix on device (blocked by tablet storage).

See `IMPLEMENTATION_STATUS.md` for the full feature-by-feature status matrix and unverified device/cloud items.
