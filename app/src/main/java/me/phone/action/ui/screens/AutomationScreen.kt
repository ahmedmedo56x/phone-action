package me.phone.action.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import me.phone.action.data.model.Routine
import me.phone.action.ui.MainViewModel
import me.phone.action.ui.components.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutomationScreen(
    vm: MainViewModel,
    onBack: (() -> Unit)? = null
) {
    val routines by vm.routines.collectAsState()
    val history by vm.history.collectAsState()

    var editingRoutine by remember { mutableStateOf<Routine?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<Routine?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.automation_title)) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    }
                },
                actions = {
                    IconButton(onClick = {
                        editingRoutine = null
                        showEditor = true
                    }) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.new_routine))
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editingRoutine = null
                    showEditor = true
                },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.new_routine)) }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp)
        ) {
            item {
                Text(
                    "Routines run fixed, predictable command sequences. Sensitive actions still ask for confirmation unless disabled in Settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (routines.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Filled.Autorenew,
                        title = stringResource(R.string.no_routines),
                        subtitle = stringResource(R.string.no_routines_body)
                    )
                }
            } else {
                item { SectionHeader(stringResource(R.string.routines)) }
                items(routines, key = { it.id }) { routine ->
                    PhoneActionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(routine.name, style = MaterialTheme.typography.titleMedium)
                                if (routine.description.isNotBlank()) {
                                    Text(routine.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Switch(
                                checked = routine.enabled,
                                onCheckedChange = { enabled -> vm.saveRoutine(routine.copy(enabled = enabled)) }
                            )
                        }

                        Spacer(Modifier.height(6.dp))
                        if (routine.phrase.isNotBlank()) {
                            Text(
                                "${stringResource(R.string.routine_phrase)}: \"${routine.phrase}\"",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        routine.commands.forEachIndexed { i, cmd ->
                            Text("${i + 1}. $cmd", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp))
                        }

                        if (routine.lastRunStatus != null) {
                            Spacer(Modifier.height(6.dp))
                            StatusPill(
                                text = "${stringResource(R.string.routine_history)}: ${routine.lastRunStatus}",
                                color = if (routine.lastRunStatus == "SUCCESS") Color(0xFF22C55E) else Color(0xFFEF4444)
                            )
                        }

                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { vm.runRoutine(routine.id) }, enabled = routine.enabled && routine.commands.isNotEmpty()) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.run_routine))
                            }
                            OutlinedButton(onClick = {
                                editingRoutine = routine
                                showEditor = true
                            }) { Text(stringResource(R.string.edit_routine)) }
                            TextButton(onClick = { deleteTarget = routine }) {
                                Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            val routineHistory = history.filter { it.isRoutine || it.type == "routine" }.take(10)
            if (routineHistory.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.routine_history)) }
                items(routineHistory, key = { it.id }) { h ->
                    PhoneActionCard(contentPadding = PaddingValues(14.dp)) {
                        Text(h.title, style = MaterialTheme.typography.titleSmall)
                        Text(h.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    if (showEditor) {
        RoutineEditorDialog(
            initial = editingRoutine,
            onDismiss = { showEditor = false },
            onSave = { r ->
                vm.saveRoutine(r)
                showEditor = false
            }
        )
    }

    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.delete) + ": ${deleteTarget!!.name}") },
            confirmButton = {
                Button(onClick = {
                    vm.deleteRoutine(deleteTarget!!.id)
                    deleteTarget = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun RoutineEditorDialog(
    initial: Routine?,
    onDismiss: () -> Unit,
    onSave: (Routine) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var description by remember { mutableStateOf(initial?.description ?: "") }
    var phrase by remember { mutableStateOf(initial?.phrase ?: "") }
    var commandsText by remember { mutableStateOf(initial?.commands?.joinToString("\n") ?: "") }
    var enabled by remember { mutableStateOf(initial?.enabled ?: true) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.new_routine else R.string.edit_routine)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.routine_name)) },
                    singleLine = true
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(stringResource(R.string.routine_description)) },
                    singleLine = true
                )
                OutlinedTextField(
                    value = phrase,
                    onValueChange = { phrase = it },
                    label = { Text(stringResource(R.string.routine_phrase)) },
                    singleLine = true
                )
                OutlinedTextField(
                    value = commandsText,
                    onValueChange = { commandsText = it },
                    label = { Text(stringResource(R.string.routine_commands)) },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(12.dp)
                )
                Text(
                    "Example commands: \"volume up\", \"open Wi-Fi settings\", \"search for news\".",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.routine_enabled), modifier = Modifier.weight(1f))
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val cmds = commandsText.lines().map { it.trim() }.filter { it.isNotBlank() }
                when {
                    name.isBlank() -> error = "Routine name is required."
                    cmds.isEmpty() -> error = "Add at least one command line."
                    else -> onSave(
                        Routine(
                            id = initial?.id ?: 0L,
                            name = name.trim(),
                            description = description.trim(),
                            phrase = phrase.trim(),
                            commands = cmds,
                            enabled = enabled,
                            activationMethod = "voice_or_text",
                            createdAt = initial?.createdAt ?: System.currentTimeMillis(),
                            lastRunAt = initial?.lastRunAt,
                            lastRunStatus = initial?.lastRunStatus
                        )
                    )
                }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}
