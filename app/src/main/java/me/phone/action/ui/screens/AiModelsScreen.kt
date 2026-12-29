package me.phone.action.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import me.phone.action.R
import me.phone.action.data.model.AiProviderId
import me.phone.action.ui.MainViewModel
import me.phone.action.ui.components.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiModelsScreen(
    vm: MainViewModel,
    onBack: (() -> Unit)? = null
) {
    val prefs by vm.appPreferences.collectAsState()
    val aiTesting by vm.aiTesting.collectAsState()
    val aiTestDetail by vm.aiTestDetail.collectAsState()
    val aiTestState by vm.aiTestState.collectAsState()

    var selectedProvider by remember { mutableStateOf(AiProviderId.fromId(prefs.aiProvider)) }
    LaunchedEffect(prefs.aiProvider) {
        selectedProvider = AiProviderId.fromId(prefs.aiProvider)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ai_models_title)) },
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
            Text(stringResource(R.string.default_provider_label) + ": " + AiProviderId.fromId(prefs.aiProvider).displayName, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AiProviderId.entries.forEach { p ->
                    FilterChip(
                        selected = selectedProvider == p,
                        onClick = { selectedProvider = p },
                        label = { Text(p.displayName) }
                    )
                }
            }

            if (selectedProvider == AiProviderId.LOCAL) {
                PhoneActionCard {
                    Text(stringResource(R.string.provider_local), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Local commands run fully on-device with no API key and no network calls: open apps, settings, volume, brightness, search, home/back, and routines.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { vm.setProvider(AiProviderId.LOCAL) },
                        enabled = prefs.aiProvider != AiProviderId.LOCAL.id
                    ) {
                        Text(if (prefs.aiProvider == AiProviderId.LOCAL.id) stringResource(R.string.enabled) else stringResource(R.string.set_default_provider))
                    }
                }
            } else {
                ProviderConfigCard(
                    provider = selectedProvider,
                    vm = vm,
                    isDefault = prefs.aiProvider == selectedProvider.id,
                    modelValue = when (selectedProvider) {
                        AiProviderId.OPENAI -> prefs.aiModelOpenAi
                        AiProviderId.GEMINI -> prefs.aiModelGemini
                        AiProviderId.ANTHROPIC -> prefs.aiModelAnthropic
                        AiProviderId.LOCAL -> ""
                    },
                    aiTesting = aiTesting,
                    aiTestDetail = if (aiTestState?.first == selectedProvider.id) aiTestDetail else null,
                    aiTestSuccess = aiTestState?.second
                )
            }

            PhoneActionCard {
                Text(stringResource(R.string.proxy_url_label), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.security_proxy_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                var proxy by remember(prefs.customProxyUrl) { mutableStateOf(prefs.customProxyUrl) }
                OutlinedTextField(
                    value = proxy,
                    onValueChange = { proxy = it },
                    placeholder = { Text("https://your-proxy.example.com/v1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                )
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { vm.updatePreferences { it.copy(customProxyUrl = proxy.trim()) } }) {
                    Text(stringResource(R.string.save))
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ProviderConfigCard(
    provider: AiProviderId,
    vm: MainViewModel,
    isDefault: Boolean,
    modelValue: String,
    aiTesting: Boolean,
    aiTestDetail: String?,
    aiTestSuccess: Boolean?
) {
    var apiKeyInput by remember(provider) { mutableStateOf("") }
    var keyVisible by remember(provider) { mutableStateOf(false) }
    var modelInput by remember(provider, modelValue) { mutableStateOf(modelValue) }
    var hasSavedKey by remember(provider) { mutableStateOf(vm.hasApiKey(provider)) }
    var keySavedNotice by remember(provider) { mutableStateOf(false) }

    PhoneActionCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(provider.displayName, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (isDefault) {
                StatusPill(stringResource(R.string.enabled), Color(0xFF22C55E))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (hasSavedKey) stringResource(R.string.api_key_saved) else stringResource(R.string.api_key_not_saved),
            style = MaterialTheme.typography.bodySmall,
            color = if (hasSavedKey) Color(0xFF16A34A) else MaterialTheme.colorScheme.tertiary
        )
        if (keySavedNotice) {
            Text(stringResource(R.string.api_key_saved), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }

        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = apiKeyInput,
            onValueChange = { apiKeyInput = it; keySavedNotice = false },
            label = { Text(stringResource(R.string.api_key)) },
            singleLine = true,
            visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = {
                TextButton(onClick = { keyVisible = !keyVisible }) {
                    Text(stringResource(if (keyVisible) R.string.hide_key else R.string.show_key))
                }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            Button(
                onClick = {
                    if (apiKeyInput.isNotBlank()) {
                        vm.saveApiKey(provider, apiKeyInput.trim())
                        apiKeyInput = ""
                        hasSavedKey = true
                        keySavedNotice = true
                    }
                },
                enabled = apiKeyInput.isNotBlank()
            ) { Text(stringResource(R.string.save)) }

            OutlinedButton(
                onClick = {
                    vm.clearApiKey(provider)
                    hasSavedKey = false
                    keySavedNotice = false
                },
                enabled = hasSavedKey
            ) { Text(stringResource(R.string.delete)) }
        }

        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = modelInput,
            onValueChange = { modelInput = it },
            label = { Text(stringResource(R.string.model_name_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        )
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = {
            if (modelInput.isNotBlank()) vm.setModelForProvider(provider, modelInput.trim())
        }) { Text(stringResource(R.string.save) + " " + stringResource(R.string.model_label)) }

        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    vm.setModelForProvider(provider, modelInput.trim().ifBlank { provider.defaultModel })
                    vm.testConnection(provider, modelInput.trim().ifBlank { provider.defaultModel })
                },
                enabled = !aiTesting
            ) {
                if (aiTesting) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.test_connection))
            }

            OutlinedButton(onClick = { vm.setProvider(provider) }, enabled = !isDefault) {
                Text(stringResource(if (isDefault) R.string.enabled else R.string.set_default_provider))
            }
        }

        if (!hasSavedKey) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.no_api_key), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        if (aiTestDetail != null) {
            Spacer(Modifier.height(12.dp))
            PhoneActionCard(
                contentPadding = PaddingValues(12.dp),
                containerColor = when (aiTestSuccess) {
                    true -> Color(0xFF22C55E).copy(alpha = 0.12f)
                    false -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                    null -> MaterialTheme.colorScheme.surfaceVariant
                }
            ) {
                if (aiTestSuccess != null) {
                    Text(
                        stringResource(if (aiTestSuccess) R.string.connection_success else R.string.connection_failed),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(Modifier.height(4.dp))
                }
                Text(aiTestDetail, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
