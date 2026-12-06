package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AiProviderMode
import com.example.data.PersonalityMode
import com.example.data.PreferredLanguage
import com.example.data.TtsProviderMode
import com.example.security.CredentialSlot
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
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsAndApiScreen(
    viewModel: ReplayViewModel,
    userEmail: String,
    onSignedOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val voices by viewModel.availableVoices.collectAsStateWithLifecycle()
    val voiceDiag by viewModel.voiceDiagnostic.collectAsStateWithLifecycle()
    val wakeWordRunning by viewModel.wakeWordRunning.collectAsStateWithLifecycle()
    val providerCfg by viewModel.providerSettings.collectAsStateWithLifecycle()
    val apiDiagnostic by viewModel.apiDiagnostic.collectAsStateWithLifecycle()

    var voiceMenuOpen by remember { mutableStateOf(false) }

    var aiBaseUrl by remember(providerCfg) { mutableStateOf(providerCfg.aiBaseUrl) }
    var aiModel by remember(providerCfg) { mutableStateOf(providerCfg.aiModel) }
    var aiKeyInput by remember { mutableStateOf("") }

    var ttsUrl by remember(providerCfg) { mutableStateOf(providerCfg.ttsEndpointUrl) }
    var ttsModel by remember(providerCfg) { mutableStateOf(providerCfg.ttsModel) }
    var ttsVoice by remember(providerCfg) { mutableStateOf(providerCfg.ttsVoice) }
    var ttsKeyInput by remember { mutableStateOf("") }

    var searchUrl by remember(providerCfg) { mutableStateOf(providerCfg.searchEndpointUrl) }
    var searchKeyInput by remember { mutableStateOf("") }

    val wakePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            viewModel.setWakeWordEnabled(true)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(DeepSpaceSurface),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1. Personality & Language
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = HudPanelSurface),
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .border(1.dp, HudBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("PERSONALITY & LANGUAGE", style = MaterialTheme.typography.labelMedium, color = HoloCyan)
                    Text("Preferred Language (EN / HI / Hinglish)", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PreferredLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = settings.preferredLanguage == lang,
                                onClick = { viewModel.updateSettings { it.copy(preferredLanguage = lang) } },
                                label = { Text(lang.label) }
                            )
                        }
                    }

                    Text("Assistant Persona", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PersonalityMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.personalityMode == mode,
                                onClick = { viewModel.updateSettings { it.copy(personalityMode = mode) } },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                }
            }
        }

        // 2. Voice Personalization & Wake-Word Engine
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = HudPanelSurface),
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .border(1.dp, HudBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.VolumeUp, contentDescription = "Voice Settings", tint = HoloCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("VOICE PERSONALIZATION", style = MaterialTheme.typography.labelMedium, color = HoloCyan)
                    }
                    Text("Engine Status: $voiceDiag", style = MaterialTheme.typography.labelSmall, color = StateEmerald)

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TtsProviderMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.ttsProviderMode == mode,
                                onClick = { viewModel.updateSettings { it.copy(ttsProviderMode = mode) } },
                                label = { Text(mode.label) }
                            )
                        }
                    }

                    if (voices.isNotEmpty() && settings.ttsProviderMode == TtsProviderMode.ANDROID_DEFAULT) {
                        Box {
                            OutlinedButton(onClick = { voiceMenuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                                val currentLabel = voices.firstOrNull { it.name == settings.selectedVoiceName }?.displayLabel
                                    ?: "Auto Cinematic Male Voice"
                                Text("Voice: $currentLabel")
                            }
                            DropdownMenu(expanded = voiceMenuOpen, onDismissRequest = { voiceMenuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Auto Cinematic Male Voice") },
                                    onClick = {
                                        viewModel.updateSettings { it.copy(selectedVoiceName = "") }
                                        voiceMenuOpen = false
                                    }
                                )
                                voices.forEach { v ->
                                    DropdownMenuItem(
                                        text = { Text(v.displayLabel) },
                                        onClick = {
                                            viewModel.updateSettings { it.copy(selectedVoiceName = v.name) }
                                            voiceMenuOpen = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Text("Speaking Speed: ${String.format(Locale.US, "%.2fx", settings.speechSpeed)}", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    Slider(
                        value = settings.speechSpeed,
                        onValueChange = { speed -> viewModel.updateSettings { it.copy(speechSpeed = speed) } },
                        valueRange = 0.5f..2.0f
                    )

                    Text("Voice Pitch: ${String.format(Locale.US, "%.2f", settings.speechPitch)}", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    Slider(
                        value = settings.speechPitch,
                        onValueChange = { pitch -> viewModel.updateSettings { it.copy(speechPitch = pitch) } },
                        valueRange = 0.5f..1.5f
                    )

                    Text("Voice Volume: ${(settings.speechVolume * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    Slider(
                        value = settings.speechVolume,
                        onValueChange = { vol -> viewModel.updateSettings { it.copy(speechVolume = vol) } },
                        valueRange = 0.1f..1.0f
                    )

                    Text("Listening Silence Timeout: ${settings.listeningTimeoutSec}s", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    Slider(
                        value = settings.listeningTimeoutSec.toFloat(),
                        onValueChange = { sec -> viewModel.updateSettings { it.copy(listeningTimeoutSec = sec.toInt()) } },
                        valueRange = 4f..20f
                    )

                    SettingToggleRow("Continuous Conversation", settings.continuousConversation) { enabled ->
                        viewModel.updateSettings { it.copy(continuousConversation = enabled) }
                    }
                    SettingToggleRow("Push-to-Talk Mode (Hold Mic)", settings.pushToTalkMode) { enabled ->
                        viewModel.updateSettings { it.copy(pushToTalkMode = enabled) }
                    }
                    SettingToggleRow(
                        title = "Wake Word ('Hey Replay') Background Service",
                        checked = wakeWordRunning || settings.wakeWordEnabled
                    ) { enabled ->
                        if (enabled) {
                            val perms = buildList {
                                add(Manifest.permission.RECORD_AUDIO)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                            val allGranted = perms.all {
                                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
                            }
                            if (allGranted) viewModel.setWakeWordEnabled(true)
                            else wakePermLauncher.launch(perms.toTypedArray())
                        } else {
                            viewModel.setWakeWordEnabled(false)
                        }
                    }

                    Button(
                        onClick = { viewModel.testVoiceOutput() },
                        colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = ObsidianVoid),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("test_voice_button")
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Test Voice")
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Test REPLAY Voice")
                    }
                }
            }
        }

        // 3. API Configuration Dashboard
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = HudPanelSurface),
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .border(1.dp, HudBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Key, contentDescription = "API Management", tint = HoloCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("API CONFIGURATION DASHBOARD", style = MaterialTheme.typography.labelMedium, color = HoloCyan)
                    }

                    Text("Primary AI Brain Provider", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiProviderMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.aiProviderMode == mode,
                                onClick = { viewModel.updateSettings { it.copy(aiProviderMode = mode) } },
                                label = { Text(mode.label) }
                            )
                        }
                    }

                    apiDiagnostic?.let { diag ->
                        val color = when (diag.healthy) {
                            true -> StateEmerald
                            false -> StateCrimson
                            null -> StateAmber
                        }
                        Card(
                            colors = CardDefaults.cardColors(containerColor = HudElevatedSurface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("${diag.providerName} Diagnostic", style = MaterialTheme.typography.labelMedium, color = color)
                                Text(diag.message, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.testAiConnection(AiProviderMode.GEMINI_AI_LOGIC) }) {
                            Text("Test Gemini")
                        }
                        OutlinedButton(onClick = { viewModel.testAiConnection(AiProviderMode.EXTERNAL_COMPATIBLE) }) {
                            Text("Test 3P AI")
                        }
                        OutlinedButton(onClick = { viewModel.testWebSearchConnection() }) {
                            Text("Test Search")
                        }
                    }

                    Text("Compatible External AI Provider (Optional)", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(
                        text = if (providerCfg.hasAiKey) "Status: Key encrypted in Android Keystore" else "Status: No external AI key configured (using Firebase AI Logic)",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (providerCfg.hasAiKey) StateEmerald else TextSecondary
                    )
                    OutlinedTextField(value = aiBaseUrl, onValueChange = { aiBaseUrl = it }, label = { Text("Base URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = aiModel, onValueChange = { aiModel = it }, label = { Text("Model ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = aiKeyInput,
                        onValueChange = { aiKeyInput = it },
                        label = { Text("Enter External AI API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                viewModel.saveExternalEndpoints(aiBaseUrl, aiModel, ttsUrl, ttsModel, ttsVoice, searchUrl)
                                if (aiKeyInput.isNotBlank()) {
                                    viewModel.saveApiKey(CredentialSlot.EXTERNAL_AI_KEY, aiKeyInput)
                                    aiKeyInput = ""
                                }
                            }
                        ) { Text("Save Securely") }
                        if (providerCfg.hasAiKey) {
                            TextButton(onClick = { viewModel.removeApiKey(CredentialSlot.EXTERNAL_AI_KEY) }) {
                                Text("Remove Key", color = StateCrimson)
                            }
                        }
                    }

                    Text("External TTS & Search APIs (Optional)", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    OutlinedTextField(value = ttsUrl, onValueChange = { ttsUrl = it }, label = { Text("External TTS Endpoint") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = ttsKeyInput,
                        onValueChange = { ttsKeyInput = it },
                        label = { Text("External TTS API Key (${if (providerCfg.hasTtsKey) "Saved" else "Unset"})") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            viewModel.saveExternalEndpoints(aiBaseUrl, aiModel, ttsUrl, ttsModel, ttsVoice, searchUrl)
                            if (ttsKeyInput.isNotBlank()) {
                                viewModel.saveApiKey(CredentialSlot.EXTERNAL_TTS_KEY, ttsKeyInput)
                                ttsKeyInput = ""
                            }
                        }) { Text("Save TTS") }
                        OutlinedButton(onClick = { viewModel.testTtsConnection(TtsProviderMode.EXTERNAL_API) }) {
                            Text("Test TTS API")
                        }
                        if (providerCfg.hasTtsKey) {
                            TextButton(onClick = { viewModel.removeApiKey(CredentialSlot.EXTERNAL_TTS_KEY) }) {
                                Text("Remove", color = StateCrimson)
                            }
                        }
                    }

                    OutlinedTextField(value = searchUrl, onValueChange = { searchUrl = it }, label = { Text("External Search Endpoint") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = searchKeyInput,
                        onValueChange = { searchKeyInput = it },
                        label = { Text("External Search API Key (${if (providerCfg.hasSearchKey) "Saved" else "Unset"})") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            viewModel.saveExternalEndpoints(aiBaseUrl, aiModel, ttsUrl, ttsModel, ttsVoice, searchUrl)
                            if (searchKeyInput.isNotBlank()) {
                                viewModel.saveApiKey(CredentialSlot.EXTERNAL_SEARCH_KEY, searchKeyInput)
                                searchKeyInput = ""
                            }
                        }) { Text("Save Search") }
                        if (providerCfg.hasSearchKey) {
                            TextButton(onClick = { viewModel.removeApiKey(CredentialSlot.EXTERNAL_SEARCH_KEY) }) {
                                Text("Remove", color = StateCrimson)
                            }
                        }
                    }
                }
            }
        }

        // 4. Security, Permissions & Account
        item {
            val micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            val camGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            val contactsGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

            Card(
                colors = CardDefaults.cardColors(containerColor = HudPanelSurface),
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .border(1.dp, HudBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Security, contentDescription = "Security", tint = HoloCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("SECURITY, PERMISSIONS & PRIVACY", style = MaterialTheme.typography.labelMedium, color = HoloCyan)
                    }
                    Text("Signed in as: $userEmail", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    Text(
                        text = "Microphone: ${if (micGranted) "Granted" else "Not granted"} • Camera: ${if (camGranted) "Granted" else "On-demand"} • Contacts: ${if (contactsGranted) "Granted" else "Optional"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.clearConversationHistory() }) {
                            Text("Clear Chat History")
                        }
                        OutlinedButton(onClick = { viewModel.openAndroidSettings("app") }) {
                            Text("App Permissions")
                        }
                    }
                    Button(
                        onClick = {
                            viewModel.setWakeWordEnabled(false)
                            signOutUser(credentialManager, scope, onSignOutComplete = onSignedOut)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = StateCrimson, contentColor = TextPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign Out")
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sign Out")
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
