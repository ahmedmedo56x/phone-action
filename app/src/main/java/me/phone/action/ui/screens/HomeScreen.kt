package me.phone.action.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import me.phone.action.R
import me.phone.action.core.permissions.AppPermission
import me.phone.action.data.model.AiProviderId
import me.phone.action.data.model.AssistantState
import me.phone.action.service.FloatingAssistantService
import me.phone.action.service.FloatingOverlayState
import me.phone.action.ui.MainViewModel
import me.phone.action.ui.components.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: MainViewModel,
    onOpenVoice: () -> Unit,
    onOpenActions: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPhoneControl: () -> Unit,
    onOpenScreen: () -> Unit,
    onOpenSetup: () -> Unit
) {
    val context = LocalContext.current
    val assistantState by vm.assistantState.collectAsState()
    val transcript by vm.liveTranscript.collectAsState()
    val response by vm.lastResponse.collectAsState()
    val error by vm.errorMessage.collectAsState()
    val prefs by vm.appPreferences.collectAsState()
    val permissions by vm.permissions.collectAsState()
    val history by vm.history.collectAsState()
    val floatingActive by FloatingOverlayState.running.collectAsState()

    var commandText by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { vm.refreshPermissions() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.home_tagline), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = onOpenModels) {
                    Icon(Icons.Filled.Psychology, contentDescription = stringResource(R.string.nav_models))
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.nav_settings))
                }
            }
        }

        // Model selector chip
        val currentProvider = AiProviderId.fromId(prefs.aiProvider)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AssistChip(
                onClick = onOpenModels,
                label = {
                    val modelLabel = when (currentProvider) {
                        AiProviderId.OPENAI -> prefs.aiModelOpenAi
                        AiProviderId.GEMINI -> prefs.aiModelGemini
                        AiProviderId.ANTHROPIC -> prefs.aiModelAnthropic
                        AiProviderId.LOCAL -> stringResource(R.string.provider_local)
                    }
                    Text("${currentProvider.displayName} • $modelLabel", maxLines = 1)
                },
                leadingIcon = { Icon(Icons.Filled.SmartToy, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            StatusPill(stringResource(assistantStateLabel(assistantState)), assistantStateColor(assistantState))
        }

        // Center Orb & primary voice activation
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                StateOrb(
                    state = assistantState,
                    onClick = {
                        if (assistantState == AssistantState.LISTENING) vm.stopListening()
                        else vm.startListening()
                    }
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (assistantState == AssistantState.LISTENING) vm.stopListening()
                        else vm.startListening()
                    },
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp)
                ) {
                    Icon(
                        if (assistantState == AssistantState.LISTENING) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (assistantState == AssistantState.LISTENING) R.string.stop_listening else R.string.tap_to_speak))
                }
            }
        }

        ErrorBanner(error) { }

        // Transcript / Response preview if present
        if (transcript.isNotBlank() || response != null) {
            PhoneActionCard(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)) {
                if (transcript.isNotBlank()) {
                    Text(stringResource(R.string.live_transcription), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(transcript, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(8.dp))
                }
                if (response != null) {
                    Text(stringResource(R.string.assistant_response), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                    Text(response!!, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        // Text command input
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = commandText,
                onValueChange = { commandText = it },
                placeholder = { Text(stringResource(R.string.type_a_command)) },
                modifier = Modifier.weight(1f),
                singleLine = true,
                shape = RoundedCornerShape(50),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    val c = commandText
                    if (c.isNotBlank()) {
                        onCommandSubmit(vm, c)
                        commandText = ""
                    }
                }),
                trailingIcon = {
                    if (commandText.isNotBlank()) {
                        IconButton(onClick = {
                            val c = commandText
                            commandText = ""
                            onCommandSubmit(vm, c)
                        }) {
                            Icon(Icons.Filled.Send, contentDescription = stringResource(R.string.send))
                        }
                    }
                }
            )
        }

        // Quick command suggestions
        Text(stringResource(R.string.quick_commands), style = MaterialTheme.typography.titleMedium)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val suggestions = listOf(
                "Open WhatsApp",
                stringResource(R.string.action_volume_up),
                stringResource(R.string.action_open_settings),
                stringResource(R.string.action_go_home),
                "Search for weather today",
                stringResource(R.string.screen_assistant_title)
            )
            items(suggestions) { s ->
                AssistChip(onClick = { onCommandSubmit(vm, s) }, label = { Text(s) })
            }
        }

        // Quick action shortcuts
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedCard(onClick = onOpenActions, modifier = Modifier.weight(1f), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Icon(Icons.Filled.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.nav_actions), style = MaterialTheme.typography.titleSmall)
                }
            }
            OutlinedCard(onClick = onOpenScreen, modifier = Modifier.weight(1f), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Icon(Icons.Filled.ScreenshotMonitor, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.nav_screen), style = MaterialTheme.typography.titleSmall)
                }
            }
        }

        // Floating assistant card
        val overlayGranted = permissions.firstOrNull { it.permission == AppPermission.OVERLAY }?.granted == true
        PhoneActionCard(
            onClick = {
                if (!overlayGranted) {
                    runCatching {
                        context.startActivity(permissionSettingsIntent(context, AppPermission.OVERLAY, vm))
                    }
                } else {
                    val intent = Intent(context, FloatingAssistantService::class.java).apply {
                        action = if (floatingActive) FloatingAssistantService.ACTION_STOP else FloatingAssistantService.ACTION_START
                    }
                    if (floatingActive) context.startService(intent) else ContextCompat.startForegroundService(context, intent)
                }
            }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.RadioButtonChecked, contentDescription = null, tint = if (floatingActive) Color(0xFF22C55E) else MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.floating_assistant), style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (floatingActive) stringResource(R.string.enabled) else stringResource(R.string.floating_assistant_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = {
                    if (!overlayGranted) {
                        runCatching { context.startActivity(permissionSettingsIntent(context, AppPermission.OVERLAY, vm)) }
                    } else {
                        val intent = Intent(context, FloatingAssistantService::class.java).apply {
                            action = if (floatingActive) FloatingAssistantService.ACTION_STOP else FloatingAssistantService.ACTION_START
                        }
                        if (floatingActive) context.startService(intent) else ContextCompat.startForegroundService(context, intent)
                    }
                }) {
                    Text(stringResource(if (floatingActive) R.string.stop_floating else if (overlayGranted) R.string.start_floating else R.string.open_overlay_settings))
                }
            }
        }

        // Permission readiness warnings
        val micGranted = permissions.firstOrNull { it.permission == AppPermission.MICROPHONE }?.granted == true
        if (!micGranted) {
            PhoneActionCard(containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.permission_warnings), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.mic_permission_required), style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = onOpenPhoneControl) { Text(stringResource(R.string.phone_control_title)) }
                }
            }
        }

        // Recent activity
        SectionHeader(
            title = stringResource(R.string.recent_activity),
            trailing = { TextButton(onClick = onOpenHistory) { Text(stringResource(R.string.view_all)) } }
        )
        if (history.isEmpty()) {
            Text(stringResource(R.string.history_empty_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            history.take(4).forEach { item ->
                PhoneActionCard(contentPadding = PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (item.status == "success") Icons.Filled.CheckCircle else if (item.status == "failed") Icons.Filled.Cancel else Icons.Filled.Info,
                            contentDescription = null,
                            tint = if (item.status == "success") Color(0xFF22C55E) else if (item.status == "failed") Color(0xFFEF4444) else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            Text(item.detail.lines().lastOrNull().orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        TextButton(onClick = onOpenSetup, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(R.string.open_setup))
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun onCommandSubmit(vm: MainViewModel, command: String) {
    vm.submitCommand(command)
}

private fun permissionSettingsIntent(context: android.content.Context, perm: AppPermission, vm: MainViewModel): Intent {
    return vm.permissionManager.settingsIntent(perm)
}
