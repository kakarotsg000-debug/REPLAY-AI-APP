package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.MemoryCategory
import com.example.data.MemoryEntry
import com.example.data.ProductivityKind
import com.example.ui.theme.DeepSpaceSurface
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.HudBorder
import com.example.ui.theme.HudElevatedSurface
import com.example.ui.theme.HudPanelSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.StateAmber
import com.example.ui.theme.StateCrimson
import com.example.ui.theme.StateEmerald
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.ReplayViewModel
import com.example.viewmodel.StreamState

@Composable
fun MemoryAndTasksScreen(
    viewModel: ReplayViewModel,
    onBriefingStarted: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val memoriesState by viewModel.memoriesState.collectAsStateWithLifecycle()
    val productivityState by viewModel.productivityState.collectAsStateWithLifecycle()
    val routinesState by viewModel.routinesState.collectAsStateWithLifecycle()
    val taskLogsState by viewModel.taskLogsState.collectAsStateWithLifecycle()

    var showAddMemoryDialog by remember { mutableStateOf(false) }
    var editingMemory by remember { mutableStateOf<MemoryEntry?>(null) }
    var showClearMemoriesConfirm by remember { mutableStateOf(false) }
    var showAddProductivityDialog by remember { mutableStateOf(false) }
    var showAddRoutineDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DeepSpaceSurface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .align(Alignment.Center)
        ) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = HudPanelSurface,
                contentColor = HoloCyan
            ) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Memories") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Tasks & Notes") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Routines") })
            }

            when (selectedTab) {
                0 -> {
                    val memories = (memoriesState as? StreamState.Ready)?.data.orEmpty()
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Personal Memory Vault", style = MaterialTheme.typography.titleLarge, color = HoloCyan)
                                if (memories.isNotEmpty()) {
                                    TextButton(onClick = { showClearMemoriesConfirm = true }) {
                                        Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear All Memories", tint = StateCrimson)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Clear All", color = StateCrimson)
                                    }
                                }
                            }
                        }
                        when (memoriesState) {
                            is StreamState.Loading -> item { CircularProgressIndicator(color = HoloCyan) }
                            is StreamState.Error -> item {
                                Text((memoriesState as StreamState.Error).message, color = StateCrimson)
                            }
                            is StreamState.Ready -> {
                                if (memories.isEmpty()) {
                                    item {
                                        EmptySectionCard(
                                            title = "No Personal Memories Saved",
                                            body = "REPLAY remembers only user-approved preferences, ongoing projects, and habits. Passwords and API keys are never stored here."
                                        )
                                    }
                                } else {
                                    items(memories, key = { it.id }) { mem ->
                                        Card(
                                            colors = CardDefaults.cardColors(containerColor = HudPanelSurface),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .border(1.dp, HudBorder, RoundedCornerShape(14.dp))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(14.dp),
                                                verticalAlignment = Alignment.Top
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(mem.categoryEnum().label.uppercase(), style = MaterialTheme.typography.labelSmall, color = HoloCyan)
                                                    Text(mem.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Text(mem.content, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                                                }
                                                IconButton(onClick = { editingMemory = mem }) {
                                                    Icon(Icons.Filled.Edit, contentDescription = "Edit Memory", tint = HoloCyan)
                                                }
                                                IconButton(onClick = { viewModel.deleteMemory(mem.id) }) {
                                                    Icon(Icons.Filled.Delete, contentDescription = "Delete Memory", tint = StateCrimson)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item { Spacer(modifier = Modifier.height(72.dp)) }
                    }
                }

                1 -> {
                    val items = (productivityState as? StreamState.Ready)?.data.orEmpty()
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Reminders, Notes & Schedule", style = MaterialTheme.typography.titleLarge, color = HoloCyan)
                                Button(
                                    onClick = {
                                        viewModel.runDailyBriefing()
                                        onBriefingStarted()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = ObsidianVoid)
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = "Briefing")
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Briefing")
                                }
                            }
                        }

                        if (items.isEmpty()) {
                            item {
                                EmptySectionCard(
                                    title = "No Active Tasks or Notes",
                                    body = "Ask REPLAY by voice to create reminders, voice notes, or daily schedules, or tap + below."
                                )
                            }
                        } else {
                            items(items, key = { it.id }) { prod ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = HudPanelSurface),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, HudBorder, RoundedCornerShape(14.dp))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = prod.completed,
                                            onCheckedChange = { checked ->
                                                viewModel.toggleProductivityCompleted(prod.id, checked)
                                            }
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${prod.kindEnum().label.uppercase()}${prod.dueLabel?.let { " • $it" } ?: ""}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (prod.completed) StateEmerald else HoloCyan
                                            )
                                            Text(prod.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                            if (prod.details.isNotBlank()) {
                                                Text(prod.details, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                                            }
                                        }
                                        IconButton(onClick = { viewModel.deleteProductivityItem(prod.id) }) {
                                            Icon(Icons.Filled.Delete, contentDescription = "Delete Item", tint = StateCrimson)
                                        }
                                    }
                                }
                            }
                        }
                        item { Spacer(modifier = Modifier.height(72.dp)) }
                    }
                }

                2 -> {
                    val routines = (routinesState as? StreamState.Ready)?.data.orEmpty()
                    val logs = (taskLogsState as? StreamState.Ready)?.data.orEmpty()
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item {
                            Text("Custom Automation Routines", style = MaterialTheme.typography.titleLarge, color = HoloCyan)
                        }
                        if (routines.isEmpty()) {
                            item {
                                EmptySectionCard(
                                    title = "No Automation Routines Yet",
                                    body = "Create custom trigger phrases like 'Morning Briefing' or 'Focus Mode' to chain multi-step device actions."
                                )
                            }
                        } else {
                            items(routines, key = { it.id }) { rt ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = HudPanelSurface),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, HudBorder, RoundedCornerShape(14.dp))
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("TRIGGER: \"${rt.triggerPhrase}\"", style = MaterialTheme.typography.labelMedium, color = HoloCyan)
                                                Text(rt.description, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                            }
                                            Switch(
                                                checked = rt.enabled,
                                                onCheckedChange = { viewModel.toggleRoutineEnabled(rt.id, it) }
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(onClick = {
                                                viewModel.runRoutineNow(rt)
                                                onBriefingStarted()
                                            }) {
                                                Icon(Icons.Filled.PlayArrow, contentDescription = "Run Routine", tint = StateEmerald)
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Run Now", color = StateEmerald)
                                            }
                                            TextButton(onClick = { viewModel.deleteRoutine(rt.id) }) {
                                                Text("Delete", color = StateCrimson)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text("Autonomous Task History", style = MaterialTheme.typography.titleLarge, color = HoloCyan)
                        }
                        if (logs.isEmpty()) {
                            item {
                                Text("No autonomous task logs recorded yet.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                            }
                        } else {
                            items(logs.take(20), key = { it.id }) { log ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = HudElevatedSurface),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, HudBorder, RoundedCornerShape(12.dp))
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(log.statusEnum().label.uppercase(), style = MaterialTheme.typography.labelSmall, color = StateAmber)
                                        Text(log.objective, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                        Text(log.stepsSummary, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                                    }
                                }
                            }
                        }
                        item { Spacer(modifier = Modifier.height(72.dp)) }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                when (selectedTab) {
                    0 -> showAddMemoryDialog = true
                    1 -> showAddProductivityDialog = true
                    else -> showAddRoutineDialog = true
                }
            },
            containerColor = HoloCyan,
            contentColor = ObsidianVoid,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .testTag("add_memory_task_fab")
        ) {
            Icon(Icons.Filled.Add, contentDescription = "Create New Entry")
        }
    }

    if (showAddMemoryDialog || editingMemory != null) {
        MemoryEditorDialog(
            initial = editingMemory,
            onDismiss = {
                showAddMemoryDialog = false
                editingMemory = null
            },
            onSave = { title, content, cat ->
                val target = editingMemory
                if (target == null) viewModel.addMemory(title, content, cat)
                else viewModel.updateMemory(target.id, title, content, cat)
                showAddMemoryDialog = false
                editingMemory = null
            }
        )
    }

    if (showClearMemoriesConfirm) {
        AlertDialog(
            onDismissRequest = { showClearMemoriesConfirm = false },
            title = { Text("Clear All Personal Memory?") },
            text = { Text("This permanently deletes all saved preferences, projects, and habits from Replay AI's memory vault.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllMemories()
                        showClearMemoriesConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StateCrimson)
                ) { Text("Clear All") }
            },
            dismissButton = {
                TextButton(onClick = { showClearMemoriesConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddProductivityDialog) {
        ProductivityEditorDialog(
            onDismiss = { showAddProductivityDialog = false },
            onSave = { kind, title, details, due ->
                viewModel.addProductivityItem(kind, title, details, due)
                showAddProductivityDialog = false
            }
        )
    }

    if (showAddRoutineDialog) {
        RoutineEditorDialog(
            onDismiss = { showAddRoutineDialog = false },
            onSave = { phrase, desc, actions ->
                viewModel.addRoutine(phrase, desc, actions)
                showAddRoutineDialog = false
            }
        )
    }
}

@Composable
private fun EmptySectionCard(title: String, body: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = HudPanelSurface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, HudBorder, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = HoloCyan)
            Spacer(modifier = Modifier.height(4.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
    }
}

@Composable
private fun MemoryEditorDialog(
    initial: MemoryEntry?,
    onDismiss: () -> Unit,
    onSave: (String, String, MemoryCategory) -> Unit
) {
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var content by remember { mutableStateOf(initial?.content.orEmpty()) }
    var category by remember { mutableStateOf(initial?.categoryEnum() ?: MemoryCategory.GENERAL) }
    var menuOpen by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Personal Memory" else "Edit Memory") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    OutlinedButton(onClick = { menuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Category: ${category.label}")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        MemoryCategory.entries.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat.label) },
                                onClick = { category = cat; menuOpen = false }
                            )
                        }
                    }
                }
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                OutlinedTextField(value = content, onValueChange = { content = it }, label = { Text("Details") }, minLines = 2)
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, content, category) },
                enabled = title.isNotBlank() && content.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ProductivityEditorDialog(
    onDismiss: () -> Unit,
    onSave: (ProductivityKind, String, String, String?) -> Unit
) {
    var kind by remember { mutableStateOf(ProductivityKind.REMINDER) }
    var title by remember { mutableStateOf("") }
    var details by remember { mutableStateOf("") }
    var due by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Reminder / Note / Task") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    OutlinedButton(onClick = { menuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Type: ${kind.label}")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        ProductivityKind.entries.forEach { k ->
                            DropdownMenuItem(text = { Text(k.label) }, onClick = { kind = k; menuOpen = false })
                        }
                    }
                }
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                OutlinedTextField(value = details, onValueChange = { details = it }, label = { Text("Details") })
                OutlinedTextField(value = due, onValueChange = { due = it }, label = { Text("Time / Label (optional)") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(kind, title, details, due.takeIf { it.isNotBlank() }) },
                enabled = title.isNotBlank()
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun RoutineEditorDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, List<String>) -> Unit
) {
    var phrase by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var includeTelemetry by remember { mutableStateOf(true) }
    var includeWeather by remember { mutableStateOf(true) }
    var includeNotifications by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Automation Routine") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = phrase, onValueChange = { phrase = it }, label = { Text("Voice Trigger Phrase") }, singleLine = true)
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = includeTelemetry, onCheckedChange = { includeTelemetry = it })
                    Text("Check Device Telemetry")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = includeWeather, onCheckedChange = { includeWeather = it })
                    Text("Fetch Live Weather")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = includeNotifications, onCheckedChange = { includeNotifications = it })
                    Text("Read Captured Notifications")
                }
            }
        },
        confirmButton = {
            val actions = buildList {
                if (includeTelemetry) add("DEVICE_INFO")
                if (includeWeather) add("WEATHER_SUMMARY")
                if (includeNotifications) add("READ_NOTIFICATIONS")
            }
            Button(
                onClick = { onSave(phrase, description, actions) },
                enabled = phrase.isNotBlank() && actions.isNotEmpty()
            ) { Text("Save Routine") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
