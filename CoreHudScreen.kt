package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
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
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ConversationMessage
import com.example.data.CoreVisualState
import com.example.data.MessageSender
import com.example.data.PlannedStep
import com.example.data.StepExecutionStatus
import com.example.ui.components.JarvisCoreVisualizer
import com.example.ui.theme.DeepSpaceSurface
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.HudBorder
import com.example.ui.theme.HudElevatedSurface
import com.example.ui.theme.HudPanelSurface
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.StateAmber
import com.example.ui.theme.StateCrimson
import com.example.ui.theme.StateEmerald
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.ReplayViewModel
import com.example.viewmodel.StreamState

@Composable
fun CoreHudScreen(
    viewModel: ReplayViewModel,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val coreState by viewModel.coreState.collectAsStateWithLifecycle()
    val amplitude by viewModel.audioAmplitude.collectAsStateWithLifecycle()
    val isListening by viewModel.isListening.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val streamingReply by viewModel.streamingReply.collectAsStateWithLifecycle()
    val activeSteps by viewModel.activeSteps.collectAsStateWithLifecycle()
    val pendingConfirmation by viewModel.pendingConfirmation.collectAsStateWithLifecycle()
    val memorySuggestion by viewModel.memorySuggestion.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val errorNotice by viewModel.errorNotice.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val wakeWordRunning by viewModel.wakeWordRunning.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()

    var inputText by remember { mutableStateOf("") }
    var micPermissionError by remember { mutableStateOf<String?>(null) }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            micPermissionError = null
            viewModel.startVoiceListening()
        } else {
            micPermissionError = "Microphone permission is required for voice commands."
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let {
            val prompt = inputText.trim()
            inputText = ""
            viewModel.analyzeImageUri(it, prompt)
        }
    }

    val cameraPreviewLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        bitmap?.let {
            val prompt = inputText.trim()
            inputText = ""
            viewModel.analyzeBitmap(it, prompt)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraPreviewLauncher.launch(null)
        } else {
            micPermissionError = "Camera permission is required for visual camera analysis."
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            val prompt = inputText.trim()
            inputText = ""
            viewModel.analyzeDocumentUri(it, prompt)
        }
    }

    val messages = (messagesState as? StreamState.Ready)?.data.orEmpty()
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, streamingReply) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val quickPrompts = remember {
        listOf(
            "Daily briefing",
            "Organize my day",
            "Battery & storage status",
            "Weather update",
            "Open YouTube",
            "Remind me to call team at 5 PM"
        )
    }

    fun triggerVoiceInput() {
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else if (isListening) {
            viewModel.stopVoiceListening()
        } else {
            viewModel.startVoiceListening()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(ObsidianVoid, DeepSpaceSurface, ObsidianVoid))
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .align(Alignment.Center)
        ) {
            // TOP TELEMETRY BAR
            TopHudBar(
                isOnline = telemetry.isOnline,
                networkLabel = telemetry.networkTransport,
                batteryPercent = telemetry.batteryPercent,
                isCharging = telemetry.isCharging,
                aiProviderLabel = settings.aiProviderMode.name.take(6),
                wakeWordActive = wakeWordRunning,
                isMicLive = isListening || wakeWordRunning
            )

            // CENTER CORE & LIVE AGENT FEED
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        JarvisCoreVisualizer(
                            state = coreState,
                            amplitude = amplitude,
                            onCoreTap = {
                                if (isSpeaking) viewModel.interruptAssistant()
                                else triggerVoiceInput()
                            }
                        )

                        if (partialTranscript.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                color = StateEmerald.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.border(1.dp, StateEmerald.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            ) {
                                Text(
                                    text = "\"$partialTranscript\"",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = StateEmerald,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                // Quick Commands Row
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(quickPrompts) { prompt ->
                            AssistChip(
                                onClick = {
                                    if (prompt == "Daily briefing") viewModel.runDailyBriefing()
                                    else viewModel.submitUserCommand(prompt, speakReply = true)
                                },
                                label = { Text(prompt, style = MaterialTheme.typography.bodyMedium) },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = HudPanelSurface,
                                    labelColor = HoloCyan
                                ),
                                border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = HudBorder)
                            )
                        }
                    }
                }

                // Error / Status Banners
                if (errorNotice != null || micPermissionError != null) {
                    item {
                        val err = errorNotice ?: micPermissionError.orEmpty()
                        Card(
                            colors = CardDefaults.cardColors(containerColor = StateCrimson.copy(alpha = 0.15f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, StateCrimson.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.ErrorOutline, contentDescription = "Error", tint = StateCrimson)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(err, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, modifier = Modifier.weight(1f))
                                IconButton(onClick = {
                                    micPermissionError = null
                                    viewModel.clearNotices()
                                }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = TextSecondary)
                                }
                            }
                        }
                    }
                }

                if (statusBanner != null) {
                    item {
                        Surface(
                            color = HudElevatedSurface,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, HoloCyan.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = statusBanner.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = HoloCyan,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { viewModel.clearNotices() }) {
                                    Text("OK", color = HoloCyan)
                                }
                            }
                        }
                    }
                }

                // Pending Sensitive Action Confirmation Card
                pendingConfirmation?.let { pending ->
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = StateAmber.copy(alpha = 0.14f)),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, StateAmber, RoundedCornerShape(16.dp))
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.VerifiedUser, contentDescription = "Confirmation Required", tint = StateAmber)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "CONFIRMATION REQUIRED",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = StateAmber
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(pending.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text(pending.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = { viewModel.resolvePendingConfirmation(true) },
                                        colors = ButtonDefaults.buttonColors(containerColor = StateEmerald, contentColor = ObsidianVoid),
                                        modifier = Modifier.testTag("confirm_sensitive_action_button")
                                    ) {
                                        Text("Approve & Open")
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.resolvePendingConfirmation(false) },
                                        modifier = Modifier.testTag("deny_sensitive_action_button")
                                    ) {
                                        Text("Cancel", color = TextPrimary)
                                    }
                                }
                            }
                        }
                    }
                }

                // Memory Approval Banner
                memorySuggestion?.let { suggestion ->
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = HudElevatedSurface),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, HoloCyan.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Memory, contentDescription = "Memory Suggestion", tint = HoloCyan)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("REMEMBER THIS?", style = MaterialTheme.typography.labelMedium, color = HoloCyan)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("${suggestion.title}: ${suggestion.content}", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { viewModel.approveMemorySuggestion() },
                                        colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = ObsidianVoid)
                                    ) {
                                        Text("Save Memory")
                                    }
                                    TextButton(onClick = { viewModel.dismissMemorySuggestion() }) {
                                        Text("Dismiss", color = TextSecondary)
                                    }
                                }
                            }
                        }
                    }
                }

                // Active Autonomous Plan Execution Tracker
                if (activeSteps.isNotEmpty()) {
                    item {
                        AgentPlanCard(steps = activeSteps)
                    }
                }

                // Live Streaming Output Preview
                if (streamingReply.isNotBlank() && coreState == CoreVisualState.THINKING) {
                    item {
                        MessageBubble(
                            message = ConversationMessage(
                                sender = MessageSender.REPLAY.name,
                                text = streamingReply,
                                intentCategory = "CONVERSATION"
                            )
                        )
                    }
                }

                // Conversation History Stream
                if (messages.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = HudPanelSurface.copy(alpha = 0.7f)),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, HudBorder, RoundedCornerShape(16.dp))
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = "REPLAY Core Ready",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = HoloCyan
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Tap the glowing core or microphone to speak in English, Hindi, or Hinglish — or type any question, phone command, or multi-step task below.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                } else {
                    items(messages.takeLast(30), key = { it.id.ifBlank { "${it.sender}_${it.text.hashCode()}" } }) { msg ->
                        MessageBubble(message = msg)
                    }
                }
            }

            // BOTTOM COMMAND DOCK
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .background(HudPanelSurface.copy(alpha = 0.94f))
                    .border(1.dp, HudBorder)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                // Multimodal & Voice Mode Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Filled.Image, contentDescription = "Analyze Image", tint = HoloCyan)
                        }
                        IconButton(
                            onClick = {
                                val camGranted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                                if (camGranted) cameraPreviewLauncher.launch(null)
                                else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = "Camera Visual Assistance", tint = HoloCyan)
                        }
                        IconButton(
                            onClick = {
                                documentPickerLauncher.launch(arrayOf("text/*", "application/json"))
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Filled.AttachFile, contentDescription = "Analyze Document", tint = HoloCyan)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        AnimatedVisibility(visible = isSpeaking) {
                            AssistChip(
                                onClick = { viewModel.interruptAssistant() },
                                label = { Text("Interrupt", style = MaterialTheme.typography.labelMedium) },
                                leadingIcon = {
                                    Icon(Icons.Filled.VolumeOff, contentDescription = "Interrupt Speech", tint = StateCrimson)
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = StateCrimson.copy(alpha = 0.16f),
                                    labelColor = StateCrimson
                                )
                            )
                        }
                        // Voice Activation / Continuous Toggle Button
                        IconButton(
                            onClick = {
                                viewModel.updateSettings {
                                    it.copy(continuousConversation = !it.continuousConversation)
                                }
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("voice_activation_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.GraphicEq,
                                contentDescription = "Toggle Continuous Conversation",
                                tint = if (settings.continuousConversation) StateEmerald else TextSecondary
                            )
                        }
                        // Settings Button
                        IconButton(
                            onClick = onNavigateToSettings,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("hud_settings_button")
                        ) {
                            Icon(Icons.Filled.Settings, contentDescription = "Voice and API Settings", tint = HoloCyan)
                        }
                    }
                }

                // Input + Microphone Dock
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Microphone Button (supports Push-to-Talk or Tap-to-Listen)
                    val micModifier = if (settings.pushToTalkMode) {
                        Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(if (isListening) StateEmerald else ElectricBlue)
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onPress = {
                                        triggerVoiceInput()
                                        tryAwaitRelease()
                                        if (isListening) viewModel.stopVoiceListening()
                                    }
                                )
                            }
                    } else {
                        Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(if (isListening) StateEmerald else ElectricBlue)
                    }

                    Box(
                        modifier = micModifier.testTag("mic_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (settings.pushToTalkMode) {
                            Icon(
                                imageVector = if (isListening) Icons.Filled.Stop else Icons.Filled.Mic,
                                contentDescription = "Hold to Speak",
                                tint = ObsidianVoid
                            )
                        } else {
                            IconButton(onClick = { triggerVoiceInput() }) {
                                Icon(
                                    imageVector = if (isListening) Icons.Filled.Stop else Icons.Filled.Mic,
                                    contentDescription = if (isListening) "Stop Listening" else "Start Voice Input",
                                    tint = ObsidianVoid
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text(
                                text = if (settings.pushToTalkMode) "Hold mic or command REPLAY..." else "Command REPLAY (EN / HI / Hinglish)...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (inputText.isNotBlank()) {
                                    val cmd = inputText
                                    inputText = ""
                                    viewModel.submitUserCommand(cmd, speakReply = true)
                                }
                            }
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = HoloCyan,
                            unfocusedBorderColor = HudBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = HoloCyan
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("command_text_input")
                    )

                    IconButton(
                        onClick = {
                            if (inputText.isNotBlank()) {
                                val cmd = inputText
                                inputText = ""
                                viewModel.submitUserCommand(cmd, speakReply = true)
                            }
                        },
                        enabled = inputText.isNotBlank(),
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (inputText.isNotBlank()) HoloCyan else HudElevatedSurface)
                            .testTag("send_command_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send Command",
                            tint = if (inputText.isNotBlank()) ObsidianVoid else TextMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopHudBar(
    isOnline: Boolean,
    networkLabel: String,
    batteryPercent: Int,
    isCharging: Boolean,
    aiProviderLabel: String,
    wakeWordActive: Boolean,
    isMicLive: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(HudPanelSurface.copy(alpha = 0.85f))
            .border(1.dp, HudBorder)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Text(
                text = "REPLAY AI",
                style = MaterialTheme.typography.titleLarge,
                color = HoloCyan
            )
            Text(
                text = if (wakeWordActive) "WAKE: HEY REPLAY ON" else "CORE: $aiProviderLabel",
                style = MaterialTheme.typography.labelSmall,
                color = if (wakeWordActive) StateEmerald else TextSecondary
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isMicLive) {
                Surface(
                    color = StateEmerald.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.border(1.dp, StateEmerald, RoundedCornerShape(50))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Mic, contentDescription = "Microphone Active", tint = StateEmerald, modifier = Modifier.size(13.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("MIC", style = MaterialTheme.typography.labelSmall, color = StateEmerald)
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isOnline) Icons.Filled.Wifi else Icons.Filled.WifiOff,
                    contentDescription = "Network Status",
                    tint = if (isOnline) StateEmerald else StateCrimson,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isOnline) networkLabel else "Offline",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isOnline) TextPrimary else StateCrimson
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isCharging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryFull,
                    contentDescription = "Battery Level",
                    tint = if (batteryPercent > 20) HoloCyan else StateAmber,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = "$batteryPercent%",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary
                )
            }
        }
    }
}

@Composable
private fun AgentPlanCard(steps: List<PlannedStep>) {
    Card(
        colors = CardDefaults.cardColors(containerColor = HudElevatedSurface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, HoloCyan.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "AUTONOMOUS EXECUTION PLAN",
                style = MaterialTheme.typography.labelMedium,
                color = HoloCyan
            )
            steps.forEachIndexed { idx, step ->
                val color = when (step.status) {
                    StepExecutionStatus.SUCCEEDED -> StateEmerald
                    StepExecutionStatus.FAILED -> StateCrimson
                    StepExecutionStatus.RUNNING, StepExecutionStatus.AWAITING_CONFIRMATION -> StateAmber
                    else -> TextSecondary
                }
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = if (step.status == StepExecutionStatus.FAILED) Icons.Filled.ErrorOutline else Icons.Filled.CheckCircle,
                        contentDescription = step.status.name,
                        tint = color,
                        modifier = Modifier
                            .size(16.dp)
                            .padding(top = 2.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "${idx + 1}. ${step.title} [${step.status.name}]",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                        if (step.resultDetail.isNotBlank()) {
                            Text(
                                text = step.resultDetail,
                                style = MaterialTheme.typography.labelSmall,
                                color = color
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ConversationMessage) {
    val isUser = message.senderEnum() == MessageSender.USER
    val bgColor = if (isUser) ElectricBlue.copy(alpha = 0.22f) else HudPanelSurface
    val borderColor = if (isUser) ElectricBlue.copy(alpha = 0.5f) else HoloCyan.copy(alpha = 0.35f)
    val alignment = if (isUser) Alignment.End else Alignment.Start

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        Surface(
            color = bgColor,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .widthIn(max = 560.dp)
                .border(1.dp, borderColor, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = if (isUser) "YOU" else "REPLAY • ${message.intentEnum().label.uppercase()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isUser) ElectricBlue else HoloCyan
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary
                )
                if (!message.sourcesSummary.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Sources:\n${message.sourcesSummary}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}
