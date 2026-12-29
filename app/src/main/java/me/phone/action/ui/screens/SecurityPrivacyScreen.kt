package me.phone.action.ui.screens

import android.content.Intent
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
import me.phone.action.R
import me.phone.action.core.permissions.AppPermission
import me.phone.action.service.PhoneActionAccessibilityService
import me.phone.action.service.ScreenCaptureState
import me.phone.action.ui.MainViewModel
import me.phone.action.ui.components.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityPrivacyScreen(
    vm: MainViewModel,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val prefs by vm.appPreferences.collectAsState()
    val permissions by vm.permissions.collectAsState()
    val emergencyActive by vm.emergencyShutdownActive.collectAsState()

    var confirmClearConversations by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    var confirmClearKeys by remember { mutableStateOf(false) }
    var confirmEmergency by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.refreshPermissions() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.security_title)) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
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
            // Emergency shutdown / re-enable
            PhoneActionCard(containerColor = if (emergencyActive) Color(0xFFEF4444).copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.PowerSettingsNew, contentDescription = null, tint = if (emergencyActive) Color(0xFFEF4444) else MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.emergency_shutdown), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    if (emergencyActive) stringResource(R.string.emergency_active_banner) else stringResource(R.string.emergency_shutdown_confirm),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                if (emergencyActive) {
                    Button(onClick = { vm.resumeAssistant() }) {
                        Text(stringResource(R.string.re_enable_assistant))
                    }
                } else {
                    OutlinedButton(onClick = { confirmEmergency = true }) {
                        Text(stringResource(R.string.emergency_shutdown))
                    }
                }
            }

            // Confirmation settings
            SectionHeader(stringResource(R.string.confirmation_settings))
            PhoneActionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.confirm_sensitive_actions), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = prefs.confirmSensitiveActions,
                        onCheckedChange = { v -> vm.updatePreferences { it.copy(confirmSensitiveActions = v) } }
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.confirm_app_launch), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = prefs.confirmAppLaunch,
                        onCheckedChange = { v -> vm.updatePreferences { it.copy(confirmAppLaunch = v) } }
                    )
                }
            }

            // Service management
            SectionHeader(stringResource(R.string.service_management))
            PhoneActionCard {
                val a11yGranted = permissions.firstOrNull { it.permission == AppPermission.ACCESSIBILITY }?.granted == true
                Text(stringResource(R.string.accessibility_permission), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Status: " + stringResource(if (a11yGranted) R.string.enabled else R.string.disabled) + ". Phone Action never clicks or types automatically through Accessibility.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = {
                    runCatching { context.startActivity(vm.permissionManager.settingsIntent(AppPermission.ACCESSIBILITY)) }
                }) { Text(stringResource(R.string.open_accessibility_settings)) }
            }

            // Permission overview
            SectionHeader(stringResource(R.string.permission_overview))
            PhoneActionCard {
                AppPermission.entries.forEach { p ->
                    val granted = permissions.firstOrNull { it.permission == p }?.granted == true
                    InfoRow(
                        label = p.id.replace('_', ' ').replaceFirstChar { it.uppercase() },
                        value = stringResource(if (granted) R.string.granted else R.string.not_granted),
                        valueColor = if (granted) Color(0xFF16A34A) else MaterialTheme.colorScheme.tertiary
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    runCatching { context.startActivity(vm.permissionManager.appDetailsIntent()) }
                }) { Text(stringResource(R.string.open_app_settings)) }
            }

            // Data controls
            SectionHeader(stringResource(R.string.data_controls))
            PhoneActionCard {
                OutlinedButton(onClick = { confirmClearConversations = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.delete_conversations))
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { confirmClearHistory = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.delete_history))
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { confirmClearKeys = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Delete stored API keys & tokens")
                }
            }

            // Privacy info
            SectionHeader(stringResource(R.string.privacy_information))
            PhoneActionCard {
                Text(stringResource(R.string.privacy_info_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmEmergency) {
        AlertDialog(
            onDismissRequest = { confirmEmergency = false },
            title = { Text(stringResource(R.string.emergency_shutdown)) },
            text = { Text(stringResource(R.string.emergency_shutdown_confirm)) },
            confirmButton = {
                Button(onClick = {
                    vm.emergencyShutdown()
                    // Also stop any active screen capture session service
                    context.stopService(Intent(context, me.phone.action.service.ScreenCaptureService::class.java))
                    ScreenCaptureState.clearSession()
                    confirmEmergency = false
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmergency = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (confirmClearConversations) {
        ConfirmDeleteDialog(
            onConfirm = { vm.clearConversations(); confirmClearConversations = false },
            onDismiss = { confirmClearConversations = false }
        )
    }
    if (confirmClearHistory) {
        ConfirmDeleteDialog(
            onConfirm = { vm.clearHistory(); confirmClearHistory = false },
            onDismiss = { confirmClearHistory = false }
        )
    }
    if (confirmClearKeys) {
        ConfirmDeleteDialog(
            onConfirm = { vm.clearAllCredentials(); confirmClearKeys = false },
            onDismiss = { confirmClearKeys = false }
        )
    }
}

@Composable
private fun ConfirmDeleteDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.confirm_delete_data)) },
        confirmButton = {
            Button(onClick = onConfirm) { Text(stringResource(R.string.delete)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}
