package me.phone.action.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.phone.action.R
import me.phone.action.data.model.HistoryFilter
import me.phone.action.ui.MainViewModel
import me.phone.action.ui.components.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    vm: MainViewModel,
    onBack: (() -> Unit)? = null
) {
    val items by vm.history.collectAsState()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(HistoryFilter.ALL) }
    var expandedId by remember { mutableStateOf<Long?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    val filtered = items.filter { item ->
        val matchesFilter = when (filter) {
            HistoryFilter.ALL -> true
            HistoryFilter.SUCCESS -> item.status == "success"
            HistoryFilter.FAILED -> item.status == "failed"
            HistoryFilter.CONVERSATIONS -> item.type == "conversation"
            HistoryFilter.COMMANDS -> item.type == "command"
            HistoryFilter.TASKS -> item.type == "task" || item.type == "routine"
        }
        val matchesQuery = query.isBlank() || item.title.contains(query, ignoreCase = true) || item.detail.contains(query, ignoreCase = true)
        matchesFilter && matchesQuery
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.history_title)) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { confirmClear = true }, enabled = items.isNotEmpty()) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = stringResource(R.string.clear_history))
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
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.search_history)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth()
            )

            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val filterChips = listOf(
                    HistoryFilter.ALL to stringResource(R.string.filter_all),
                    HistoryFilter.SUCCESS to stringResource(R.string.filter_success),
                    HistoryFilter.FAILED to stringResource(R.string.filter_failed),
                    HistoryFilter.CONVERSATIONS to stringResource(R.string.filter_conversations),
                    HistoryFilter.COMMANDS to stringResource(R.string.filter_commands),
                    HistoryFilter.TASKS to stringResource(R.string.filter_tasks)
                )
                filterChips.forEach { (f, label) ->
                    FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(label) })
                }
            }

            if (filtered.isEmpty()) {
                Spacer(Modifier.height(24.dp))
                EmptyState(
                    icon = Icons.Filled.History,
                    title = stringResource(R.string.history_empty),
                    subtitle = stringResource(R.string.history_empty_body)
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(filtered, key = { it.id }) { item ->
                        PhoneActionCard(
                            onClick = { expandedId = if (expandedId == item.id) null else item.id },
                            contentPadding = PaddingValues(16.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    when (item.status) {
                                        "success" -> Icons.Filled.CheckCircle
                                        "failed" -> Icons.Filled.Cancel
                                        else -> Icons.Filled.ChatBubbleOutline
                                    },
                                    contentDescription = null,
                                    tint = when (item.status) {
                                        "success" -> Color(0xFF22C55E)
                                        "failed" -> Color(0xFFEF4444)
                                        else -> MaterialTheme.colorScheme.primary
                                    }
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = if (expandedId == item.id) 3 else 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        android.text.format.DateFormat.getMediumDateFormat(androidx.compose.ui.platform.LocalContext.current).format(java.util.Date(item.timestamp)) +
                                            "  " + android.text.format.DateFormat.getTimeFormat(androidx.compose.ui.platform.LocalContext.current).format(java.util.Date(item.timestamp)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { vm.deleteHistoryItem(item.id) }) {
                                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.delete), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                }
                            }
                            if (expandedId == item.id || item.status == "failed") {
                                Spacer(Modifier.height(10.dp))
                                Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.clear_history)) },
            confirmButton = {
                Button(onClick = { vm.clearHistory(); confirmClear = false }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}
