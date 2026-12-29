# Build Guide

## Build environment

- JDK: 17 (Temurin recommended; required by AGP 8.9)
- Gradle: 8.11.1 via the checked-in Gradle Wrapper (`gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`)
- Android Gradle Plugin: 8.9.0
- Kotlin: 2.0.20 with `org.jetbrains.kotlin.plugin.compose` version 2.0.20
- Hilt: 2.52 (KSP)
- `compileSdk` / `targetSdk`: 35
- `minSdk`: 26
- `applicationId`: `me.phone.action` (all variants, including debug)

## Version and build metadata overrides

`app/build.gradle.kts` reads optional environment variables (or Gradle project properties):

| Variable / Property | Effect |
|---|---|
| `APP_VERSION_CODE` | Overrides `versionCode` (default `1`) |
| `APP_VERSION_NAME` | Overrides base `versionName` (default `1.0.0`) |
| `GIT_COMMIT` or git rev-parse | Populates `BuildConfig.GIT_COMMIT` |

Debug builds append `-debug` to `versionName` (`versionNameSuffix = "-debug"`) without changing `applicationId`. `BuildConfig.BUILD_TIME` records build timestamp and `BuildConfig.GIT_COMMIT` records the commit hash; both are shown in Settings -> About.

## Building locally (Linux, macOS, or Windows with Android SDK)

1. Install JDK 17 and Android SDK Platform 35 plus Build Tools.
2. Create `local.properties` in the project root (not committed):
   ```properties
   sdk.dir=/path/to/Android/Sdk
   ```
   (On macOS default: `/Users/<you>/Library/Android/sdk`; on Linux default: `$HOME/Android/Sdk`.)
3. Run:
   ```bash
   ./gradlew testDebugUnitTest
   ./gradlew lintDebug
   ./gradlew assembleDebug
   ```
4. Output APK: `app/build/outputs/apk/debug/app-debug.apk`. Its package is `me.phone.action` and its versionName ends in `-debug`.

## Building release APKs and signing

`app/build.gradle.kts` configures release signing only when all four environment variables are present:

| Env var | Meaning |
|---|---|
| `SIGNING_KEYSTORE_PATH` | Absolute path to `.keystore` or `.jks` file |
| `SIGNING_KEYSTORE_PASSWORD` | Keystore password |
| `SIGNING_KEY_ALIAS` | Key alias |
| `SIGNING_KEY_PASSWORD` | Key password |

Build command:
```bash
export SIGNING_KEYSTORE_PATH=/absolute/path/to/release.keystore
export SIGNING_KEYSTORE_PASSWORD=...
export SIGNING_KEY_ALIAS=...
export SIGNING_KEY_PASSWORD=...
./gradlew assembleRelease
```
Output when signed: `app/build/outputs/apk/release/app-release.apk`. Output when signing variables are absent: `app/build/outputs/apk/release/app-release-unsigned.apk`. The `release.yml` workflow handles both filenames and stages the verified file as `dist/Phone-Action.apk` (an unsigned release APK cannot be installed by Android until it is signed).

If those environment variables are absent, `assembleRelease` produces an **unsigned** APK. Android cannot install an unsigned APK.

### Creating a keystore (if you do not have one)

```bash
keytool -genkeypair -v \
  -keystore release.keystore \
  -alias phoneaction \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storetype PKCS12
```

Keep the keystore file and passwords safe and never commit them to git. All builds that update the same installed package must share the same signing key (debug builds use the standard Android debug key generated on the build machine; for consistent in-place updates from CI artifacts, use debug builds from the same persistent CI runner or release builds signed with your release key).

Note on debug signing and updates: CI debug builds (`android-ci.yml` and `debug-apk.yml`) are signed with a committed debug-only key (`app/debug.keystore`, alias `androiddebugkey`, standard password `android`). It is intentionally public and used for debug builds only; release builds never use it. Because the debug certificate is stable across workflow runs, a debug APK from a newer CI run can be installed over an older debug APK signed with this key without uninstalling, and the in-app updater's certificate-match check accepts it.

Older debug APKs built before commit of `app/debug.keystore` were signed with a runner's ephemeral `~/.android/debug.keystore`. Those older builds have a different signing certificate: Android will refuse to install a new debug APK over them until you uninstall the old build once (which clears its app data).

Release signing is separate and uses only the `KEYSTORE_BASE64` / `KEYSTORE_PASSWORD` / `KEY_ALIAS` / `KEY_PASSWORD` repository secrets.

## Verifying an APK manually

Use Android SDK `aapt` and `apksigner`:

```bash
aapt dump badging Phone-Action.apk | head -n 5
# Expect: package: name='me.phone.action' ...

apksigner verify --print-certs Phone-Action.apk
sha256sum Phone-Action.apk
```

## Gradle notes

- Repositories are declared in `settings.gradle.kts` (`google()`, `mavenCentral()`) with `RepositoriesMode.FAIL_ON_PROJECT_REPOS`. Do not add `repositories {}` blocks inside module `build.gradle.kts` files.
- Root `build.gradle.kts` uses `buildscript` classpath entries for AGP, Kotlin, Compose compiler plugin, and Hilt plugin.
- `kotlinx-serialization-json` is used only for its runtime JSON DSL/parser APIs; the Kotlin serialization compiler plugin is intentionally not applied (no `@Serializable` classes are used).
- `testOptions { unitTests.isReturnDefaultValues = true }` and `lint { abortOnError = false }` are configured in `app/build.gradle.kts`; unit tests and lint still run and report failures in their reports (CI fails if unit tests fail or the Gradle task itself fails to execute).
