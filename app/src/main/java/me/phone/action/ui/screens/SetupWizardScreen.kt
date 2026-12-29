package me.phone.action.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import me.phone.action.R
import me.phone.action.core.permissions.AppPermission
import me.phone.action.data.model.AiProviderId
import me.phone.action.ui.MainViewModel
import me.phone.action.ui.components.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupWizardScreen(
    vm: MainViewModel,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val setup by vm.setupProgress.collectAsState()
    val prefs by vm.appPreferences.collectAsState()
    val permissions by vm.permissions.collectAsState()
    val step = setup.currentStep.coerceIn(0, 5)

    LaunchedEffect(Unit) { vm.refreshPermissions() }

    val stepTitles = listOf(
        stringResource(R.string.setup_step_welcome),
        stringResource(R.string.setup_step_ai),
        stringResource(R.string.setup_step_permissions),
        stringResource(R.string.setup_step_voice),
        stringResource(R.string.setup_step_control),
        stringResource(R.string.setup_step_review)
    )

    Scaffold(
        topBar = {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.titleLarge)
                    StatusPill(stringResource(R.string.setup_step_counter, step + 1, 6), MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { (step + 1) / 6f },
                    modifier = Modifier.fillMaxWidth().height(6.dp)
                )
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    stepTitles.forEachIndexed { idx, title ->
                        AssistChip(
                            onClick = { if (setup.completed || setup.visitedSteps.contains(idx) || idx <= step) vm.goToSetupStep(idx) },
                            label = { Text(title, style = MaterialTheme.typography.labelSmall) },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = if (idx == step) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                            )
                        )
                    }
                }
            }
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (step > 0) {
                        OutlinedButton(onClick = { vm.goToSetupStep(step - 1) }) {
                            Text(stringResource(R.string.back))
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    when (step) {
                        0 -> Button(onClick = { vm.markSetupStepDone(0) }) { Text(stringResource(R.string.setup_start)) }
                        1 -> {
                            TextButton(onClick = { vm.markSetupStepDone(1, done = true, skipped = true) }) {
                                Text(stringResource(R.string.setup_continue_without_ai))
                            }
                            Button(onClick = { vm.markSetupStepDone(1, done = true, skipped = false) }) {
                                Text(stringResource(R.string.next))
                            }
                        }
                        2, 3, 4 -> Button(onClick = { vm.markSetupStepDone(step) }) {
                            Text(stringResource(R.string.next))
                        }
                        5 -> Button(onClick = { vm.finishSetup(onFinished) }) {
                            Text(stringResource(R.string.finish_and_start))
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (step) {
                0 -> SetupWelcomeStep()
                1 -> SetupAiStep(vm, prefs.aiProvider)
                2 -> SetupPermissionsStep(vm, permissions)
                3 -> SetupVoiceStep(vm)
                4 -> SetupControlStep(vm, permissions)
                5 -> SetupReviewStep(vm, setup)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SetupWelcomeStep() {
    Text(stringResource(R.string.setup_welcome_headline), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
    Text(stringResource(R.string.setup_welcome_body), style = MaterialTheme.typography.bodyLarge)

    PhoneActionCard {
        Text(stringResource(R.string.setup_capabilities_title), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        val caps = listOf(
            stringResource(R.string.setup_cap_1),
            stringResource(R.string.setup_cap_2),
            stringResource(R.string.setup_cap_3),
            stringResource(R.string.setup_cap_4)
        )
        caps.forEach { c ->
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Color(0xFF22C55E), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(c, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    PhoneActionCard(containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f)) {
        Text(stringResource(R.string.setup_limits_title), style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.setup_limits_body), style = MaterialTheme.typography.bodySmall)
    }

    PhoneActionCard {
        Text(stringResource(R.string.setup_privacy_title), style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.setup_privacy_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SetupAiStep(vm: MainViewModel, activeProviderId: String) {
    val current = AiProviderId.fromId(activeProviderId)
    var selected by remember { mutableStateOf(current) }
    var keyInput by remember(selected) { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var savedFlag by remember(selected) { mutableStateOf(vm.hasApiKey(selected)) }
    val aiTesting by vm.aiTesting.collectAsState()
    val aiTestDetail by vm.aiTestDetail.collectAsState()

    Text(stringResource(R.string.setup_ai_headline), style = MaterialTheme.typography.headlineSmall)
    Text(stringResource(R.string.setup_ai_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AiProviderId.entries.forEach { p ->
            FilterChip(selected = selected == p, onClick = { selected = p; savedFlag = vm.hasApiKey(p) }, label = { Text(p.displayName, maxLines = 1) })
        }
    }

    PhoneActionCard {
        Text(selected.displayName, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        if (selected == AiProviderId.LOCAL) {
            Text("Local phone commands work without internet or an API key.", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
            Button(onClick = { vm.setProvider(AiProviderId.LOCAL) }) { Text(stringResource(R.string.apply)) }
        } else {
            OutlinedTextField(
                value = keyInput,
                onValueChange = { keyInput = it },
                label = { Text(stringResource(R.string.api_key)) },
                singleLine = true,
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    TextButton(onClick = { visible = !visible }) {
                        Text(stringResource(if (visible) R.string.hide_key else R.string.show_key))
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Text(stringResource(if (savedFlag) R.string.api_key_saved else R.string.api_key_not_saved), style = MaterialTheme.typography.labelSmall, color = if (savedFlag) Color(0xFF16A34A) else MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (keyInput.isNotBlank()) {
                            vm.saveApiKey(selected, keyInput.trim())
                            vm.setProvider(selected)
                            vm.setModelForProvider(selected, selected.defaultModel)
                            keyInput = ""
                            savedFlag = true
                        }
                    },
                    enabled = keyInput.isNotBlank()
                ) { Text(stringResource(R.string.save)) }
                OutlinedButton(
                    onClick = { vm.testConnection(selected, selected.defaultModel) },
                    enabled = !aiTesting && savedFlag
                ) { Text(stringResource(R.string.test_connection)) }
            }
            if (aiTestDetail != null) {
                Spacer(Modifier.height(10.dp))
                Text(aiTestDetail!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun SetupPermissionsStep(vm: MainViewModel, snapshots: List<me.phone.action.core.permissions.PermissionSnapshot>) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.refreshPermissions() }
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { vm.refreshPermissions() }

    Text(stringResource(R.string.setup_permissions_headline), style = MaterialTheme.typography.headlineSmall)
    Text(stringResource(R.string.setup_permissions_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

    val rows = listOf(
        Triple(AppPermission.MICROPHONE, stringResource(R.string.microphone_permission), stringResource(R.string.microphone_permission_reason)),
        Triple(AppPermission.NOTIFICATIONS, stringResource(R.string.notification_permission), stringResource(R.string.notification_permission_reason)),
        Triple(AppPermission.OVERLAY, stringResource(R.string.overlay_permission), stringResource(R.string.overlay_permission_reason)),
        Triple(AppPermission.ACCESSIBILITY, stringResource(R.string.accessibility_permission), stringResource(R.string.accessibility_permission_reason)),
        Triple(AppPermission.WRITE_SETTINGS, stringResource(R.string.write_settings_permission), stringResource(R.string.write_settings_permission_reason)),
        Triple(AppPermission.BATTERY_OPTIMIZATION, stringResource(R.string.battery_optimization), stringResource(R.string.battery_optimization_reason))
    )
    rows.forEach { (perm, title, reason) ->
        val granted = snapshots.firstOrNull { it.permission == perm }?.granted == true
        PermissionStatusRow(
            title = title,
            reason = reason,
            granted = granted,
            onAction = {
                vm.refreshPermissions()
                val rp = vm.permissionManager.runtimeRequestPermissions(perm)
                if (rp != null && rp.isNotEmpty()) launcher.launch(rp)
                else runCatching { context.startActivity(vm.permissionManager.settingsIntent(perm)) }
            }
        )
    }
}

@Composable
private fun SetupVoiceStep(vm: MainViewModel) {
    val prefs by vm.appPreferences.collectAsState()
    val assistantState by vm.assistantState.collectAsState()
    val transcript by vm.liveTranscript.collectAsState()
    val micTestResult by vm.micTestResult.collectAsState()
    val ttsReady by vm.ttsInitialized.collectAsState()

    Text(stringResource(R.string.setup_voice_headline), style = MaterialTheme.typography.headlineSmall)

    PhoneActionCard {
        Text(stringResource(R.string.recognition_language), style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(8.dp))
        val langs = listOf("en-US" to "English", "ar-SA" to "العربية")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            langs.forEach { (tag, label) ->
                FilterChip(
                    selected = prefs.recognitionLanguage == tag,
                    onClick = { vm.updatePreferences { it.copy(recognitionLanguage = tag) } },
                    label = { Text(label) }
                )
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text(stringResource(R.string.test_speech), style = MaterialTheme.typography.titleSmall)
        Text("TTS engine: " + stringResource(if (ttsReady) R.string.enabled else R.string.loading), style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { vm.runSpeechTest() }) { Text(stringResource(R.string.test_speech)) }
        if (micTestResult != null) {
            Spacer(Modifier.height(4.dp))
            Text(micTestResult!!, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }

        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text(stringResource(R.string.microphone_test), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.live_transcription) + ": " + transcript.ifBlank { "—" }, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        Button(onClick = {
            if (assistantState == me.phone.action.data.model.AssistantState.LISTENING) vm.stopListening()
            else vm.startListening()
        }) {
            Icon(if (assistantState == me.phone.action.data.model.AssistantState.LISTENING) Icons.Filled.Stop else Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(if (assistantState == me.phone.action.data.model.AssistantState.LISTENING) R.string.mic_stop else R.string.start_microphone_test))
        }
    }
}

@Composable
private fun SetupControlStep(vm: MainViewModel, snapshots: List<me.phone.action.core.permissions.PermissionSnapshot>) {
    val context = LocalContext.current
    val prefs by vm.appPreferences.collectAsState()
    val overlayGranted = snapshots.firstOrNull { it.permission == AppPermission.OVERLAY }?.granted == true
    val a11yGranted = snapshots.firstOrNull { it.permission == AppPermission.ACCESSIBILITY }?.granted == true
    val writeSettingsGranted = snapshots.firstOrNull { it.permission == AppPermission.WRITE_SETTINGS }?.granted == true

    LaunchedEffect(Unit) { vm.refreshPermissions() }

    Text(stringResource(R.string.setup_control_headline), style = MaterialTheme.typography.headlineSmall)

    PhoneActionCard {
        Text(stringResource(R.string.floating_assistant), style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.overlay_permission_reason), style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = {
            if (overlayGranted) setFloatingAssistantService(context, true)
            else runCatching { context.startActivity(vm.permissionManager.settingsIntent(AppPermission.OVERLAY)) }
        }) {
            Text(stringResource(if (overlayGranted) R.string.start_floating else R.string.open_overlay_settings))
        }
    }

    PermissionStatusRow(
        title = stringResource(R.string.accessibility_permission),
        reason = stringResource(R.string.accessibility_permission_reason),
        granted = a11yGranted,
        onAction = { runCatching { context.startActivity(vm.permissionManager.settingsIntent(AppPermission.ACCESSIBILITY)) } },
        actionLabel = stringResource(R.string.open_accessibility_settings)
    )

    PermissionStatusRow(
        title = stringResource(R.string.write_settings_permission),
        reason = stringResource(R.string.write_settings_permission_reason),
        granted = writeSettingsGranted,
        onAction = { runCatching { context.startActivity(vm.permissionManager.settingsIntent(AppPermission.WRITE_SETTINGS)) } }
    )

    PhoneActionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.confirm_sensitive_actions), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            Switch(checked = prefs.confirmSensitiveActions, onCheckedChange = { v -> vm.updatePreferences { it.copy(confirmSensitiveActions = v) } })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.confirm_app_launch), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            Switch(checked = prefs.confirmAppLaunch, onCheckedChange = { v -> vm.updatePreferences { it.copy(confirmAppLaunch = v) } })
        }
    }
}

@Composable
private fun SetupReviewStep(vm: MainViewModel, setup: me.phone.action.data.model.SetupProgress) {
    val prefs by vm.appPreferences.collectAsState()
    val permissions by vm.permissions.collectAsState()

    LaunchedEffect(Unit) { vm.refreshPermissions() }

    Text(stringResource(R.string.setup_review_headline), style = MaterialTheme.typography.headlineSmall)
    PhoneActionCard {
        val items = listOf(
            stringResource(R.string.setup_step_welcome) to setup.welcomeDone,
            stringResource(R.string.setup_step_ai) to (setup.aiStepDone || setup.aiSkipped || prefs.aiProvider != "local"),
            stringResource(R.string.setup_step_permissions) to (setup.permissionsStepDone || permissions.firstOrNull { it.permission == AppPermission.MICROPHONE }?.granted == true),
            stringResource(R.string.setup_step_voice) to setup.voiceStepDone,
            stringResource(R.string.setup_step_control) to setup.controlStepDone
        )
        items.forEach { (label, done) ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                StatusPill(
                    text = stringResource(if (done) R.string.step_complete else R.string.step_incomplete),
                    color = if (done) Color(0xFF22C55E) else MaterialTheme.colorScheme.tertiary
                )
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 10.dp))
        InfoRow(stringResource(R.string.ai_provider), AiProviderId.fromId(prefs.aiProvider).displayName)
        InfoRow(stringResource(R.string.recognition_language), prefs.recognitionLanguage)
        Text(
            "Note: steps marked incomplete can still be configured later from Settings. Press Finish to save and open Phone Action.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
