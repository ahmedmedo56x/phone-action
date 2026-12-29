# Testing

## Test strategy

Phone Action tests deterministic core logic on the JVM with JUnit 4 and MockK so tests run quickly on GitHub-hosted Ubuntu runners without an emulator.

### Test suites (`app/src/test/java/me/phone/action/`)

1. `CommandInterpreterTest.kt`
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

2. `AiActionParserTest.kt`
   - Plain-text answers produce zero actions and preserve spoken text
   - Valid JSON (`reply` + `actions`) parsing with parameter mapping
   - Markdown code-fenced JSON extraction
   - Dropping non-allowlisted actions (`shell_exec`, `run_code`)
   - Rejecting `javascript:` URLs (`isValid == false` with validation message)
   - Normalizing `open_settings` section (`wifi`) to `android.settings.WIFI_SETTINGS`
   - Confirmation flag behavior for sensitive vs non-sensitive action types
   - Missing required parameter detection (`web_search` with empty query)

3. `RepositoriesTest.kt`
   - Fake in-memory DAOs implementing `MessageDao`, `HistoryDao`, `RoutineDao`
   - `ConversationRepository`: message insertion, role mapping, ordering, clearing
   - `HistoryRepository`: recording, ordering, delete-by-id, clear-all
   - `RoutineRepository`: command-line serialization/deserialization, enabled filtering, update, run-result recording (`lastRunStatus`, `lastRunAt`), deletion

4. `SetupStateMachineTest.kt`
   - Initial step 0 and `completed == false`
   - Step navigation clamping (`-3 -> 0`, `99 -> 5`) and visited-step tracking
   - Per-step completion flags and advancement through steps 0..4
   - Step 5 completion does not advance beyond review
   - `complete` marks all steps done and `reset` clears progress

5. `ExecutionEngineValidationTest.kt`
   - Uses MockK `Context` and `PermissionManager`
   - URL scheme allowlist (`http`/`https` accepted; `javascript:`, `file:`, `intent:` rejected)
   - Required parameter validation (`OPEN_APP`, `WEB_SEARCH`, `OPEN_SETTINGS`, `PREPARE_MESSAGE`, `RUN_ROUTINE`)
   - Permission prerequisites surfaced in `validationMessage` (`WRITE_SETTINGS` for brightness, `ACCESSIBILITY` for Back)
   - Cancellation state causes `execute` to return `ActionStatus.CANCELLED`
   - Missing `WRITE_SETTINGS` causes brightness `execute` to return `ActionStatus.FAILED` with error message

## Running tests and lint locally

Requires JDK 17 and Android SDK 35 (`local.properties` with `sdk.dir`):

```bash
./gradlew testDebugUnitTest
./gradlew lintDebug
```

Reports:
- Unit test HTML report: `app/build/reports/tests/testDebugUnitTest/index.html`
- Unit test XML results: `app/build/test-results/testDebugUnitTest/`
- Lint HTML report: `app/build/reports/lint-results-debug.html`

## Running in GitHub Actions

- `android-ci.yml` runs `testDebugUnitTest` and `lintDebug` before `assembleDebug`.
- `debug-apk.yml` runs `testDebugUnitTest` before `assembleDebug` (an APK artifact is only uploaded when unit tests pass).
- `release.yml` runs `testReleaseUnitTest` and `lintRelease` before `assembleRelease`.
- `android-ci.yml` uploads unit test reports as the `unit-test-reports` artifact with `if: always()`, so reports are available even when a test fails.

## Verification record policy

Only test, lint, and build runs that have actually executed and been inspected (locally or on GitHub Actions via `gh run view` / logs / artifacts) are reported as verified. See `IMPLEMENTATION_STATUS.md` for the latest verified run IDs and outcomes.
