package me.phone.action.ui.screens

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import me.phone.action.R
import me.phone.action.core.permissions.AppPermission
import me.phone.action.data.model.AiProviderId
import me.phone.action.data.model.AssistantState
import me.phone.action.service.FloatingAssistantService
import me.phone.action.service.FloatingOverlayState
import me.phone.action.service.PhoneActionNotificationService
import me.phone.action.ui.MainViewModel
import me.phone.action.ui.components.*
import me.phone.action.widget.PhoneActionWidget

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
    onOpenAutomation: () -> Unit = {},
    onOpenSecurity: () -> Unit = {},
    onOpenSetup: () -> Unit
) {
    val context = LocalContext.current
    val assistantState by vm.assistantState.collectAsState()
    val transcript by vm.liveTranscript.collectAsState()
    val response by vm.lastResponse.collectAsState()
    val error by vm.errorMessage.collectAsState()
    val prefs by vm.appPreferences.collectAsState()
    val setup by vm.setupProgress.collectAsState()
    val permissions by vm.permissions.collectAsState()
    val history by vm.history.collectAsState()
    val floatingActive by FloatingOverlayState.running.collectAsState()
    val aiTesting by vm.aiTesting.collectAsState()
    val aiTestDetail by vm.aiTestDetail.collectAsState()
    val aiTestState by vm.aiTestState.collectAsState()

    var commandText by remember { mutableStateOf("") }
    var apiKeyInput by remember { mutableStateOf("") }
    var keySavedTick by remember { mutableStateOf(0) }
    var advancedExpanded by remember { mutableStateOf(false) }
    var notifListenerGranted by remember { mutableStateOf(PhoneActionNotificationService.isAccessGranted(context)) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        vm.refreshPermissions()
        notifListenerGranted = PhoneActionNotificationService.isAccessGranted(context)
    }

    LaunchedEffect(Unit) { vm.refreshPermissions() }

    val runtimePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        vm.refreshPermissions()
    }

    fun grantPermission(permission: AppPermission) {
        val runtime = vm.permissionManager.runtimeRequestPermissions(permission)
        if (runtime != null && !vm.permissionManager.check(permission)) {
            runtimePermissionLauncher.launch(runtime.first())
        } else {
            runCatching { context.startActivity(vm.permissionManager.settingsIntent(permission)) }
        }
    }

    val currentProvider = AiProviderId.fromId(prefs.aiProvider)
    val hasKey = remember(keySavedTick, currentProvider) {
        currentProvider == AiProviderId.LOCAL || vm.hasApiKey(currentProvider)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Header (matches PhoneDive's top row: name + Setup + Settings icon)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    stringResource(R.string.home_tagline),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onOpenSetup) {
                Text(stringResource(R.string.nav_setup))
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.nav_settings))
            }
        }

        // 2. Status / ready card + primary voice button
        PhoneActionCard(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                StatusPill(
                    text = stringResource(assistantStateLabel(assistantState)),
                    color = assistantStateColor(assistantState)
                )
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    if (assistantState == AssistantState.LISTENING) vm.stopListening() else vm.startListening()
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(vertical = 14.dp)
            ) {
                Icon(
                    if (assistantState == AssistantState.LISTENING) Icons.Filled.Stop else Icons.Filled.Mic,
                    contentDescription = null
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(
                        if (assistantState == AssistantState.LISTENING) R.string.stop_listening else R.string.tap_to_speak
                    )
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = onOpenVoice, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.nav_voice), maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        val overlayGranted = permissions.firstOrNull { it.permission == AppPermission.OVERLAY }?.granted == true
                        if (!overlayGranted) {
                            grantPermission(AppPermission.OVERLAY)
                        } else {
                            val intent = Intent(context, FloatingAssistantService::class.java).apply {
                                action = if (floatingActive) FloatingAssistantService.ACTION_STOP else FloatingAssistantService.ACTION_START
                            }
                            runCatching {
                                if (floatingActive) context.startService(intent) else ContextCompat.startForegroundService(context, intent)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        stringResource(if (floatingActive) R.string.stop_floating else R.string.floating_assistant),
                        maxLines = 1
                    )
                }
            }
        }

        ErrorBanner(error) { vm.clearError() }

        // 3. Transcript and response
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

        // 4. Text command input
        OutlinedTextField(
            value = commandText,
            onValueChange = { commandText = it },
            placeholder = { Text(stringResource(R.string.type_a_command)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = {
                val c = commandText.trim()
                if (c.isNotBlank()) {
                    vm.submitCommand(c)
                    commandText = ""
                }
            }),
            trailingIcon = {
                if (commandText.isNotBlank()) {
                    IconButton(onClick = {
                        val c = commandText.trim()
                        commandText = ""
                        if (c.isNotBlank()) vm.submitCommand(c)
                    }) {
                        Icon(Icons.Filled.Send, contentDescription = stringResource(R.string.send))
                    }
                }
            }
        )

        // 5. Setup progress card (matches PhoneDive's setup step card)
        PhoneActionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.titleMedium)
                StatusPill(
                    text = if (setup.completed) stringResource(R.string.setup_done_badge)
                           else stringResource(R.string.setup_step_counter, setup.currentStep.coerceIn(0, 5) + 1, 6),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { (setup.currentStep.coerceIn(0, 5) + 1) / 6f },
                modifier = Modifier.fillMaxWidth().height(6.dp)
            )
            Spacer(Modifier.height(10.dp))
            val stepTitles = listOf(
                stringResource(R.string.setup_step_welcome),
                stringResource(R.string.setup_step_ai),
                stringResource(R.string.setup_step_permissions),
                stringResource(R.string.setup_step_voice),
                stringResource(R.string.setup_step_control),
                stringResource(R.string.setup_step_review)
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                stepTitles.forEachIndexed { index, title ->
                    AssistChip(
                        onClick = {
                            if (setup.completed || setup.visitedSteps.contains(index) || index <= setup.currentStep) {
                                vm.goToSetupStep(index)
                            }
                            onOpenSetup()
                        },
                        label = { Text(title, style = MaterialTheme.typography.labelSmall) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = if (index == setup.currentStep) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                        )
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Button(onClick = onOpenSetup, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (setup.completed) R.string.open_setup else R.string.continue_setup))
            }
        }

        // 6. AI model & API key card
        PhoneActionCard {
            SectionHeader(stringResource(R.string.ai_model_api_key_section))
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AiProviderId.entries.forEach { provider ->
                    FilterChip(
                        selected = currentProvider == provider,
                        onClick = { vm.setProvider(provider) },
                        label = {
                            Text(
                                when (provider) {
                                    AiProviderId.OPENAI -> stringResource(R.string.provider_openai)
                                    AiProviderId.GEMINI -> stringResource(R.string.provider_gemini)
                                    AiProviderId.ANTHROPIC -> stringResource(R.string.provider_anthropic)
                                    AiProviderId.LOCAL -> stringResource(R.string.provider_local)
                                }
                            )
                        }
                    )
                }
            }

            if (currentProvider != AiProviderId.LOCAL) {
                Spacer(Modifier.height(12.dp))
                val modelOptions = when (currentProvider) {
                    AiProviderId.OPENAI -> listOf("gpt-4o-mini", "gpt-4o")
                    AiProviderId.GEMINI -> listOf("gemini-2.0-flash", "gemini-1.5-flash")
                    AiProviderId.ANTHROPIC -> listOf("claude-3-5-haiku-latest", "claude-3-5-sonnet-latest")
                    AiProviderId.LOCAL -> emptyList()
                }
                val currentModel = when (currentProvider) {
                    AiProviderId.OPENAI -> prefs.aiModelOpenAi
                    AiProviderId.GEMINI -> prefs.aiModelGemini
                    AiProviderId.ANTHROPIC -> prefs.aiModelAnthropic
                    AiProviderId.LOCAL -> ""
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    modelOptions.forEach { model ->
                        FilterChip(
                            selected = currentModel == model,
                            onClick = { vm.setModelForProvider(currentProvider, model) },
                            label = { Text(model) }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = { Text(stringResource(R.string.api_key_label)) },
                    placeholder = {
                        Text(
                            stringResource(if (hasKey) R.string.api_key_saved_hint else R.string.api_key_enter_hint)
                        )
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            vm.saveApiKey(currentProvider, apiKeyInput.trim())
                            apiKeyInput = ""
                            keySavedTick++
                        },
                        enabled = apiKeyInput.isNotBlank()
                    ) {
                        Text(stringResource(R.string.save))
                    }
                    OutlinedButton(
                        onClick = { vm.testConnection(currentProvider) },
                        enabled = !aiTesting && (hasKey || apiKeyInput.isNotBlank())
                    ) {
                        Text(stringResource(R.string.test_connection))
                    }
                }
                if (!aiTestDetail.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = aiTestDetail!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = when (aiTestState?.second) {
                            true -> Color(0xFF16A34A)
                            false -> MaterialTheme.colorScheme.error
                            null -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }

        // 7. Voice section
        PhoneActionCard {
            SectionHeader(stringResource(R.string.settings_voice))
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.recognition_language), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            val recogOptions = listOf("en-US" to "English (US)", "ar-SA" to "العربية", "ar-EG" to "العربية (مصر)")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                recogOptions.forEach { (tag, label) ->
                    FilterChip(
                        selected = prefs.recognitionLanguage == tag,
                        onClick = { vm.updatePreferences { it.copy(recognitionLanguage = tag) } },
                        label = { Text(label) }
                    )
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.voice_replies_label), modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.runSpeechTest() }, enabled = prefs.ttsEnabled) {
                    Text(stringResource(R.string.test_speech))
                }
                Switch(
                    checked = prefs.ttsEnabled,
                    onCheckedChange = { v -> vm.updatePreferences { it.copy(ttsEnabled = v) } }
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.speech_speed_label), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0.8f, 1.0f, 1.2f, 1.5f).forEach { rate ->
                    FilterChip(
                        selected = kotlin.math.abs(prefs.ttsRate - rate) < 0.05f,
                        onClick = { vm.updatePreferences { it.copy(ttsRate = rate) } },
                        label = { Text("${rate}x") }
                    )
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_continuous_listening))
                    Text(
                        stringResource(R.string.continuous_listening_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = prefs.continuousListening,
                    onCheckedChange = { v -> vm.updatePreferences { it.copy(continuousListening = v) } }
                )
            }
        }

        // 8. Behavior toggles (similar to PhoneDive's confirmation / notifications toggles)
        PhoneActionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.settings_notifications_enable), modifier = Modifier.weight(1f))
                Switch(
                    checked = prefs.notificationsEnabled,
                    onCheckedChange = { v -> vm.updatePreferences { it.copy(notificationsEnabled = v) } }
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.confirm_sensitive_label))
                    Text(
                        stringResource(R.string.confirm_sensitive_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = prefs.confirmSensitiveActions,
                    onCheckedChange = { v -> vm.updatePreferences { it.copy(confirmSensitiveActions = v) } }
                )
            }
        }

        // 9. Essential permissions & continuity
        PhoneActionCard {
            SectionHeader(stringResource(R.string.essential_permissions_title))
            Spacer(Modifier.height(8.dp))

            val permissionRows = listOf(
                PermissionRowSpec(AppPermission.ACCESSIBILITY, R.string.accessibility_permission, R.string.accessibility_permission_reason),
                PermissionRowSpec(AppPermission.MICROPHONE, R.string.microphone_permission, R.string.microphone_permission_reason),
                PermissionRowSpec(AppPermission.OVERLAY, R.string.overlay_permission, R.string.overlay_permission_reason),
                PermissionRowSpec(AppPermission.NOTIFICATIONS, R.string.notification_permission, R.string.notification_permission_reason),
                PermissionRowSpec(AppPermission.BATTERY_OPTIMIZATION, R.string.battery_optimization, R.string.battery_optimization_reason),
                PermissionRowSpec(AppPermission.WRITE_SETTINGS, R.string.write_settings_permission, R.string.write_settings_permission_reason)
            )

            permissionRows.forEachIndexed { index, spec ->
                if (index > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp))
                val granted = permissions.firstOrNull { it.permission == spec.permission }?.granted == true
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(spec.titleRes), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(spec.descRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    if (granted) {
                        StatusPill(stringResource(R.string.granted), Color(0xFF16A34A))
                    } else {
                        TextButton(onClick = { grantPermission(spec.permission) }) {
                            Text(stringResource(R.string.enable_label))
                        }
                    }
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.notification_listener_label), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.notification_listener_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                if (notifListenerGranted) {
                    StatusPill(stringResource(R.string.notification_listener_connected), Color(0xFF16A34A))
                } else {
                    TextButton(onClick = {
                        runCatching { context.startActivity(PhoneActionNotificationService.settingsIntent()) }
                    }) {
                        Text(stringResource(R.string.enable_label))
                    }
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.widget_tap_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = {
                    runCatching {
                        val appWidgetManager = AppWidgetManager.getInstance(context)
                        if (appWidgetManager.isRequestPinAppWidgetSupported) {
                            val component = ComponentName(context, PhoneActionWidget::class.java)
                            appWidgetManager.requestPinAppWidget(component, null, null)
                        }
                    }
                }) {
                    Text(stringResource(R.string.add_label))
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.quick_tile_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 10. Quick command suggestions
        Text(stringResource(R.string.quick_commands), style = MaterialTheme.typography.titleMedium)
        val suggestions = listOf(
            stringResource(R.string.action_volume_up),
            stringResource(R.string.action_open_settings),
            stringResource(R.string.action_go_home),
            stringResource(R.string.screen_assistant_title)
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(suggestions) { suggestion ->
                AssistChip(onClick = { vm.submitCommand(suggestion) }, label = { Text(suggestion) })
            }
        }

        // 11. Expandable advanced tools (replaces removed bottom tab pages)
        PhoneActionCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { advancedExpanded = !advancedExpanded }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    stringResource(if (advancedExpanded) R.string.advanced_tools_open else R.string.advanced_tools_closed),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    if (advancedExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null
                )
            }
            if (advancedExpanded) {
                Spacer(Modifier.height(6.dp))
                val advancedEntries = listOf(
                    Triple(stringResource(R.string.nav_voice), Icons.Filled.Mic, onOpenVoice),
                    Triple(stringResource(R.string.nav_actions), Icons.Filled.Bolt, onOpenActions),
                    Triple(stringResource(R.string.nav_screen), Icons.Filled.ScreenshotMonitor, onOpenScreen),
                    Triple(stringResource(R.string.nav_history), Icons.Filled.History, onOpenHistory),
                    Triple(stringResource(R.string.nav_automation), Icons.Filled.Autorenew, onOpenAutomation),
                    Triple(stringResource(R.string.nav_phone), Icons.Filled.SettingsSuggest, onOpenPhoneControl),
                    Triple(stringResource(R.string.nav_models), Icons.Filled.Psychology, onOpenModels),
                    Triple(stringResource(R.string.nav_security), Icons.Filled.Security, onOpenSecurity),
                    Triple(stringResource(R.string.nav_settings), Icons.Filled.Settings, onOpenSettings)
                )
                advancedEntries.forEach { (label, icon, action) ->
                    NavigationDrawerItem(
                        label = { Text(label) },
                        selected = false,
                        icon = { Icon(icon, contentDescription = null) },
                        onClick = action,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }

        // 12. Recent activity summary
        if (history.isNotEmpty()) {
            PhoneActionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.recent_activity), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = onOpenHistory) {
                        Text(stringResource(R.string.view_all))
                    }
                }
                history.take(5).forEach { item ->
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (item.status == "success") Icons.Filled.CheckCircle else Icons.Filled.Info,
                            contentDescription = null,
                            tint = if (item.status == "success") Color(0xFF22C55E) else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            Text(
                                item.detail.lines().lastOrNull().orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

private data class PermissionRowSpec(
    val permission: AppPermission,
    @androidx.annotation.StringRes val titleRes: Int,
    @androidx.annotation.StringRes val descRes: Int
)
