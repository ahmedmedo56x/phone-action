package me.phone.action.core.execution

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.KeyEvent
import kotlinx.coroutines.currentCoroutineContext
import me.phone.action.core.permissions.PermissionManager
import me.phone.action.data.model.ActionRequest
import me.phone.action.data.model.ActionStatus
import me.phone.action.data.model.ActionType
import me.phone.action.service.PhoneActionAccessibilityService
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Independent action execution engine.
 * Validates allowlisted actions, checks permissions, and invokes narrow Android APIs.
 * Never executes shell commands or arbitrary downloaded code.
 */
class ExecutionEngine(
    private val context: Context,
    private val permissionManager: PermissionManager
) {
    private val cancelled = AtomicBoolean(false)

    fun cancelAll() {
        cancelled.set(true)
    }

    fun resetCancellation() {
        cancelled.set(false)
    }

    /** Validates parameters and permission prerequisites without executing. */
    fun validate(request: ActionRequest): ActionRequest {
        val typeValid = validateParameters(request.type, request.parameters)
        if (!request.isValid || !typeValid.first) {
            return request.copy(
                isValid = false,
                status = ActionStatus.FAILED,
                validationMessage = request.validationMessage ?: typeValid.second
            )
        }

        val missingPerm = when (request.type) {
            ActionType.BRIGHTNESS_UP, ActionType.BRIGHTNESS_DOWN ->
                if (!permissionManager.check(me.phone.action.core.permissions.AppPermission.WRITE_SETTINGS)) {
                    "Requires 'Modify system settings' permission (granted in Phone Control settings)."
                } else null

            ActionType.GO_BACK ->
                if (!permissionManager.check(me.phone.action.core.permissions.AppPermission.ACCESSIBILITY)) {
                    "Going back requires the Phone Action Accessibility service to be enabled in Android settings."
                } else null

            else -> null
        }

        return request.copy(isValid = true, validationMessage = missingPerm)
    }

    /** Executes a single already-validated action. */
    suspend fun execute(request: ActionRequest): ActionRequest {
        if (cancelled.get()) {
            return request.withStatus(ActionStatus.CANCELLED, error = "Cancelled by user.")
        }
        val checked = validate(request)
        if (!checked.isValid) {
            return checked.withStatus(ActionStatus.FAILED, error = checked.validationMessage)
        }
        checked.validationMessage?.let { msg ->
            return checked.withStatus(ActionStatus.FAILED, error = msg)
        }

        return try {
            when (request.type) {
                ActionType.OPEN_APP -> executeOpenApp(request)
                ActionType.OPEN_SETTINGS -> executeOpenSettings(request)
                ActionType.VOLUME_UP -> adjustVolume(AudioManager.ADJUST_RAISE, request)
                ActionType.VOLUME_DOWN -> adjustVolume(AudioManager.ADJUST_LOWER, request)
                ActionType.VOLUME_MUTE -> muteVolume(request)
                ActionType.BRIGHTNESS_UP -> adjustBrightness(1, request)
                ActionType.BRIGHTNESS_DOWN -> adjustBrightness(-1, request)
                ActionType.GO_HOME -> goHome(request)
                ActionType.GO_BACK -> goBack(request)
                ActionType.WEB_SEARCH -> webSearch(request)
                ActionType.OPEN_URL -> openUrl(request)
                ActionType.PREPARE_MESSAGE -> prepareMessage(request)
                ActionType.MEDIA_PLAY_PAUSE -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, request)
                ActionType.MEDIA_NEXT -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT, request)
                ActionType.MEDIA_PREVIOUS -> dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS, request)
                ActionType.RUN_ROUTINE -> request.withStatus(
                    ActionStatus.FAILED,
                    error = "Routine execution is handled by TaskOrchestrator."
                )
                ActionType.ANSWER_QUESTION -> request.withStatus(
                    ActionStatus.SKIPPED,
                    result = "Handled as an AI question rather than a device action."
                )
                ActionType.SCREEN_HELP -> request.withStatus(
                    ActionStatus.SKIPPED,
                    result = "Handled by Screen Assistant."
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: SecurityException) {
            request.withStatus(ActionStatus.FAILED, error = "Permission denied by Android: ${e.message}")
        } catch (e: Exception) {
            request.withStatus(ActionStatus.FAILED, error = "Execution error: ${e.message}")
        }
    }

    private fun validateParameters(type: ActionType, params: Map<String, String>): Pair<Boolean, String?> {
        return when (type) {
            ActionType.OPEN_APP -> {
                val q = params["query"]
                val p = params["package"]
                if (q.isNullOrBlank() && p.isNullOrBlank()) false to "open_app requires an app name."
                else true to null
            }
            ActionType.OPEN_SETTINGS -> {
                if (params["action"].isNullOrBlank()) false to "open_settings requires an action." else true to null
            }
            ActionType.WEB_SEARCH -> {
                if (params["query"].isNullOrBlank()) false to "web_search requires a search query." else true to null
            }
            ActionType.OPEN_URL -> {
                val url = params["url"].orEmpty()
                if (!url.startsWith("https://") && !url.startsWith("http://")) {
                    false to "Only http:// and https:// URLs are allowed."
                } else true to null
            }
            ActionType.PREPARE_MESSAGE -> {
                val msg = params["message"] ?: params["body"]
                if (msg.isNullOrBlank()) false to "prepare_message requires message content." else true to null
            }
            ActionType.RUN_ROUTINE -> {
                if (params["name"].isNullOrBlank() && params["routineName"].isNullOrBlank()) {
                    false to "run_routine requires a routine name."
                } else true to null
            }
            else -> true to null
        }
    }

    private fun safeStartActivity(intent: Intent, errorPrefix: String): Pair<Boolean, String?> {
        return try {
            val pm = context.packageManager
            val resolved = intent.resolveActivity(pm)
            if (resolved == null) {
                return false to "$errorPrefix: no app available to handle this request."
            }
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true to null
        } catch (e: ActivityNotFoundException) {
            false to "$errorPrefix: activity not found."
        } catch (e: SecurityException) {
            false to "$errorPrefix: blocked by system security."
        }
    }

    private fun executeOpenApp(request: ActionRequest): ActionRequest {
        val params = request.parameters
        val label = params["label"] ?: params["query"] ?: params["package"] ?: "app"

        // Special intents (camera, dialer, contacts, etc.)
        val specialPackage = params["package"]
        when (specialPackage) {
            "android.media.action.IMAGE_CAPTURE" -> {
                val (ok, err) = safeStartActivity(Intent("android.media.action.IMAGE_CAPTURE"), "Cannot open camera")
                return if (ok) request.withStatus(ActionStatus.SUCCEEDED, "Camera opened.") else request.withStatus(ActionStatus.FAILED, error = err)
            }
            "dialer" -> {
                val (ok, err) = safeStartActivity(Intent(Intent.ACTION_DIAL), "Cannot open dialer")
                return if (ok) request.withStatus(ActionStatus.SUCCEEDED, "Dialer opened.") else request.withStatus(ActionStatus.FAILED, error = err)
            }
            "contacts" -> {
                val (ok, err) = safeStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse("content://contacts/people")), "Cannot open contacts")
                if (!ok) {
                    val (ok2, err2) = safeStartActivity(Intent("android.intent.action.VIEW", Uri.parse("content://com.android.contacts/contacts")), "Cannot open contacts")
                    return if (ok2) request.withStatus(ActionStatus.SUCCEEDED, "Contacts opened.") else request.withStatus(ActionStatus.FAILED, error = err2)
                }
                return request.withStatus(ActionStatus.SUCCEEDED, "Contacts opened.")
            }
            "sms" -> {
                val (ok, err) = safeStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse("sms:")), "Cannot open messages")
                return if (ok) request.withStatus(ActionStatus.SUCCEEDED, "Messages opened.") else request.withStatus(ActionStatus.FAILED, error = err)
            }
            "calendar" -> {
                val (ok, err) = safeStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time")), "Cannot open calendar")
                return if (ok) request.withStatus(ActionStatus.SUCCEEDED, "Calendar opened.") else request.withStatus(ActionStatus.FAILED, error = err)
            }
            "calculator" -> {
                val intent = Intent("android.intent.action.VIEW")
                val (ok, err) = safeStartActivity(
                    intent.setAction(Intent.ACTION_MAIN).addCategory("android.intent.category.APP_CALCULATOR"),
                    "Cannot open calculator"
                )
                return if (ok) request.withStatus(ActionStatus.SUCCEEDED, "Calculator opened.") else request.withStatus(ActionStatus.FAILED, error = err)
            }
            "clock" -> {
                val (ok, err) = safeStartActivity(Intent("android.intent.action.SHOW_ALARMS"), "Cannot open clock")
                return if (ok) request.withStatus(ActionStatus.SUCCEEDED, "Clock opened.") else request.withStatus(ActionStatus.FAILED, error = err)
            }
            "gallery" -> {
                val (ok, err) = safeStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse("content://media/internal/images/media")), "Cannot open gallery")
                return if (ok) request.withStatus(ActionStatus.SUCCEEDED, "Gallery opened.") else request.withStatus(ActionStatus.FAILED, error = err)
            }
            "files" -> {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*")
                val (ok, err) = safeStartActivity(intent, "Cannot open files")
                return if (ok) request.withStatus(ActionStatus.SUCCEEDED, "File picker opened.") else request.withStatus(ActionStatus.FAILED, error = err)
            }
        }

        val explicitPkg = params["package"]
        if (!explicitPkg.isNullOrBlank() && !explicitPkg.contains(" ")) {
            val launch = context.packageManager.getLaunchIntentForPackage(explicitPkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return try {
                    context.startActivity(launch)
                    request.withStatus(ActionStatus.SUCCEEDED, "Opened $label.")
                } catch (e: Exception) {
                    request.withStatus(ActionStatus.FAILED, error = "Could not open $label: ${e.message}")
                }
            }
        }

        // Resolve by package query or installed label
        val installed = findInstalledPackage(label)
        if (installed != null) {
            val launch = context.packageManager.getLaunchIntentForPackage(installed)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                return request.withStatus(ActionStatus.SUCCEEDED, "Opened $label.")
            }
        }

        return request.withStatus(
            ActionStatus.FAILED,
            error = "App \"$label\" is not installed on this device."
        )
    }

    private fun findInstalledPackage(query: String): String? {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }
        val q = query.lowercase().trim()
        val exact = packages.firstOrNull {
            it.loadLabel(pm).toString().equals(q, ignoreCase = true)
        }
        if (exact != null) return exact.activityInfo.packageName
        val prefix = packages.firstOrNull {
            it.loadLabel(pm).toString().lowercase().startsWith(q) && q.length >= 3
        }
        return prefix?.activityInfo?.packageName
    }

    private fun executeOpenSettings(request: ActionRequest): ActionRequest {
        val action = request.parameters["action"] ?: Settings.ACTION_SETTINGS
        val label = request.parameters["label"] ?: "Settings"
        val (ok, err) = safeStartActivity(Intent(action), "Cannot open $label settings")
        return if (ok) {
            request.withStatus(ActionStatus.SUCCEEDED, "Opened $label settings.")
        } else {
            // Fallback to main settings
            val (ok2, _) = safeStartActivity(Intent(Settings.ACTION_SETTINGS), "Cannot open settings")
            if (ok2) request.withStatus(ActionStatus.SUCCEEDED, "Specific page unavailable; opened main Settings.")
            else request.withStatus(ActionStatus.FAILED, error = err ?: "Settings could not be opened.")
        }
    }

    private fun adjustVolume(direction: Int, request: ActionRequest): ActionRequest {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return request.withStatus(ActionStatus.FAILED, error = "Audio service unavailable.")
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val flags = AudioManager.FLAG_SHOW_UI
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, flags)
            } else {
                @Suppress("DEPRECATION")
                am.adjustVolume(direction, AudioManager.FLAG_SHOW_UI)
            }
            val verb = if (direction > 0) "raised" else "lowered"
            request.withStatus(ActionStatus.SUCCEEDED, "Volume $verb.")
        } catch (e: SecurityException) {
            request.withStatus(ActionStatus.FAILED, error = "System policy prevents volume adjustment (e.g., DND policy).")
        }
    }

    private fun muteVolume(request: ActionRequest): ActionRequest {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return request.withStatus(ActionStatus.FAILED, error = "Audio service unavailable.")
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
            } else {
                @Suppress("DEPRECATION")
                am.setStreamMute(AudioManager.STREAM_MUSIC, true)
            }
            request.withStatus(ActionStatus.SUCCEEDED, "Media volume muted. Toggle again via volume buttons if desired.")
        } catch (e: SecurityException) {
            request.withStatus(ActionStatus.FAILED, error = "Muting is restricted by system Do Not Disturb policy.")
        }
    }

    private fun adjustBrightness(delta: Int, request: ActionRequest): ActionRequest {
        if (!Settings.System.canWrite(context)) {
            return request.withStatus(ActionStatus.FAILED, error = "Modify system settings permission is not granted.")
        }
        return try {
            val current = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            val newVal = (current + delta * 30).coerceIn(10, 255)
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, newVal)
            request.withStatus(ActionStatus.SUCCEEDED, "Brightness set to ${(newVal * 100 / 255)}%.")
        } catch (e: Exception) {
            request.withStatus(ActionStatus.FAILED, error = "Failed to change brightness: ${e.message}")
        }
    }

    private fun goHome(request: ActionRequest): ActionRequest {
        val service = PhoneActionAccessibilityService.instance
        if (service != null) {
            val ok = service.performBackOrHome(home = true)
            if (ok) return request.withStatus(ActionStatus.SUCCEEDED, "Returned to home screen.")
        }
        // Fallback: Home intent from app context may require being foreground; try anyway
        val (ok, _) = safeStartActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), "Home")
        return if (ok) request.withStatus(ActionStatus.SUCCEEDED, "Home action launched.")
        else request.withStatus(ActionStatus.FAILED, error = "Home action blocked by Android. Enable Accessibility for reliable Home from other apps.")
    }

    private fun goBack(request: ActionRequest): ActionRequest {
        val service = PhoneActionAccessibilityService.instance
        if (service == null || !permissionManager.check(me.phone.action.core.permissions.AppPermission.ACCESSIBILITY)) {
            return request.withStatus(
                ActionStatus.FAILED,
                error = "Go back requires enabling Phone Action in Accessibility settings."
            )
        }
        val ok = service.performBackOrHome(home = false)
        return if (ok) request.withStatus(ActionStatus.SUCCEEDED, "Performed Back.")
        else request.withStatus(ActionStatus.FAILED, error = "Android did not accept the Back action in the current context.")
    }

    private fun webSearch(request: ActionRequest): ActionRequest {
        val query = request.parameters["query"].orEmpty()
        val uri = Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}")
        val intent = Intent(Intent.ACTION_VIEW, uri)
        val (ok, err) = safeStartActivity(intent, "Search failed")
        return if (ok) request.withStatus(ActionStatus.SUCCEEDED, "Searching for \"$query\".")
        else request.withStatus(ActionStatus.FAILED, error = err)
    }

    private fun openUrl(request: ActionRequest): ActionRequest {
        val url = request.parameters["url"].orEmpty()
        val (ok, err) = safeStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "Cannot open URL")
        return if (ok) request.withStatus(ActionStatus.SUCCEEDED, "Opened link.") else request.withStatus(ActionStatus.FAILED, error = err)
    }

    private fun prepareMessage(request: ActionRequest): ActionRequest {
        val message = request.parameters["message"] ?: request.parameters["body"] ?: ""
        val phone = request.parameters["phone"]?.trim()
        val intent = if (!phone.isNullOrBlank() && phone.all { it.isDigit() || it == '+' || it == ' ' }) {
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(phone)}"))
                .putExtra("sms_body", message)
        } else {
            Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, message)
                .let { Intent.createChooser(it, "Share message via") }
        }
        val (ok, err) = safeStartActivity(intent, "Cannot prepare message")
        return if (ok) {
            request.withStatus(ActionStatus.SUCCEEDED, "Message prepared. Review and press send in the messaging app.")
        } else {
            request.withStatus(ActionStatus.FAILED, error = err ?: "No messaging app found.")
        }
    }

    private fun dispatchMediaKey(keyCode: Int, request: ActionRequest): ActionRequest {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return request.withStatus(ActionStatus.FAILED, error = "Audio service unavailable.")
        return try {
            val down = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
            val up = KeyEvent(KeyEvent.ACTION_UP, keyCode)
            am.dispatchMediaKeyEvent(down)
            am.dispatchMediaKeyEvent(up)
            request.withStatus(ActionStatus.SUCCEEDED, "Media key dispatched.")
        } catch (e: Exception) {
            request.withStatus(ActionStatus.FAILED, error = "Media key failed: ${e.message}")
        }
    }

}
