package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Launch
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.control.ReplayAccessibilityService
import com.example.control.ReplayNotificationListenerService
import com.example.ui.theme.DeepSpaceSurface
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.HudBorder
import com.example.ui.theme.HudElevatedSurface
import com.example.ui.theme.HudPanelSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.StateAmber
import com.example.ui.theme.StateEmerald
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.ReplayViewModel
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ControlAndIntelScreen(
    viewModel: ReplayViewModel,
    onJumpToCore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val notifications by viewModel.capturedNotifications.collectAsStateWithLifecycle()
    val notifConnected by viewModel.notificationBridgeConnected.collectAsStateWithLifecycle()
    val accessibilityConnected by ReplayAccessibilityService.isConnected.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var appSearch by remember { mutableStateOf("") }
    var quickToolInput by remember { mutableStateOf("") }

    val filteredApps = remember(installedApps, appSearch) {
        if (appSearch.isBlank()) installedApps.take(16)
        else installedApps.filter { it.appName.contains(appSearch, ignoreCase = true) }.take(20)
    }

    val settingsTargets = remember {
        listOf("Wi-Fi", "Bluetooth", "Display", "Sound", "Battery", "Location", "Accessibility", "App Info")
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(DeepSpaceSurface),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1. Device Telemetry Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = HudPanelSurface),
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .border(1.dp, HudBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("SYSTEM TELEMETRY", style = MaterialTheme.typography.labelMedium, color = HoloCyan)
                        IconButton(onClick = { viewModel.refreshTelemetryAndApps() }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Refresh Telemetry", tint = HoloCyan)
                        }
                    }
                    Text("${telemetry.deviceModel} • ${telemetry.androidVersion}", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Battery: ${telemetry.batteryPercent}% ${if (telemetry.isCharging) "(Charging)" else ""} • Network: ${telemetry.networkTransport}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Text(
                        text = "Storage: ${String.format(Locale.US, "%.1f", telemetry.availableStorageGb)} / ${String.format(Locale.US, "%.1f", telemetry.totalStorageGb)} GB free • RAM: ${telemetry.availableRamMb} / ${telemetry.totalRamMb} MB",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Text(telemetry.dateTimeFormatted, style = MaterialTheme.typography.labelSmall, color = HoloCyan)
                }
            }
        }

        // 2. Quick Settings Panels
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = HudPanelSurface),
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .border(1.dp, HudBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = HoloCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("PHONE SETTINGS NAVIGATION", style = MaterialTheme.typography.labelMedium, color = HoloCyan)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        settingsTargets.forEach { target ->
                            AssistChip(
                                onClick = { viewModel.openAndroidSettings(target) },
                                label = { Text(target) },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = HudElevatedSurface,
                                    labelColor = TextPrimary
                                )
                            )
                        }
                    }
                }
            }
        }

        // 3. AI Utility Toolbox (Calculator, Translator, Tutor, Clipboard)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = HudPanelSurface),
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .border(1.dp, HudBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("INTELLIGENT UTILITIES", style = MaterialTheme.typography.labelMedium, color = HoloCyan)
                    OutlinedTextField(
                        value = quickToolInput,
                        onValueChange = { quickToolInput = it },
                        label = { Text("Expression, phrase to translate, or topic to study") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssistChip(
                            onClick = {
                                val expr = quickToolInput.ifBlank { "128 * 42 / 3" }
                                viewModel.submitUserCommand("Calculate $expr", speakReply = true)
                                onJumpToCore()
                            },
                            label = { Text("AI Calculator") },
                            leadingIcon = { Icon(Icons.Filled.Calculate, contentDescription = null, tint = HoloCyan) }
                        )
                        AssistChip(
                            onClick = {
                                val text = quickToolInput.ifBlank { "Good morning, how are you?" }
                                viewModel.submitUserCommand("Translate to Hindi and Hinglish: $text", speakReply = true)
                                onJumpToCore()
                            },
                            label = { Text("AI Translator") },
                            leadingIcon = { Icon(Icons.Filled.Translate, contentDescription = null, tint = HoloCyan) }
                        )
                        AssistChip(
                            onClick = {
                                val topic = quickToolInput.ifBlank { "Quantum computing basics" }
                                viewModel.submitUserCommand("Act as an AI Tutor and explain: $topic", speakReply = true)
                                onJumpToCore()
                            },
                            label = { Text("AI Tutor") },
                            leadingIcon = { Icon(Icons.Filled.School, contentDescription = null, tint = HoloCyan) }
                        )
                        AssistChip(
                            onClick = {
                                viewModel.submitUserCommand("Read my clipboard and summarize or act on it.", speakReply = true)
                                onJumpToCore()
                            },
                            label = { Text("Clipboard Assist") },
                            leadingIcon = { Icon(Icons.Filled.ContentPaste, contentDescription = null, tint = HoloCyan) }
                        )
                    }
                }
            }
        }

        // 4. Notification Bridge & Accessibility Integration
        item {
            val hasNotifPerm = notifConnected || ReplayNotificationListenerService.isPermissionGranted(context)
            val hasAccessPerm = accessibilityConnected || ReplayAccessibilityService.isServiceEnabled(context)

            Card(
                colors = CardDefaults.cardColors(containerColor = HudPanelSurface),
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .border(1.dp, HudBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.NotificationsActive, contentDescription = "Notifications", tint = HoloCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("NOTIFICATION BRIDGE", style = MaterialTheme.typography.labelMedium, color = HoloCyan)
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = if (hasNotifPerm) "AUTHORIZED" else "NOT ENABLED",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hasNotifPerm) StateEmerald else StateAmber
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Announce incoming notifications", style = MaterialTheme.typography.bodyMedium, color = TextPrimary, modifier = Modifier.weight(1f))
                        Switch(
                            checked = settings.announceNotifications,
                            onCheckedChange = { enabled ->
                                viewModel.updateSettings { it.copy(announceNotifications = enabled) }
                            }
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.openAndroidSettings("notification") }) {
                            Text(if (hasNotifPerm) "Manage Access" else "Grant Access")
                        }
                        Button(
                            onClick = {
                                viewModel.summarizeNotificationsWithAi()
                                onJumpToCore()
                            },
                            enabled = notifications.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = ObsidianVoid)
                        ) {
                            Text("Summarize (${notifications.size})")
                        }
                        if (notifications.isNotEmpty()) {
                            TextButton(onClick = { viewModel.clearNotifications() }) {
                                Text("Clear")
                            }
                        }
                    }

                    notifications.take(3).forEach { n ->
                        Text("• ${n.appName}: ${n.title} — ${n.text}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.AccessibilityNew, contentDescription = "Accessibility", tint = HoloCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("ACCESSIBILITY ACTIONS", style = MaterialTheme.typography.labelMedium, color = HoloCyan)
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = if (hasAccessPerm) "ACTIVE" else "INACTIVE",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hasAccessPerm) StateEmerald else StateAmber
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { viewModel.openAndroidSettings("accessibility") }) {
                            Text(if (hasAccessPerm) "Accessibility Settings" else "Enable Service")
                        }
                        listOf("HOME", "BACK", "RECENTS", "NOTIFICATIONS").forEach { action ->
                            AssistChip(
                                onClick = {
                                    viewModel.submitUserCommand("Execute accessibility action $action", speakReply = false)
                                },
                                label = { Text(action) }
                            )
                        }
                    }
                }
            }
        }

        // 5. Installed App Launcher
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = HudPanelSurface),
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .border(1.dp, HudBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Apps, contentDescription = "Installed Apps", tint = HoloCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("INSTALLED APPS (${installedApps.size})", style = MaterialTheme.typography.labelMedium, color = HoloCyan)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = appSearch,
                        onValueChange = { appSearch = it },
                        label = { Text("Search installed applications") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        items(filteredApps, key = { it.packageName }) { app ->
            Card(
                colors = CardDefaults.cardColors(containerColor = HudElevatedSurface),
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .border(1.dp, HudBorder, RoundedCornerShape(12.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(app.appName, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                    IconButton(onClick = { viewModel.launchInstalledApp(app.packageName) }) {
                        Icon(Icons.Filled.Launch, contentDescription = "Launch ${app.appName}", tint = HoloCyan)
                    }
                }
            }
        }
    }
}
