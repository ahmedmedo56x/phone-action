# GitHub Actions

Repository: `https://github.com/ahmedmedo56x/phone-action`

Phone Action compiles and tests on GitHub-hosted `ubuntu-latest` runners. Local compilation in Termux is not required.

## Workflows

All workflows live in `.github/workflows/` and share these properties:
- `permissions: contents: read` (least-privilege `GITHUB_TOKEN` for reading source and uploading artifacts).
- `actions/checkout@v4`
- `actions/setup-java@v4` with Temurin JDK 17
- `gradle/actions/wrapper-validation@v4` (verifies `gradle-wrapper.jar` checksum against official Gradle releases)
- `gradle/actions/setup-gradle@v4` (Gradle build caching)
- Writes `sdk.dir=$ANDROID_HOME` to `local.properties`.
- Verifies the produced APK exists, is non-empty, and has package name `me.phone.action` via `aapt dump badging`.
- Copies the verified APK to `dist/Phone-Action.apk` and uploads it with `actions/upload-artifact@v4` under artifact name `Phone-Action-apk` (`if-no-files-found: error`).

### 1. `android-ci.yml` — "Android CI"
Triggers:
- Push to `main` or `master`
- Pull request to `main` or `master`
- Manual `workflow_dispatch`

Steps:
1. `./gradlew testDebugUnitTest --stacktrace --no-daemon`
2. Uploads unit-test HTML/XML reports as `unit-test-reports` (`if: always()`, 7-day retention).
3. `./gradlew lintDebug --stacktrace --no-daemon` (`abortOnError = true`: any lint `Error` fails the build; warnings do not).
4. Uploads `lint-results-debug.html` and `lint-results-debug.xml` as `lint-reports` (`if: always()`, 7-day retention).
5. `./gradlew assembleDebug --stacktrace --no-daemon` with `APP_VERSION_CODE=${{ github.run_number }}` and `APP_VERSION_NAME=1.0.${{ github.run_number }}`
6. Package verification, staging as `Phone-Action.apk`, SHA-256 checksum log, upload of `Phone-Action-apk` (14-day retention).

### 2. `debug-apk.yml` — "Debug APK Build"
Triggers:
- `workflow_dispatch`
- Push to `main` or `master`

Steps:
1. `./gradlew testDebugUnitTest --stacktrace --no-daemon`
2. `./gradlew assembleDebug --stacktrace --no-daemon` with version overrides from `github.run_number`
3. Package verification, staging as `Phone-Action.apk`, SHA-256 log, upload of `Phone-Action-apk` (30-day retention).

This workflow's filename (`debug-apk.yml`) is the default `githubWorkflowId` in the app's Settings so **Check for updates** queries it automatically.

### 3. `release.yml` — "Release APK"
Triggers:
- `workflow_dispatch` with optional `version_name` input (default `1.0.0`)
- Push of tag matching `v*`

Steps:
1. If all four secrets below are present, decodes the base64 keystore into `$RUNNER_TEMP/phone-action-release.keystore` and writes `SIGNING_KEYSTORE_PATH`, `SIGNING_KEYSTORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD` into `GITHUB_ENV`. If any signing secret is missing, emits a GitHub warning annotation and builds an **unsigned** release APK (never pretends it is signed).
2. `./gradlew testReleaseUnitTest lintRelease --stacktrace --no-daemon` (`lintRelease` also runs with `abortOnError = true`).
3. Uploads release unit-test reports plus `lint-results-release.html`/`.xml` as `release-test-reports` (`if: always()`, 7-day retention).
4. `./gradlew assembleRelease --stacktrace --no-daemon` with `APP_VERSION_NAME` from `version_name` (default `1.0.0`).
5. Package verification on `app-release.apk` (signed) or `app-release-unsigned.apk` (unsigned, emits a warning annotation that an unsigned APK is not installable), staging as `dist/Phone-Action.apk`, SHA-256 log, upload of `Phone-Action-apk` (30-day retention).

## Required secrets (only for signed releases)

| Secret name | Content |
|---|---|
| `KEYSTORE_BASE64` | Base64-encoded keystore file (`base64 -w 0 release.keystore` on Linux) |
| `KEYSTORE_PASSWORD` | Keystore store password |
| `KEY_ALIAS` | Key alias inside the keystore |
| `KEY_PASSWORD` | Key password |

Add them in GitHub under **Settings -> Secrets and variables -> Actions -> New repository secret**.

## Running workflows via GitHub CLI

```bash
gh workflow run debug-apk.yml --repo ahmedmedo56x/phone-action
gh workflow run android-ci.yml --repo ahmedmedo56x/phone-action
gh run list --repo ahmedmedo56x/phone-action --limit 5
gh run watch <RUN_ID> --repo ahmedmedo56x/phone-action
gh run download <RUN_ID> --repo ahmedmedo56x/phone-action --name Phone-Action-apk --dir out
```

`gh run download --name Phone-Action-apk --dir out` extracts the artifact zip automatically, leaving `out/Phone-Action.apk` directly in `out/`. If you instead download the raw artifact `.zip` through a browser or the REST API, extract that zip into a private staging folder first — it contains `Phone-Action.apk` at its root. Never extract archives directly into `/storage/emulated/0/Download` without verifying them first.

## In-app update flow and GitHub tokens

GitHub's REST API endpoint for downloading an Actions artifact zip (`/repos/{owner}/{repo}/actions/artifacts/{artifact_id}/zip`) requires authentication even for public repositories.

In Phone Action -> Settings -> GitHub Actions source:
- Owner defaults to `ahmedmedo56x`, repository to `phone-action`, workflow to `debug-apk.yml` (all editable).
- Enter a GitHub Personal Access Token with permission to read Actions artifacts for the repository (for a classic PAT on a public repo, `repo` scope is sufficient; for fine-grained PATs, grant `Actions: Read-only`).
- The token is stored in `EncryptedSharedPreferences` (`CredentialStore`), not in plain DataStore.
- Tap **Check for updates**, then **Download update**. If the certificate matches the currently installed app, the verified APK is written to `Download/Phone-Action.apk` and an **Install** button becomes available to open the system installer prompt. Debug builds are signed with the committed debug-only `app/debug.keystore` so CI debug builds from this key onward share a certificate; builds made before that key was committed have an ephemeral runner key and must be uninstalled once before installing a newer debug APK.
