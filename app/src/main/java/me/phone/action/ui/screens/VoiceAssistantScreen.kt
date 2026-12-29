package me.phone.action.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.phone.action.R
import me.phone.action.core.permissions.AppPermission
import me.phone.action.data.model.AssistantState
import me.phone.action.data.model.MessageRole
import me.phone.action.ui.MainViewModel
import me.phone.action.ui.components.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceAssistantScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
    onRequestPhonePermission: () -> Unit
) {
    val context = LocalContext.current
    val assistantState by vm.assistantState.collectAsState()
    val transcript by vm.liveTranscript.collectAsState()
    val response by vm.lastResponse.collectAsState()
    val error by vm.errorMessage.collectAsState()
    val messages by vm.messages.collectAsState()
    val prefs by vm.appPreferences.collectAsState()
    val isSpeaking by vm.ttsSpeaking.collectAsState()

    val listState = rememberLazyListState()

    var pendingLangAfterGrant by remember { mutableStateOf<String?>(null) }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.refreshPermissions()
        if (granted) {
            vm.startListening(pendingLangAfterGrant ?: prefs.recognitionLanguage)
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.voice_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = { vm.clearConversations() }) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = stringResource(R.string.clear_conversation))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Language selector row
            var langExpanded by remember { mutableStateOf(false) }
            val languages = listOf("en-US" to "English (US)", "en-GB" to "English (UK)", "ar-SA" to "العربية (السعودية)", "ar-EG" to "العربية (مصر)")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    OutlinedButton(onClick = { langExpanded = true }, shape = RoundedCornerShape(50)) {
                        Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(languages.firstOrNull { it.first == prefs.recognitionLanguage }?.second ?: prefs.recognitionLanguage)
                        Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(expanded = langExpanded, onDismissRequest = { langExpanded = false }) {
                        languages.forEach { (tag, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    langExpanded = false
                                    vm.updatePreferences { it.copy(recognitionLanguage = tag) }
                                }
                            )
                        }
                    }
                }
                StatusPill(stringResource(assistantStateLabel(assistantState)), assistantStateColor(assistantState))
            }

            ErrorBanner(error, onDismiss = { vm.clearError() })

            if (isSpeaking) {
                Text(
                    stringResource(R.string.state_responding) + "…",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            // Live transcription & response banner
            PhoneActionCard(contentPadding = PaddingValues(14.dp), containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)) {
                Text(stringResource(R.string.live_transcription), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text(
                    transcript.ifBlank { if (assistantState == AssistantState.LISTENING) stringResource(R.string.speak_now) else "—" },
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (transcript.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                )
            }

            // Conversation history
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                if (messages.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Filled.Forum,
                            title = stringResource(R.string.conversation_history),
                            subtitle = stringResource(R.string.tap_to_speak)
                        )
                    }
                } else {
                    items(messages, key = { it.id }) { msg ->
                        val isUser = msg.role == MessageRole.USER
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                        ) {
                            Surface(
                                color = if (isUser) MaterialTheme.colorScheme.primaryContainer else if (msg.isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(20.dp),
                                border = if (isUser) null else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                                modifier = Modifier.widthIn(max = 300.dp)
                            ) {
                                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                    Text(
                                        text = msg.content,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer else if (msg.isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = android.text.format.DateFormat.format("HH:mm", msg.timestamp).toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Control buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = { vm.stopSpeaking() }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.stop_speaking), maxLines = 1)
                }
                OutlinedButton(onClick = { vm.cancelRequest() }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.cancel_request), maxLines = 1)
                }
                if (assistantState == AssistantState.PAUSED) {
                    OutlinedButton(onClick = { vm.resumeAssistant() }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.resume), maxLines = 1)
                    }
                } else {
                    OutlinedButton(onClick = { vm.pauseAssistant() }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.pause), maxLines = 1)
                    }
                }
            }

            // Main mic control
            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                FilledIconButton(
                    onClick = {
                        val micGranted = vm.permissionManager.check(AppPermission.MICROPHONE)
                        if (!micGranted) {
                            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else if (assistantState == AssistantState.LISTENING) {
                            vm.stopListening()
                        } else {
                            vm.startListening()
                        }
                    },
                    modifier = Modifier.size(84.dp),
                    shape = androidx.compose.foundation.shape.CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (assistantState == AssistantState.LISTENING) Color(0xFF22C55E) else MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(
                        if (assistantState == AssistantState.LISTENING) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = stringResource(if (assistantState == AssistantState.LISTENING) R.string.mic_stop else R.string.mic_start),
                        modifier = Modifier.size(38.dp),
                        tint = Color.White
                    )
                }
            }
        }
    }
}
