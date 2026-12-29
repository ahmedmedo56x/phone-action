package me.phone.action.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import me.phone.action.data.model.AssistantState
import me.phone.action.service.ScreenCaptureState
import me.phone.action.ui.MainViewModel
import me.phone.action.ui.components.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenAssistantScreen(
    vm: MainViewModel,
    onRequestScreenCapture: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val prefs by vm.appPreferences.collectAsState()
    val capture by ScreenCaptureState.state.collectAsState()
    val response by vm.lastResponse.collectAsState()
    val error by vm.errorMessage.collectAsState()
    val assistantState by vm.assistantState.collectAsState()

    var question by remember { mutableStateOf("Explain what is displayed on my screen") }
    var localScreenText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { vm.refreshPermissions() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.screen_assistant_title)) },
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
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(stringResource(R.string.screen_assistant_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            PhoneActionCard(containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f)) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Filled.PrivacyTip, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.screen_privacy_note), style = MaterialTheme.typography.bodySmall)
                }
            }

            // Mode 1: Accessibility live text (no image sent unless AI configured)
            PhoneActionCard {
                Text("Read visible text on current screen", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text("Uses your enabled Accessibility service. Password fields are excluded. Works without screenshots.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                val a11yGranted = vm.permissionManager.check(AppPermission.ACCESSIBILITY)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (a11yGranted) {
                        Button(onClick = {
                            val summary = me.phone.action.service.PhoneActionAccessibilityService.instance?.readCurrentScreen()
                            localScreenText = summary?.plainText?.ifBlank { "No readable text exposed." } ?: "Service connected but no active window text."
                            vm.explainScreen(question.ifBlank { "Explain the screen" }, useImage = false)
                        }, modifier = Modifier.weight(1f)) {
                            Text("Read screen")
                        }
                    } else {
                        Button(onClick = {
                            runCatching { context.startActivity(vm.permissionManager.settingsIntent(AppPermission.ACCESSIBILITY)) }
                        }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.open_accessibility_settings))
                        }
                    }
                    OutlinedButton(onClick = {
                        vm.explainScreen(question.ifBlank { "Explain the screen" }, useImage = false)
                    }) {
                        Text(stringResource(R.string.ask_about_screen))
                    }
                }
                if (localScreenText != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(localScreenText!!.take(1500), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Mode 2: Screenshot capture + vision AI
            PhoneActionCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.request_screen_capture), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (capture.capturing) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        StatusPill(
                            if (capture.hasFrame) stringResource(R.string.screen_capture_active) else stringResource(R.string.screen_unavailable),
                            if (capture.hasFrame) Color(0xFF22C55E) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Capture requires Android system consent each time. The screenshot is never saved to disk. Sending it for explanation requires a configured vision-capable AI model.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                if (capture.error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(capture.error!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onRequestScreenCapture, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.request_screen_capture), maxLines = 1)
                    }
                    Button(
                        onClick = { vm.explainScreen(question.ifBlank { "Explain what is displayed" }, useImage = true) },
                        enabled = capture.hasFrame
                    ) {
                        Text(stringResource(R.string.ask_about_screen))
                    }
                }
            }

            OutlinedTextField(
                value = question,
                onValueChange = { question = it },
                label = { Text(stringResource(R.string.ask_about_screen)) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp)
            )

            if (assistantState == AssistantState.PROCESSING || assistantState == AssistantState.RESPONDING) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.loading))
                }
            }

            ErrorBanner(error, onDismiss = { vm.clearError() })

            if (response != null) {
                PhoneActionCard {
                    Text(stringResource(R.string.assistant_response), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(6.dp))
                    Text(response!!, style = MaterialTheme.typography.bodyLarge)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
