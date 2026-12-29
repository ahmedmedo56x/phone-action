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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.phone.action.R
import me.phone.action.data.model.ActionStatus
import me.phone.action.data.model.TaskState
import me.phone.action.ui.MainViewModel
import me.phone.action.ui.components.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionsScreen(
    vm: MainViewModel,
    onBack: (() -> Unit)? = null
) {
    val task by vm.currentTask.collectAsState()
    val pending by vm.pendingConfirmation.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.actions_title)) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { vm.refreshPermissions() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.refresh))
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
            // Pending confirmation inline
            if (pending != null) {
                PhoneActionCard(containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.QuestionAnswer, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.confirmation_requests), style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.confirm_action_prompt), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(4.dp))
                    Text("${pending!!.type.name}: ${pending!!.parameters.entries.joinToString { "${it.key}=${it.value}" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.confirmPending(true) }) { Text(stringResource(R.string.confirm_execute)) }
                        OutlinedButton(onClick = { vm.confirmPending(false) }) { Text(stringResource(R.string.cancel)) }
                    }
                }
            }

            val currentTask = task
            if (currentTask == null) {
                EmptyState(
                    icon = Icons.Filled.TaskAlt,
                    title = stringResource(R.string.no_active_task),
                    subtitle = stringResource(R.string.no_active_task_body)
                )
            } else {
                PhoneActionCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.current_task), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        StatusPill(
                            text = currentTask.state.name,
                            color = when (currentTask.state) {
                                TaskState.SUCCEEDED -> Color(0xFF22C55E)
                                TaskState.FAILED, TaskState.CANCELLED -> Color(0xFFEF4444)
                                TaskState.RUNNING -> Color(0xFFF59E0B)
                                TaskState.WAITING_CONFIRMATION -> Color(0xFFF97316)
                                else -> MaterialTheme.colorScheme.primary
                            }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(currentTask.title, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(4.dp))
                    Text(currentTask.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    val completed = currentTask.completedCount
                    val pendingCount = currentTask.pendingCount
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill(stringResource(R.string.completed_steps) + ": $completed", Color(0xFF22C55E))
                        StatusPill(stringResource(R.string.pending_steps) + ": $pendingCount", MaterialTheme.colorScheme.primary)
                    }
                }

                // Current operation
                val runningStep = currentTask.steps.firstOrNull { it.status == ActionStatus.RUNNING }
                val currentIndex = currentTask.currentStepIndex
                if (runningStep != null || (currentIndex in currentTask.steps.indices && currentTask.state == TaskState.WAITING_CONFIRMATION)) {
                    val displayIndex = runningStep?.index ?: currentIndex
                    val req = currentTask.steps.getOrNull(displayIndex)?.request
                    if (req != null) {
                        Text(stringResource(R.string.current_operation), style = MaterialTheme.typography.titleMedium)
                        PhoneActionCard {
                            Text("${req.type.name.replace('_', ' ')} — step ${displayIndex + 1}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }

                // Planned steps
                Text(stringResource(R.string.planned_steps), style = MaterialTheme.typography.titleMedium)
                currentTask.steps.forEach { step ->
                    PhoneActionCard(contentPadding = PaddingValues(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            when (step.status) {
                                ActionStatus.SUCCEEDED -> Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Color(0xFF22C55E))
                                ActionStatus.FAILED -> Icon(Icons.Filled.Error, contentDescription = null, tint = Color(0xFFEF4444))
                                ActionStatus.RUNNING -> CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                ActionStatus.WAITING_CONFIRMATION -> Icon(Icons.Filled.QuestionMark, contentDescription = null, tint = Color(0xFFF59E0B))
                                ActionStatus.CANCELLED -> Icon(Icons.Filled.Cancel, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                ActionStatus.SKIPPED -> Icon(Icons.Filled.RemoveCircleOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                else -> Icon(Icons.Filled.RadioButtonUnchecked, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${step.index + 1}. ${step.request.type.name.replace('_', ' ')}",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                val detail = step.detail ?: step.request.parameters.entries.joinToString { "${it.key}=${it.value}" }
                                if (detail.isNotBlank()) {
                                    Text(detail, style = MaterialTheme.typography.bodySmall, color = if (step.status == ActionStatus.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                // Execution result / failure
                if (currentTask.state == TaskState.FAILED || currentTask.errorMessage != null) {
                    PhoneActionCard(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)) {
                        Text(stringResource(R.string.failure_explanation), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(4.dp))
                        Text(currentTask.errorMessage ?: "", style = MaterialTheme.typography.bodySmall)
                    }
                } else if (currentTask.state == TaskState.SUCCEEDED) {
                    PhoneActionCard(containerColor = Color(0xFF22C55E).copy(alpha = 0.12f)) {
                        Text(stringResource(R.string.execution_result), style = MaterialTheme.typography.titleSmall, color = Color(0xFF16A34A))
                        Text(currentTask.resultSummary ?: "", style = MaterialTheme.typography.bodyMedium)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    if (currentTask.state == TaskState.FAILED || currentTask.state == TaskState.CANCELLED) {
                        Button(onClick = { vm.retryLast() }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.retry_action))
                        }
                    }
                    OutlinedButton(
                        onClick = { vm.cancelRequest() },
                        enabled = currentTask.state == TaskState.RUNNING || currentTask.state == TaskState.WAITING_CONFIRMATION || currentTask.state == TaskState.PLANNING,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.cancel_operation))
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
