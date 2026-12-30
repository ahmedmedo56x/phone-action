package me.phone.action

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.phone.action.service.IncomingCommandBus
import me.phone.action.ui.theme.PhoneActionTheme

/**
 * Handles PROCESS_TEXT from other apps' text selection menus, in the same
 * dialog-style entry point provided by PhoneDive's TextActionActivity.
 */
class TextActionActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            ?: intent?.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            ?: ""

        setContent {
            PhoneActionTheme(darkTheme = false) {
                TextActionDialogContent(
                    text = text,
                    onSendToAssistant = { command ->
                        IncomingCommandBus.postCommand(command)
                        openMainApp()
                        finish()
                    },
                    onClose = { finish() }
                )
            }
        }
    }

    private fun openMainApp() {
        val launch = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(launch)
    }
}

@Composable
private fun TextActionDialogContent(
    text: String,
    onSendToAssistant: (String) -> Unit,
    onClose: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = stringResource(R.string.text_action_label),
                style = MaterialTheme.typography.titleLarge
            )
            if (text.isBlank()) {
                Text(
                    text = stringResource(R.string.text_action_no_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Text(
                        text = text,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(onClick = onClose) {
                    Text(stringResource(R.string.cancel))
                }
            }
            if (text.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val explainPrompt = stringResource(R.string.text_action_prompt_fmt, text)
                    OutlinedButton(
                        onClick = { onSendToAssistant(explainPrompt) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.text_action_explain), maxLines = 1)
                    }
                    Button(
                        onClick = { onSendToAssistant(text) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.text_action_send), maxLines = 1)
                    }
                }
            }
        }
    }
}
