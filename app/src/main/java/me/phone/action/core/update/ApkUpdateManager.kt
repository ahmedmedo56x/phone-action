package me.phone.action.core.update

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.phone.action.data.datastore.SettingsDataStore
import kotlinx.coroutines.flow.first
import org.json.JSONObject

enum class UpdatePhase {
    IDLE,
    CHECKING,
    UPDATE_AVAILABLE,
    DOWNLOADING,
    VERIFYING,
    READY_TO_REPLACE,
    DELIVERED,
    FAILED
}

data class ApkVerification(
    val valid: Boolean,
    val packageName: String?,
    val versionCode: Long,
    val versionName: String?,
    val signatureCompatible: Boolean,
    val sha256: String,
    val message: String
)

data class UpdateStatus(
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val message: String = "No update check performed yet.",
    val progress: Float = 0f,
    val availableVersionName: String? = null,
    val availableVersionCode: Long? = null,
    val runUrl: String? = null,
    val artifactId: Long? = null,
    val deliveredFile: File? = null,
    val localVerifiedApk: File? = null,
    val canRetry: Boolean = false
)

class ApkUpdateManager(
    private val context: Context,
    private val settings: SettingsDataStore
) {
    private val _status = MutableStateFlow(UpdateStatus())
    val status: StateFlow<UpdateStatus> = _status.asStateFlow()

    private val operationMutex = Mutex()

    val managedApkName = "Phone-Action.apk"

    fun currentVersionCode(): Long {
        val info = packageInfo(context.packageName)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info?.longVersionCode ?: 1L else @Suppress("DEPRECATION") (info?.versionCode ?: 1).toLong()
    }

    fun currentVersionName(): String = packageInfo(context.packageName)?.versionName ?: "1.0.0"

    private fun packageInfo(pkg: String): PackageInfo? {
        val pm = context.packageManager
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun archiveInfo(path: String): PackageInfo? {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNING_CERTIFICATES)
        }
        if (info != null) {
            info.applicationInfo?.let { appInfo ->
                appInfo.sourceDir = path
                appInfo.publicSourceDir = path
            }
        }
        return info
    }

    private fun signaturesMatch(apkInfo: PackageInfo, installedInfo: PackageInfo?): Boolean {
        if (installedInfo == null) return true
        val apkSigs: Array<Signature>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            apkInfo.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            apkInfo.signatures
        }
        val instSigs: Array<Signature>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            installedInfo.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            installedInfo.signatures
        }
        if (apkSigs == null || instSigs == null) return true
        return apkSigs.any { a -> instSigs.any { i -> a.toCharsString() == i.toCharsString() } }
    }

    suspend fun sha256Of(file: File): String = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(64 * 1024)
            var n: Int
            while (input.read(buf).also { n = it } != -1) {
                digest.update(buf, 0, n)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun verifyApkFile(file: File, requireSameSignature: Boolean = true): ApkVerification = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() < 1024L) {
            return@withContext ApkVerification(false, null, 0, null, false, "", "File missing or incomplete (${file.length()} bytes).")
        }
        val sha = sha256Of(file)
        val info = try { archiveInfo(file.absolutePath) } catch (e: Exception) { null }
            ?: return@withContext ApkVerification(false, null, 0, null, false, sha, "File is not a valid Android APK package.")

        val pkg = info.packageName
        val expectedPkg = context.packageName.removeSuffix(".debug")
        if (pkg != "me.phone.action" && pkg != expectedPkg) {
            return@withContext ApkVerification(false, pkg, 0, info.versionName, false, sha, "Package mismatch: expected me.phone.action but found $pkg.")
        }

        val vc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        val sigOk = signaturesMatch(info, packageInfo(context.packageName))
        if (!sigOk && requireSameSignature) {
            return@withContext ApkVerification(
                false, pkg, vc, info.versionName, false, sha,
                "Signing certificate does not match the installed app. Android requires uninstall or matching key to update."
            )
        }
        val versionNote = if (vc < currentVersionCode()) " (Note: APK versionCode $vc is lower than installed ${currentVersionCode()}; Android may block downgrade installation.)" else ""
        ApkVerification(true, pkg, vc, info.versionName, sigOk, sha, "Verified package $pkg v${info.versionName} ($vc).$versionNote")
    }

    /** Check GitHub for the latest successful run of the debug/release workflow and its APK artifact. */
    suspend fun checkForUpdates(): UpdateStatus = operationMutex.withLock() {
        _status.value = _status.value.copy(phase = UpdatePhase.CHECKING, message = "Querying GitHub Actions...", canRetry = false)
        try {
            val prefs = settings.preferencesFlow.first()
            val owner = prefs.githubOwner.trim()
            val repo = prefs.githubRepo.trim()
            if (owner.isBlank() || repo.isBlank()) {
                val fail = UpdateStatus(
                    phase = UpdatePhase.FAILED,
                    message = "Configure GitHub owner and repository in Settings -> App updates first.",
                    canRetry = true
                )
                _status.value = fail
                return@withLock fail
            }
            val workflow = prefs.githubWorkflowId.ifBlank { "debug-apk.yml" }
            val apiBase = "https://api.github.com/repos/$owner/$repo"

            // Read GitHub token from CredentialStore if needed; SettingsDataStore doesn't store tokens. Token optional for public repos? GitHub API requires auth for artifacts; pass header if available via secure prefs.
            val authHeader = githubTokenForAuth()

            val runsUrl = "$apiBase/actions/workflows/$workflow/runs?status=success&per_page=1"
            val (code1, body1) = getWithOptionalAuth(runsUrl, authHeader)
            if (code1 !in 200..299) {
                val fail = UpdateStatus(phase = UpdatePhase.FAILED, message = "GitHub API HTTP $code1 when listing workflow runs. ${if (code1 == 401 || code1 == 403) "A token with actions:read permission is required for private repos or rate limits." else ""}", canRetry = true)
                _status.value = fail
                return@withLock fail
            }
            val runsJson = JSONObject(body1)
            val runsArr = runsJson.optJSONArray("workflow_runs")
            if (runsArr == null || runsArr.length() == 0) {
                val fail = UpdateStatus(phase = UpdatePhase.FAILED, message = "No successful workflow runs found for $workflow.", canRetry = true)
                _status.value = fail
                return@withLock fail
            }
            val run = runsArr.getJSONObject(0)
            val runId = run.getLong("id")
            val runNumber = run.optInt("run_number", 0)
            val htmlUrl = run.optString("html_url")

            val artCodeBody = getWithOptionalAuth("$apiBase/actions/runs/$runId/artifacts", authHeader)
            if (artCodeBody.first !in 200..299) {
                val fail = UpdateStatus(phase = UpdatePhase.FAILED, message = "GitHub API HTTP ${artCodeBody.first} fetching artifacts. Token with actions:read is required to download GitHub artifacts.", canRetry = true)
                _status.value = fail
                return@withLock fail
            }
            val artifacts = JSONObject(artCodeBody.second).optJSONArray("artifacts")
            var chosenId: Long? = null
            var artifactName = ""
            if (artifacts != null) {
                for (i in 0 until artifacts.length()) {
                    val a = artifacts.getJSONObject(i)
                    val name = a.optString("name")
                    if (name.contains("Phone-Action", ignoreCase = true) || name.contains("apk", ignoreCase = true)) {
                        chosenId = a.getLong("id")
                        artifactName = name
                        break
                    }
                }
            }
            if (chosenId == null) {
                val fail = UpdateStatus(phase = UpdatePhase.FAILED, message = "Run #$runNumber has no APK artifact. Check the workflow upload step.", canRetry = true)
                _status.value = fail
                return@withLock fail
            }

            val newStatus = UpdateStatus(
                phase = UpdatePhase.UPDATE_AVAILABLE,
                message = "Update available from run #$runNumber ($artifactName). Tap Download & Deliver.",
                availableVersionName = "run-$runNumber",
                availableVersionCode = runNumber.toLong(),
                runUrl = htmlUrl,
                artifactId = chosenId,
                canRetry = false
            )
            _status.value = newStatus
            newStatus
        } catch (e: Exception) {
            val fail = UpdateStatus(phase = UpdatePhase.FAILED, message = "Update check failed: ${e.message}", canRetry = true)
            _status.value = fail
            fail
        }
    }

    private suspend fun githubTokenForAuth(): String? {
        // Access CredentialStore securely via DataStore sibling prefs (shared singleton pattern)
        val secure = me.phone.action.data.datastore.CredentialStore(context)
        return secure.getGithubToken()
    }

    private suspend fun getWithOptionalAuth(urlStr: String, token: String?): Pair<Int, String> = withContext(Dispatchers.IO) {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 20000
            setRequestProperty("Accept", "application/vnd.github+json")
            if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            Pair(code, body)
        } finally {
            conn.disconnect()
        }
    }

    /** Downloads artifact ZIP, extracts APK, verifies, delivers to Download/Phone-Action.apk safely. */
    suspend fun downloadVerifyAndDeliver(): UpdateStatus = operationMutex.withLock() {
        val current = _status.value
        val artifactId = current.artifactId
        if (artifactId == null) {
            val fail = current.copy(phase = UpdatePhase.FAILED, message = "No update artifact selected. Check for updates first.", canRetry = true)
            _status.value = fail
            return@withLock fail
        }

        _status.value = current.copy(phase = UpdatePhase.DOWNLOADING, progress = 0f, message = "Downloading artifact...", canRetry = false)

        val updatesDir = File(context.filesDir, "updates").apply { mkdirs() }
        val zipFile = File(updatesDir, "artifact-${System.currentTimeMillis()}.zip.tmp")
        val apkTmp = File(updatesDir, "Phone-Action-${System.currentTimeMillis()}.apk.tmp")

        try {
            val prefs = settings.preferencesFlow.first()
            val owner = prefs.githubOwner.trim()
            val repo = prefs.githubRepo.trim()
            val token = githubTokenForAuth()
            val url = "https://api.github.com/repos/$owner/$repo/actions/artifacts/$artifactId/zip"

            downloadWithProgress(url, token, zipFile)

            // Extract APK from zip (GitHub Actions artifacts are zip archives)
            _status.value = _status.value.copy(phase = UpdatePhase.VERIFYING, progress = 1f, message = "Extracting and verifying APK...")
            val zip = ZipFile(zipFile)
            val apkEntry = zip.entries().asSequence().firstOrNull { it.name.endsWith(".apk") && !it.isDirectory }
            if (apkEntry == null) {
                zip.close()
                throw IllegalStateException("Downloaded archive does not contain an APK file.")
            }
            zip.getInputStream(apkEntry).use { input ->
                FileOutputStream(apkTmp).use { output ->
                    val buf = ByteArray(64 * 1024)
                    var n: Int
                    var total = 0L
                    while (input.read(buf).also { n = it } != -1) {
                        output.write(buf, 0, n)
                        total += n
                        if (total > 500L * 1024 * 1024) throw IllegalStateException("Extracted file exceeds size safety limit.")
                    }
                    output.fd.sync()
                }
            }
            zip.close()
            zipFile.delete()

            val apkFile = File(updatesDir, "Phone-Action-verified.apk")
            if (apkFile.exists()) apkFile.delete()
            if (!apkTmp.renameTo(apkFile)) {
                FileInputStream(apkTmp).use { i -> FileOutputStream(apkFile).use { o -> i.copyTo(o) } }
                apkTmp.delete()
            }

            val verification = verifyApkFile(apkFile)
            if (!verification.valid) {
                // Keep old APK untouched; remove failed new candidate
                apkFile.delete()
                val fail = _status.value.copy(phase = UpdatePhase.FAILED, message = verification.message, localVerifiedApk = null, canRetry = true)
                _status.value = fail
                return@withLock fail
            }

            _status.value = _status.value.copy(
                phase = UpdatePhase.READY_TO_REPLACE,
                message = "Verified ${verification.message}",
                localVerifiedApk = apkFile,
                availableVersionName = verification.versionName,
                availableVersionCode = verification.versionCode
            )

            // Deliver to Download/Phone-Action.apk safely
            deliverToDownload(apkFile)
        } catch (e: Exception) {
            zipFile.delete()
            apkTmp.delete()
            val fail = _status.value.copy(phase = UpdatePhase.FAILED, message = "Delivery failed (old APK kept): ${e.message}", canRetry = true)
            _status.value = fail
            return@withLock fail
        }
    }

    private suspend fun downloadWithProgress(urlStr: String, token: String?, out: File) = withContext(Dispatchers.IO) {
        var currentUrl = urlStr
        var redirects = 0
        while (redirects <= 5) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 30000
                readTimeout = 60000
                setRequestProperty("Accept", "application/vnd.github+json")
                if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
            }
            val code = conn.responseCode
            if (code in 301..308) {
                val loc = conn.getHeaderField("Location") ?: throw IllegalStateException("Redirect missing Location")
                conn.disconnect()
                currentUrl = loc
                redirects++
                continue
            }
            if (code !in 200..299) {
                val msg = (conn.errorStream?.bufferedReader()?.readText() ?: "").take(200)
                conn.disconnect()
                throw IllegalStateException("HTTP $code downloading artifact. $msg")
            }
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                FileOutputStream(out).use { output ->
                    val buf = ByteArray(64 * 1024)
                    var n: Int
                    var downloaded = 0L
                    while (input.read(buf).also { n = it } != -1) {
                        output.write(buf, 0, n)
                        downloaded += n
                        if (total > 0) {
                            _status.value = _status.value.copy(progress = (downloaded.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                    output.fd.sync()
                }
            }
            conn.disconnect()
            return@withContext
        }
        throw IllegalStateException("Too many redirects downloading artifact.")
    }

    /**
     * Safe replacement of Download/Phone-Action.apk using MediaStore (Android 10+) or direct file (Android 8-9).
     * Old Phone Action APKs are only deleted AFTER new one is written & verified, and ONLY when their APK package identity is proven to be Phone Action.
     */
    suspend fun deliverToDownload(sourceApk: File): UpdateStatus = withContext(Dispatchers.IO) {
        val verification = verifyApkFile(sourceApk)
        if (!verification.valid) {
            val fail = _status.value.copy(phase = UpdatePhase.FAILED, message = "Source APK failed verification: ${verification.message}", canRetry = true)
            _status.value = fail
            return@withContext fail
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                deliverViaMediaStore(sourceApk, verification)
            } else {
                deliverViaLegacyFile(sourceApk)
            }
        } catch (e: Exception) {
            val fail = _status.value.copy(phase = UpdatePhase.FAILED, message = "Failed to write to Download (old APK kept): ${e.message}", canRetry = true)
            _status.value = fail
            return@withContext fail
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun deliverViaMediaStore(sourceApk: File, verification: ApkVerification): UpdateStatus {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

        // 1. Insert new file with temp name so existing Phone-Action.apk is never touched yet
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "Phone-Action-new-${System.currentTimeMillis()}.apk")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.android.package-archive")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

        val newUri = resolver.insert(collection, values)
            ?: throw IllegalStateException("MediaStore insert into Downloads failed.")

        var newCommitted = false
        try {
            resolver.openOutputStream(newUri, "w")?.use { out ->
                FileInputStream(sourceApk).use { input -> input.copyTo(out) }
                out.flush()
            } ?: throw IllegalStateException("Could not open MediaStore output stream.")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val publish = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(newUri, publish, null, null)
            }

            // 2. Verify the newly written file by reading it back to cache and checking package info
            val verifyCopy = File(context.cacheDir, "deliver-verify-${System.currentTimeMillis()}.apk")
            resolver.openInputStream(newUri)?.use { input ->
                FileOutputStream(verifyCopy).use { output -> input.copyTo(output) }
            }
            val backCheck = archiveInfo(verifyCopy.absolutePath)
            val backSizeOk = verifyCopy.length() == sourceApk.length()
            verifyCopy.delete()

            if (backCheck == null || backCheck.packageName != "me.phone.action" || !backSizeOk) {
                resolver.delete(newUri, null, null)
                throw IllegalStateException("Post-write verification failed. Old APK preserved.")
            }

            // 3. Clean only OLD Phone Action APKs whose identity is confirmed (package == me.phone.action and name starts with Phone-Action)
            cleanVerifiedOldManagedApks(excludeUri = newUri)

            // 4. Rename our new verified file to exact name "Phone-Action.apk"
            val renameValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, managedApkName)
            }
            resolver.update(newUri, renameValues, null, null)

            // 5. Confirm the final entry exists with expected display name
            val checkCursor = resolver.query(
                newUri,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE),
                null, null, null
            )
            var finalNameOk = false
            checkCursor?.use { c ->
                if (c.moveToFirst()) {
                    val name = c.getString(0)
                    finalNameOk = (name == managedApkName)
                }
            }

            newCommitted = true
            val msg = if (finalNameOk) {
                "Delivered and verified at /storage/emulated/0/Download/$managedApkName"
            } else {
                "Delivered to Download folder (system assigned alternate display name; verified APK present)."
            }
            val okStatus = _status.value.copy(phase = UpdatePhase.DELIVERED, message = msg, canRetry = false)
            _status.value = okStatus
            return okStatus
        } finally {
            if (!newCommitted) {
                try { resolver.delete(newUri, null, null) } catch (e: Exception) { }
            }
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun cleanVerifiedOldManagedApks(excludeUri: Uri) {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val projection = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME)
        val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("Phone-Action%")

        val cursor = resolver.query(collection, projection, selection, args, null)
        cursor?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val name = c.getString(nameCol)
                val uri = android.content.ContentUris.withAppendedId(collection, id)
                if (uri == excludeUri) continue
                if (name == null || !name.startsWith("Phone-Action")) continue

                // Verify file identity before deletion (never delete unrelated APKs)
                val tempVerify = File(context.cacheDir, "old-apk-check-$id.apk")
                var shouldDelete = false
                try {
                    resolver.openInputStream(uri)?.use { i -> FileOutputStream(tempVerify).use { o -> i.copyTo(o) } }
                    if (tempVerify.length() > 0L) {
                        val info = archiveInfo(tempVerify.absolutePath)
                        shouldDelete = info?.packageName == "me.phone.action"
                    }
                } catch (e: Exception) {
                    shouldDelete = false
                } finally {
                    tempVerify.delete()
                }

                if (shouldDelete) {
                    try { resolver.delete(uri, null, null) } catch (e: Exception) { }
                }
            }
        }
    }

    private fun deliverViaLegacyFile(sourceApk: File): UpdateStatus {
        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        downloadsDir.mkdirs()
        val target = File(downloadsDir, managedApkName)
        val tempTarget = File(downloadsDir, ".Phone-Action.apk.tmp")

        // Write to temp file first
        FileInputStream(sourceApk).use { input ->
            FileOutputStream(tempTarget).use { output ->
                input.copyTo(output)
                output.fd.sync()
            }
        }

        // Verify temp file
        val tempInfo = archiveInfo(tempTarget.absolutePath)
        if (tempInfo == null || tempInfo.packageName != "me.phone.action" || tempTarget.length() != sourceApk.length()) {
            tempTarget.delete()
            throw IllegalStateException("Temp APK verification failed. Old APK untouched.")
        }

        // Move old to backup name, then move new into place, delete old only after verifying final file
        val backup = File(downloadsDir, "Phone-Action-prev.apk")
        if (target.exists()) {
            if (backup.exists()) backup.delete()
            target.renameTo(backup)
        }

        val moved = tempTarget.renameTo(target)
        if (!moved) {
            // Restore backup on failure
            if (backup.exists()) backup.renameTo(target)
            throw IllegalStateException("Failed to move verified APK into place. Restored previous APK.")
        }

        val finalInfo = archiveInfo(target.absolutePath)
        if (finalInfo?.packageName == "me.phone.action") {
            // Cleanup obsolete managed files we created
            if (backup.exists()) backup.delete()
            val okStatus = _status.value.copy(
                phase = UpdatePhase.DELIVERED,
                message = "Delivered to ${target.absolutePath}",
                deliveredFile = target,
                canRetry = false
            )
            _status.value = okStatus
            return okStatus
        } else {
            // Restore previous APK
            target.delete()
            if (backup.exists()) backup.renameTo(target)
            throw IllegalStateException("Final verification failed; previous APK restored.")
        }
    }

    /** Prompt user to install the delivered/verified APK via Android package installer (never silent). */
    fun launchInstallPrompt(apkFile: File): Pair<Boolean, String> {
        return try {
            val installCopy = File(context.filesDir, "updates/Phone-Action-install.apk")
            if (!installCopy.exists() || installCopy.length() != apkFile.length()) {
                FileInputStream(apkFile).use { i -> FileOutputStream(installCopy).use { o -> i.copyTo(o) } }
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", installCopy)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true to "Installer opened. Confirm installation in the system dialog."
        } catch (e: Exception) {
            false to "Could not open installer: ${e.message}"
        }
    }
}
