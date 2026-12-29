package me.phone.action.core.permissions

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import me.phone.action.service.PhoneActionAccessibilityService

enum class AppPermission(
    val id: String,
    val isRuntime: Boolean,
    val isOptional: Boolean
) {
    MICROPHONE("microphone", isRuntime = true, isOptional = false),
    NOTIFICATIONS("notifications", isRuntime = true, isOptional = true),
    OVERLAY("overlay", isRuntime = false, isOptional = true),
    ACCESSIBILITY("accessibility", isRuntime = false, isOptional = true),
    BATTERY_OPTIMIZATION("battery", isRuntime = false, isOptional = true),
    WRITE_SETTINGS("write_settings", isRuntime = false, isOptional = true)
}

data class PermissionSnapshot(
    val permission: AppPermission,
    val granted: Boolean,
    val canRequestRuntime: Boolean
)

class PermissionManager(private val context: Context) {

    fun isAccessibilityEnabled(): Boolean {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager ?: return false
        val services = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        val targetComponent = ComponentName(context, PhoneActionAccessibilityService::class.java).flattenToString()
        return services.any { it.id.equals(targetComponent, ignoreCase = true) }
    }

    fun check(permission: AppPermission): Boolean {
        return when (permission) {
            AppPermission.MICROPHONE ->
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

            AppPermission.NOTIFICATIONS -> {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    NotificationManagerCompat.from(context).areNotificationsEnabled()
                } else {
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                        && NotificationManagerCompat.from(context).areNotificationsEnabled()
                }
            }

            AppPermission.OVERLAY -> Settings.canDrawOverlays(context)

            AppPermission.ACCESSIBILITY -> isAccessibilityEnabled()

            AppPermission.BATTERY_OPTIMIZATION -> {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
            }

            AppPermission.WRITE_SETTINGS -> Settings.System.canWrite(context)
        }
    }

    fun snapshotAll(): List<PermissionSnapshot> = AppPermission.values().map {
        PermissionSnapshot(it, check(it), canRequest(it))
    }

    private fun canRequest(permission: AppPermission): Boolean {
        return when (permission) {
            AppPermission.MICROPHONE -> !check(permission)
            AppPermission.NOTIFICATIONS -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !check(permission)
            else -> !check(permission)
        }
    }

    fun runtimeRequestPermissions(permission: AppPermission): Array<String>? = when (permission) {
        AppPermission.MICROPHONE -> arrayOf(Manifest.permission.RECORD_AUDIO)
        AppPermission.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.POST_NOTIFICATIONS)
        } else null
        else -> null
    }

    fun settingsIntent(permission: AppPermission): Intent {
        return when (permission) {
            AppPermission.MICROPHONE -> appDetailsIntent()
            AppPermission.NOTIFICATIONS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                } else appDetailsIntent()
            }
            AppPermission.OVERLAY -> Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            AppPermission.ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            AppPermission.BATTERY_OPTIMIZATION -> Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            AppPermission.WRITE_SETTINGS -> Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                Uri.parse("package:${context.packageName}")
            )
        }
    }

    fun appDetailsIntent(): Intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}")
    )

    fun hasRecognitionService(): Boolean {
        val pm = context.packageManager
        val intent = Intent("android.speech.RecognitionService")
        val services = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentServices(intent, 0)
        }
        return services.isNotEmpty()
    }
}
