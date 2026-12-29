package me.phone.action.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.phone.action.BuildConfig
import me.phone.action.R
import me.phone.action.core.update.UpdatePhase
import me.phone.action.ui.MainViewModel
import me.phone.action.ui.components.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    vm: MainViewModel,
    onBack: (() -> Unit)? = null,
    onOpenSecurity: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenAutomation: () -> Unit,
    onOpenSetup: () -> Unit
) {
    val context = LocalContext.current
    val prefs by vm.appPreferences.collectAsState()
    val updateStatus by vm.updateStatus.collectAsState()
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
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
            // General
            SectionHeader(stringResource(R.string.settings_general))
            PhoneActionCard {
                Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                val langOptions = listOf(
                    "system" to stringResource(R.string.language_system),
                    "en" to stringResource(R.string.language_english),
                    "ar" to stringResource(R.string.language_arabic)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    langOptions.forEach { (tag, label) ->
                        FilterChip(
                            selected = prefs.languageTag == tag,
                            onClick = { vm.updatePreferences { it.copy(languageTag = tag) } },
                            label = { Text(label) }
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                val themeOptions = listOf(
                    "system" to stringResource(R.string.theme_system),
                    "light" to stringResource(R.string.theme_light),
                    "dark" to stringResource(R.string.theme_dark)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    themeOptions.forEach { (mode, label) ->
                        FilterChip(
                            selected = prefs.themeMode == mode,
                            onClick = { vm.updatePreferences { it.copy(themeMode = mode) } },
                            label = { Text(label) }
                        )
                    }
                }
            }

            // Voice
            SectionHeader(stringResource(R.string.settings_voice))
            PhoneActionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_voice_output), modifier = Modifier.weight(1f))
                    Switch(checked = prefs.ttsEnabled, onCheckedChange = { v -> vm.updatePreferences { it.copy(ttsEnabled = v) } })
                }
                Spacer(Modifier.height(8.dp))
                Text("${stringResource(R.string.settings_tts_speed)}: ${"%.1f".format(prefs.ttsRate)}x", style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = prefs.ttsRate,
                    onValueChange = { v -> vm.updatePreferences { it.copy(ttsRate = (v * 10).toInt() / 10f) } },
                    valueRange = 0.5f..2.0f
                )
                Text("${stringResource(R.string.settings_tts_pitch)}: ${"%.1f".format(prefs.ttsPitch)}", style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = prefs.ttsPitch,
                    onValueChange = { v -> vm.updatePreferences { it.copy(ttsPitch = (v * 10).toInt() / 10f) } },
                    valueRange = 0.5f..1.8f
                )
                Spacer(Modifier.height(4.dp))
                OutlinedButton(onClick = { vm.runSpeechTest() }) {
                    Text(stringResource(R.string.test_speech))
                }

                HorizontalDivider(Modifier.padding(vertical = 12.dp))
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
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_continuous_listening))
                        Text("Keeps listening between utterances while active.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = prefs.continuousListening, onCheckedChange = { v -> vm.updatePreferences { it.copy(continuousListening = v) } })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_notifications_enable), modifier = Modifier.weight(1f))
                    Switch(checked = prefs.notificationsEnabled, onCheckedChange = { v -> vm.updatePreferences { it.copy(notificationsEnabled = v) } })
                }
            }

            // Shortcuts to other config screens
            PhoneActionCard(onClick = onOpenModels) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Psychology, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_ai_provider), style = MaterialTheme.typography.titleSmall)
                        Text(prefs.aiProvider, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Filled.ChevronRight, contentDescription = null)
                }
            }
            PhoneActionCard(onClick = onOpenAutomation) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Autorenew, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.automation_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Icon(Icons.Filled.ChevronRight, contentDescription = null)
                }
            }
            PhoneActionCard(onClick = onOpenSecurity) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.nav_security), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Icon(Icons.Filled.ChevronRight, contentDescription = null)
                }
            }

            // App updates & APK delivery
            SectionHeader(stringResource(R.string.app_updates))
            PhoneActionCard {
                val phaseLabel = when (updateStatus.phase) {
                    UpdatePhase.IDLE -> stringResource(R.string.update_state_idle)
                    UpdatePhase.CHECKING -> stringResource(R.string.loading)
                    UpdatePhase.UPDATE_AVAILABLE -> stringResource(R.string.update_state_available)
                    UpdatePhase.DOWNLOADING -> stringResource(R.string.update_state_downloading)
                    UpdatePhase.VERIFYING -> stringResource(R.string.update_state_verifying)
                    UpdatePhase.READY_TO_REPLACE -> stringResource(R.string.update_state_ready)
                    UpdatePhase.DELIVERED -> stringResource(R.string.update_state_delivered)
                    UpdatePhase.FAILED -> stringResource(R.string.update_state_failed)
                }
                val phaseColor = when (updateStatus.phase) {
                    UpdatePhase.DELIVERED, UpdatePhase.UPDATE_AVAILABLE -> Color(0xFF22C55E)
                    UpdatePhase.FAILED -> Color(0xFFEF4444)
                    UpdatePhase.DOWNLOADING, UpdatePhase.VERIFYING, UpdatePhase.CHECKING -> Color(0xFFF59E0B)
                    else -> MaterialTheme.colorScheme.primary
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.app_updates), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    StatusPill(phaseLabel, phaseColor)
                }
                Spacer(Modifier.height(6.dp))
                InfoRow(stringResource(R.string.managed_apk_path), "/storage/emulated/0/Download/Phone-Action.apk")

                Spacer(Modifier.height(8.dp))
                Text(updateStatus.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                if (updateStatus.phase == UpdatePhase.DOWNLOADING) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(progress = { updateStatus.progress }, modifier = Modifier.fillMaxWidth())
                }

                Spacer(Modifier.height(12.dp))
                val busy = updateStatus.phase == UpdatePhase.CHECKING || updateStatus.phase == UpdatePhase.DOWNLOADING || updateStatus.phase == UpdatePhase.VERIFYING
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { scope.launch { vm.updateManager.checkForUpdates() } },
                        enabled = !busy
                    ) { Text(stringResource(R.string.check_for_updates)) }
                    OutlinedButton(
                        onClick = { scope.launch { vm.updateManager.downloadVerifyAndDeliver() } },
                        enabled = !busy && updateStatus.artifactId != null
                    ) { Text(stringResource(R.string.download_update)) }
                }

                if (updateStatus.phase == UpdatePhase.DELIVERED) {
                    Spacer(Modifier.height(10.dp))
                    val installSource = updateStatus.localVerifiedApk ?: updateStatus.deliveredFile
                    if (installSource != null) {
                        Button(onClick = {
                            vm.updateManager.launchInstallPrompt(installSource)
                        }) {
                            Text(stringResource(R.string.install_apk))
                        }
                    }
                    Text(stringResource(R.string.install_unknown_apps_note), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.cleanup_old_apks_note), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            // GitHub repository configuration for updates
            PhoneActionCard {
                Text("GitHub Actions source", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(10.dp))
                var owner by remember(prefs.githubOwner) { mutableStateOf(prefs.githubOwner) }
                var repo by remember(prefs.githubRepo) { mutableStateOf(prefs.githubRepo) }
                var workflow by remember(prefs.githubWorkflowId) { mutableStateOf(prefs.githubWorkflowId) }
                var ghToken by remember { mutableStateOf("") }
                var ghTokenVisible by remember { mutableStateOf(false) }
                var hasGhToken by remember { mutableStateOf(vm.hasGithubToken()) }
                var ghSaved by remember { mutableStateOf(false) }

                OutlinedTextField(
                    value = owner,
                    onValueChange = { owner = it; ghSaved = false },
                    label = { Text(stringResource(R.string.github_owner)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = repo,
                    onValueChange = { repo = it; ghSaved = false },
                    label = { Text(stringResource(R.string.github_repo)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = workflow,
                    onValueChange = { workflow = it; ghSaved = false },
                    label = { Text(stringResource(R.string.github_workflow)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = ghToken,
                    onValueChange = { ghToken = it; ghSaved = false },
                    label = { Text(stringResource(R.string.github_token)) },
                    singleLine = true,
                    visualTransformation = if (ghTokenVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        TextButton(onClick = { ghTokenVisible = !ghTokenVisible }) {
                            Text(stringResource(if (ghTokenVisible) R.string.hide_key else R.string.show_key))
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(stringResource(R.string.github_token_note), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(if (hasGhToken) R.string.token_saved else R.string.token_not_set),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (hasGhToken) Color(0xFF16A34A) else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (ghSaved) {
                    Text(stringResource(R.string.done), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        vm.updatePreferences {
                            it.copy(
                                githubOwner = owner.trim(),
                                githubRepo = repo.trim(),
                                githubWorkflowId = workflow.trim().ifBlank { "debug-apk.yml" }
                            )
                        }
                        if (ghToken.isNotBlank()) {
                            vm.saveGithubToken(ghToken.trim())
                            hasGhToken = true
                            ghToken = ""
                        }
                        ghSaved = true
                    }) { Text(stringResource(R.string.save)) }

                    if (hasGhToken) {
                        OutlinedButton(onClick = {
                            vm.clearGithubToken()
                            hasGhToken = false
                        }) { Text(stringResource(R.string.clear_token)) }
                    }
                }
            }

            // About
            SectionHeader(stringResource(R.string.settings_about))
            PhoneActionCard {
                InfoRow(stringResource(R.string.version), vm.updateManager.currentVersionName())
                InfoRow("versionCode", vm.updateManager.currentVersionCode().toString())
                InfoRow(stringResource(R.string.build_info), "Commit ${BuildConfig.GIT_COMMIT} • package ${context.packageName}")
            }

            OutlinedButton(
                onClick = {
                    vm.replaySetup()
                    onOpenSetup()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.replay_setup)) }

            Spacer(Modifier.height(32.dp))
        }
    }
}
