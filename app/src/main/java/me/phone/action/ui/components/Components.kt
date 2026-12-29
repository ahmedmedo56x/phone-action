package me.phone.action.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.phone.action.R
import me.phone.action.data.model.ActionRequest
import me.phone.action.data.model.AssistantState

@Composable
fun PhoneActionCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val cardModifier = modifier
        .fillMaxWidth()
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)

    Surface(
        modifier = cardModifier,
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
        tonalElevation = 1.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold
        )
        if (trailing != null) trailing()
    }
}

@Composable
fun StatusPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelMedium,
            color = color,
            fontWeight = FontWeight.SemiBold
        )
    }
}

fun assistantStateLabel(state: AssistantState): Int = when (state) {
    AssistantState.IDLE -> R.string.state_idle
    AssistantState.LISTENING -> R.string.state_listening
    AssistantState.PROCESSING -> R.string.state_processing
    AssistantState.RESPONDING -> R.string.state_responding
    AssistantState.EXECUTING -> R.string.state_executing
    AssistantState.WAITING_CONFIRMATION -> R.string.state_waiting_confirmation
    AssistantState.ERROR -> R.string.state_error
    AssistantState.PAUSED -> R.string.state_paused
}

fun assistantStateColor(state: AssistantState): Color = when (state) {
    AssistantState.IDLE -> Color(0xFF8B8BFF)
    AssistantState.LISTENING -> Color(0xFF22C55E)
    AssistantState.PROCESSING, AssistantState.EXECUTING -> Color(0xFFF59E0B)
    AssistantState.RESPONDING -> Color(0xFF14B8A6)
    AssistantState.WAITING_CONFIRMATION -> Color(0xFFF97316)
    AssistantState.ERROR -> Color(0xFFEF4444)
    AssistantState.PAUSED -> Color(0xFF94A3B8)
}

@Composable
fun StateOrb(
    state: AssistantState,
    modifier: Modifier = Modifier,
    size: Dp = 148.dp,
    onClick: () -> Unit = {}
) {
    val accent = assistantStateColor(state)
    val animate = state == AssistantState.LISTENING || state == AssistantState.PROCESSING || state == AssistantState.EXECUTING || state == AssistantState.RESPONDING
    val transition = rememberInfiniteTransition(label = "orb")
    val scale by transition.animateFloat(
        initialValue = 0.88f,
        targetValue = if (animate) 1.18f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (animate) 950 else 1800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.07f))
        )
        Box(
            modifier = Modifier
                .size(size * 0.76f * scale)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.14f))
        )
        Box(
            modifier = Modifier
                .size(size * 0.56f)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(2.dp, accent, CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = when (state) {
                    AssistantState.LISTENING -> Icons.Filled.GraphicEq
                    AssistantState.PROCESSING, AssistantState.EXECUTING -> Icons.Filled.Autorenew
                    AssistantState.RESPONDING -> Icons.Filled.VolumeUp
                    AssistantState.WAITING_CONFIRMATION -> Icons.Filled.QuestionMark
                    AssistantState.ERROR -> Icons.Filled.ErrorOutline
                    AssistantState.PAUSED -> Icons.Filled.Pause
                    else -> Icons.Filled.Mic
                },
                contentDescription = stringResource(assistantStateLabel(state)),
                tint = accent,
                modifier = Modifier.size(36.dp)
            )
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    PhoneActionCard(modifier = modifier, contentPadding = PaddingValues(28.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.height(14.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun InfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.42f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = valueColor, modifier = Modifier.weight(0.58f), textAlign = TextAlign.End)
    }
}

@Composable
fun PermissionStatusRow(
    title: String,
    reason: String,
    granted: Boolean,
    onAction: () -> Unit,
    actionLabel: String = stringResource(R.string.open_app_settings),
    modifier: Modifier = Modifier
) {
    PhoneActionCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            StatusPill(
                text = stringResource(if (granted) R.string.granted else R.string.not_granted),
                color = if (granted) Color(0xFF22C55E) else Color(0xFFF59E0B)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!granted) {
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun GlobalConfirmationDialog(
    pending: ActionRequest?,
    onDecision: (Boolean) -> Unit
) {
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { onDecision(false) },
            title = { Text(stringResource(R.string.confirm_action_prompt)) },
            text = {
                Column {
                    Text(text = pending.type.name.replace('_', ' ').lowercase().replaceFirstChar { it.titlecase() }, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    pending.parameters.entries.forEach { (k, v) ->
                        Text("$k: $v", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            },
            confirmButton = {
                Button(onClick = { onDecision(true) }) {
                    Text(stringResource(R.string.confirm_execute))
                }
            },
            dismissButton = {
                TextButton(onClick = { onDecision(false) }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
fun ErrorBanner(message: String?, onDismiss: () -> Unit) {
    if (!message.isNullOrBlank()) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                Spacer(Modifier.width(10.dp))
                Text(message, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), color = MaterialTheme.colorScheme.onErrorContainer) }
            }
        }
    }
}
