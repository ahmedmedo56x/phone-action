package me.phone.action.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import me.phone.action.R
import me.phone.action.core.permissions.AppPermission
import me.phone.action.service.FloatingAssistantService
import me.phone.action.service.FloatingOverlayState
import me.phone.action.service.PhoneActionAccessibilityService
import me.phone.action.ui.MainViewModel
import me.phone.action.ui.components.*

internal fun setFloatingAssistantService(context: Context, enable: Boolean) {
    val intent = Intent(context, FloatingAssistantService::class.java).apply {
        action = if (enable) FloatingAssistantService.ACTION_START else FloatingAssistantService.ACTION_STOP
    }
    if (enable) ContextCompat.startForegroundService(context, intent) else context.startService(intent)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneControlScreen(
    vm: MainViewModel,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val permissions by vm.permissions.collectAsState()
    val diagnostics by vm.diagnostics.collectAsState()
    val floatingActive by FloatingOverlayState.running.collectAsState()
    val a11yConnected by PhoneActionAccessibilityService.connected.collectAsState()

    LaunchedEffect(Unit) { vm.refreshPermissions() }

    val runtimeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.refreshPermissions()
    }

    fun requestOrOpenSettings(perm: AppPermission) {
        val runtimePerms = vm.permissionManager.runtimeRequestPermissions(perm)
        if (runtimePerms != null && runtimePerms.isNotEmpty()) {
            runtimeLauncher.launch(runtimePerms)
        } else {
            runCatching { context.startActivity(vm.permissionManager.settingsIntent(perm)) }
        }
    }

    fun isGranted(p: AppPermission) = permissions.firstOrNull { it.permission == p }?.granted == true

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.phone_control_title)) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { vm.refreshPermissions() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.refresh))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Service status card
            PhoneActionCard {
                Text(stringResource(R.string.service_status), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                InfoRow(stringResource(R.string.floating_assistant), stringResource(if (floatingActive) R.string.enabled else R.string.disabled))
                InfoRow(stringResource(R.string.accessibility_permission), stringResource(if (a11yConnected && isGranted(AppPermission.ACCESSIBILITY)) R.string.enabled else R.string.disabled))
                InfoRow("Speech recognition", if (vm.permissionManager.hasRecognitionService()) stringResource(R.string.granted) else stringResource(R.string.not_granted))

                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isGranted(AppPermission.OVERLAY)) {
                        OutlinedButton(onClick = { setFloatingAssistantService(context, !floatingActive) }) {
                            Text(stringResource(if (floatingActive) R.string.stop_floating else R.string.start_floating))
                        }
                    } else {
                        OutlinedButton(onClick = { requestOrOpenSettings(AppPermission.OVERLAY) }) {
                            Text(stringResource(R.string.open_overlay_settings))
                        }
                    }
                }
            }

            // Quick capability buttons (run through real execution pipeline)
            SectionHeader(stringResource(R.string.available_capabilities))
            val quickActions = listOf(
                Triple(stringResource(R.string.action_volume_up), "Increase volume", Icons.Filled.VolumeUp),
                Triple(stringResource(R.string.action_volume_down), "Lower volume", Icons.Filled.VolumeDown),
                Triple(stringResource(R.string.action_volume_mute), "Mute volume", Icons.Filled.VolumeOff),
                Triple(stringResource(R.string.action_brightness_up), "Increase brightness", Icons.Filled.BrightnessHigh),
                Triple(stringResource(R.string.action_brightness_down), "Decrease brightness", Icons.Filled.BrightnessLow),
                Triple(stringResource(R.string.action_go_home), "Go home", Icons.Filled.Home),
                Triple(stringResource(R.string.action_go_back), "Go back", Icons.Filled.ArrowBack),
                Triple(stringResource(R.string.action_open_settings), "Open settings", Icons.Filled.Settings)
            )
            quickActions.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    pair.forEach { (label, cmd, icon) ->
                        OutlinedCard(
                            onClick = { vm.submitCommand(cmd) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(label, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            // Permission status section
            SectionHeader(stringResource(R.string.permission_status))
            PermissionStatusRow(
                title = stringResource(R.string.microphone_permission),
                reason = stringResource(R.string.microphone_permission_reason),
                granted = isGranted(AppPermission.MICROPHONE),
                onAction = { requestOrOpenSettings(AppPermission.MICROPHONE) }
            )
            PermissionStatusRow(
                title = stringResource(R.string.notification_permission),
                reason = stringResource(R.string.notification_permission_reason),
                granted = isGranted(AppPermission.NOTIFICATIONS),
                onAction = { requestOrOpenSettings(AppPermission.NOTIFICATIONS) }
            )
            PermissionStatusRow(
                title = stringResource(R.string.overlay_permission),
                reason = stringResource(R.string.overlay_permission_reason),
                granted = isGranted(AppPermission.OVERLAY),
                onAction = { requestOrOpenSettings(AppPermission.OVERLAY) },
                actionLabel = stringResource(R.string.open_overlay_settings)
            )
            PermissionStatusRow(
                title = stringResource(R.string.accessibility_permission),
                reason = stringResource(R.string.accessibility_permission_reason),
                granted = isGranted(AppPermission.ACCESSIBILITY),
                onAction = { requestOrOpenSettings(AppPermission.ACCESSIBILITY) },
                actionLabel = stringResource(R.string.open_accessibility_settings)
            )
            PermissionStatusRow(
                title = stringResource(R.string.write_settings_permission),
                reason = stringResource(R.string.write_settings_permission_reason),
                granted = isGranted(AppPermission.WRITE_SETTINGS),
                onAction = { requestOrOpenSettings(AppPermission.WRITE_SETTINGS) }
            )
            PermissionStatusRow(
                title = stringResource(R.string.battery_optimization),
                reason = stringResource(R.string.battery_optimization_reason),
                granted = isGranted(AppPermission.BATTERY_OPTIMIZATION),
                onAction = { requestOrOpenSettings(AppPermission.BATTERY_OPTIMIZATION) },
                actionLabel = stringResource(R.string.open_battery_settings)
            )

            // Screen capture note
            PhoneActionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.ScreenshotMonitor, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(stringResource(R.string.screen_capture_permission), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.screen_capture_permission_reason), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            // Permission recovery & diagnostics
            SectionHeader(stringResource(R.string.permission_recovery))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { runCatching { context.startActivity(vm.permissionManager.appDetailsIntent()) } },
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.open_app_settings)) }
                Button(
                    onClick = { vm.runDiagnostics() },
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.run_diagnostics)) }
            }

            if (diagnostics.isNotEmpty()) {
                PhoneActionCard {
                    Text(stringResource(R.string.diagnostics), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    diagnostics.forEach { line ->
                        Text("• $line", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp))
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}
