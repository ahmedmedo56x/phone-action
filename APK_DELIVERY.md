# APK Delivery

## Fixed naming and package contract

- Application package ID: `me.phone.action` (debug and release)
- Required APK filename: `Phone-Action.apk`
- Managed public delivery path on the device: `/storage/emulated/0/Download/Phone-Action.apk`

## Non-negotiable delivery rules

1. Never delete the existing `Phone-Action.apk` before a replacement has been downloaded, verified, written, and verified again.
2. Never delete or modify unrelated files in `/storage/emulated/0/Download`.
3. The app itself never silently installs an APK: in-app installation always opens Android's system package installer via `Intent.ACTION_VIEW` with a FileProvider URI (`FLAG_GRANT_READ_URI_PERMISSION`). Direct `adb install` from a developer/Termux shell is only done with explicit user permission for that installation.

## Latest delivered APK

- Build: debug (`debug-apk.yml`), `versionName = 1.0.12-debug`, `versionCode = 12`
- Source commit: `abd54f2` (includes the startup crash fix and the setup-gating navigation race fix; see `IMPLEMENTATION_STATUS.md`)
- CI run: `52609458779` (`debug-apk.yml`, success); companion `android-ci.yml` run `52609458713` (success, 38 unit tests passing, `lintDebug` 0 errors with `abortOnError = true`)
- SHA-256: `d3a89c8843957eeffa194f5d3913be4593ba3879f8c4e767302717e168093e6b` (matched CI `sha256sum` log, local staged hash, temporary Download copy hash, and final renamed file hash)
- Size: `20,116,403` bytes; package verified `me.phone.action` via CI `aapt`
- Signed with the committed debug-only key (`app/debug.keystore`, SHA-256 certificate digest `5503d36c99f8d2038e11d942646c183154282d3074c2c96a4d83b55a49c1b3de`)
- Installed on `/storage/emulated/0/Download/Phone-Action.apk` by atomic replacement; the previous APK (`1.0.9-debug`) was backed up outside Download first, and Download's file count stayed unchanged.
- On-device install of this build was blocked by the tablet's storage (the emulator filesystem reported no free space), so the setup-gating fix could not be exercised on the tablet in this environment; it is verified by compilation, unit tests, lint, and CI. The previous on-device install (1.0.9-debug) was uninstalled after the space-blocked attempt.

4. Verify package identity (`me.phone.action`) before accepting any APK as a Phone Action update.
5. Verify signing certificate compatibility before replacing an installed build. If signatures differ, report the mismatch and keep the existing installation and existing APK intact.

## How CI delivers the APK

In `android-ci.yml`, `debug-apk.yml`, and `release.yml`:
1. Gradle builds the variant APK (`app/build/outputs/apk/debug/app-debug.apk`, or `app/build/outputs/apk/release/app-release.apk` when signed, or `app-release-unsigned.apk` when release signing secrets are not configured; `release.yml` detects both).
2. A shell step checks `test -s` on the APK, runs `aapt dump badging`, and asserts `package: name='me.phone.action'`.
3. The step copies the APK to `dist/Phone-Action.apk` and prints its SHA-256 hash to the job log.
4. `actions/upload-artifact@v4` uploads `dist/Phone-Action.apk` as artifact `Phone-Action-apk`.

GitHub Actions artifact downloads are always zip archives containing `Phone-Action.apk` at the root. Extract the zip to get the file named `Phone-Action.apk`.

## How in-app delivery works (`ApkUpdateManager`)

Triggered from Settings -> App updates (`downloadVerifyAndDeliver()`):

1. Download: Downloads the GitHub artifact zip from `https://api.github.com/repos/{owner}/{repo}/actions/artifacts/{artifactId}/zip` with an Authorization Bearer header from `CredentialStore` (`github_token`) when present, following redirects up to a limit, writing to `filesDir/updates/artifact-<ts>.zip.tmp` with progress updates.
2. Extract: Reads zip entries and extracts the first `.apk` entry to `Phone-Action-<ts>.apk.tmp`, enforcing a 500 MB uncompressed safety cap, then fsyncs and renames to `Phone-Action-verified.apk`.
3. Verify candidate APK: Uses `PackageManager.getPackageArchiveInfo` with signature flags to confirm:
   - `packageName == "me.phone.action"`
   - Non-null signing info
   - Signing certificate SHA-256 matches the currently installed Phone Action signing certificate
   If verification fails, the candidate file is deleted and the old `Download/Phone-Action.apk` is untouched.
4. Stage in Download under a temporary name:
   - Android 10+ (`SDK_INT >= 29`): inserts into `MediaStore.Downloads` with `DISPLAY_NAME = "Phone-Action-new-<ts>.apk"`, `MIME_TYPE = "application/vnd.android.package-archive"`, `RELATIVE_PATH = "Download"`, and `IS_PENDING = 1`; copies bytes; sets `IS_PENDING = 0`.
   - Android 8-9: writes to `Download/.Phone-Action.apk.tmp` then atomically renames.
5. Post-write verification: Reads the newly written MediaStore item back into a temporary cache file and checks that its size matches and its package name parses as `me.phone.action`. If verification fails, the new temp entry is deleted and the old APK is still preserved.
6. Verified cleanup of old APKs: Queries MediaStore Downloads only for display names matching `Phone-Action%` (excluding the new URI). For each candidate, it streams the file to cache, parses its package archive info, and deletes it only if its package name is confirmed to be `me.phone.action`. Unrelated APKs or non-APK files named `Phone-Action...` that do not parse as package `me.phone.action` are never deleted.
7. Final rename: Updates the new MediaStore entry's `DISPLAY_NAME` to `Phone-Action.apk` and queries MediaStore again to confirm the final name.
8. User-confirmed installation: `launchInstallPrompt` copies the verified APK to `filesDir/updates/Phone-Action-install.apk` and launches `Intent.ACTION_VIEW` with `FileProvider` URI `${packageName}.fileprovider` (configured in `res/xml/file_paths.xml` for `files-path updates/`). Android displays the installer screen and performs signature checks before installing.

## Delivery from Termux on-device

When delivering from a Termux environment with storage access:
1. Download the GitHub artifact to a private staging directory (for example `$HOME/PhoneAction/dist` or `/data/data/com.termux/files/usr/tmp/phone-action-delivery`), not directly into Download.
2. Extract `Phone-Action.apk` into that staging directory.
3. Verify SHA-256, zip integrity (`unzip -t` or Python `zipfile.testzip()`), and file size before touching `/storage/emulated/0/Download`.
4. Copy to `/storage/emulated/0/Download/Phone-Action.apk.new` (or a temp name), verify byte size and SHA-256 of the copied file against the staged file, then atomically rename (`mv`) over `Phone-Action.apk` in the same filesystem.
5. If an old `Phone-Action.apk` existed and differs, move it to a private backup directory outside Download rather than deleting it before verification; remove the backup only after the replacement file is confirmed intact. Never touch any other file in Download.
