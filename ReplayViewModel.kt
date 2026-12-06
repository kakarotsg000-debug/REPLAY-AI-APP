package com.example.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.brain.AiBrainService
import com.example.brain.WebIntelligenceEngine
import com.example.control.AndroidControlEngine
import com.example.control.DeviceTelemetryProvider
import com.example.control.ReplayNotificationListenerService
import com.example.data.AgentActionType
import com.example.data.AgentPlan
import com.example.data.AiProviderMode
import com.example.data.AutomationRoutine
import com.example.data.CapturedNotification
import com.example.data.ConversationMessage
import com.example.data.CoreVisualState
import com.example.data.DeviceTelemetry
import com.example.data.InstalledAppInfo
import com.example.data.IntentCategory
import com.example.data.MemoryCategory
import com.example.data.MemoryEntry
import com.example.data.MessageSender
import com.example.data.PendingSensitiveAction
import com.example.data.PersonalityMode
import com.example.data.PlannedStep
import com.example.data.PreferredLanguage
import com.example.data.ProductivityItem
import com.example.data.ProductivityKind
import com.example.data.ReplayRepository
import com.example.data.StepExecutionStatus
import com.example.data.TaskRunLog
import com.example.data.TaskRunStatus
import com.example.data.TtsProviderMode
import com.example.data.WebSearchResult
import com.example.security.CredentialSlot
import com.example.security.ExternalProviderSettings
import com.example.security.LocalPreferencesStore
import com.example.security.ReplayUserSettings
import com.example.security.SecureCredentialStore
import com.example.voice.VoiceEngine
import com.example.voice.VoiceOption
import com.example.voice.WakeWordBus
import com.example.voice.WakeWordForegroundService
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.UUID

sealed interface StreamState<out T> {
    data object Loading : StreamState<Nothing>
    data class Ready<T>(val data: T) : StreamState<T>
    data class Error(val message: String) : StreamState<Nothing>
}

data class MemorySuggestion(
    val title: String,
    val content: String,
    val category: MemoryCategory
)

data class ApiDiagnosticStatus(
    val providerName: String,
    val healthy: Boolean?,
    val message: String
)

class ReplayViewModel(
    private val appContext: Context,
    private val currentUserId: String,
    private val userDisplayName: String,
    private val repository: ReplayRepository,
    private val prefsStore: LocalPreferencesStore,
    private val credentialStore: SecureCredentialStore,
    private val telemetryProvider: DeviceTelemetryProvider,
    private val controlEngine: AndroidControlEngine,
    private val webEngine: WebIntelligenceEngine,
    private val aiBrain: AiBrainService,
    private val voiceEngine: VoiceEngine
) : ViewModel() {

    private val _telemetry = MutableStateFlow(telemetryProvider.snapshot())
    val telemetry: StateFlow<DeviceTelemetry> = _telemetry.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _coreState = MutableStateFlow(CoreVisualState.IDLE)
    val coreState: StateFlow<CoreVisualState> = _coreState.asStateFlow()

    private val _streamingReply = MutableStateFlow("")
    val streamingReply: StateFlow<String> = _streamingReply.asStateFlow()

    private val _activeSteps = MutableStateFlow<List<PlannedStep>>(emptyList())
    val activeSteps: StateFlow<List<PlannedStep>> = _activeSteps.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<PendingSensitiveAction?>(null)
    val pendingConfirmation: StateFlow<PendingSensitiveAction?> = _pendingConfirmation.asStateFlow()

    private val _memorySuggestion = MutableStateFlow<MemorySuggestion?>(null)
    val memorySuggestion: StateFlow<MemorySuggestion?> = _memorySuggestion.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _errorNotice = MutableStateFlow<String?>(null)
    val errorNotice: StateFlow<String?> = _errorNotice.asStateFlow()

    private val _providerSettings = MutableStateFlow(credentialStore.getProviderSettings())
    val providerSettings: StateFlow<ExternalProviderSettings> = _providerSettings.asStateFlow()

    private val _apiDiagnostic = MutableStateFlow<ApiDiagnosticStatus?>(null)
    val apiDiagnostic: StateFlow<ApiDiagnosticStatus?> = _apiDiagnostic.asStateFlow()

    val settings: StateFlow<ReplayUserSettings> = prefsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, ReplayUserSettings())

    val isListening: StateFlow<Boolean> = voiceEngine.isListening
    val isSpeaking: StateFlow<Boolean> = voiceEngine.isSpeaking
    val audioAmplitude: StateFlow<Float> = voiceEngine.amplitude
    val partialTranscript: StateFlow<String> = voiceEngine.partialTranscript
    val availableVoices: StateFlow<List<VoiceOption>> = voiceEngine.availableVoices
    val voiceDiagnostic: StateFlow<String> = voiceEngine.voiceDiagnostic

    val wakeWordRunning: StateFlow<Boolean> = WakeWordBus.isRunning
    val capturedNotifications: StateFlow<List<CapturedNotification>> =
        ReplayNotificationListenerService.notifications
    val notificationBridgeConnected: StateFlow<Boolean> =
        ReplayNotificationListenerService.isConnected

    private fun <T> unwrapFirestoreStream(
        flow: kotlinx.coroutines.flow.Flow<List<T>>,
        label: String
    ): StateFlow<StreamState<List<T>>> =
        flow
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                val root = fsErr ?: error
                Log.w(TAG, "Stream error for $label", root)
                throw root
            }
            .let { safeFlow ->
                kotlinx.coroutines.flow.flow {
                    safeFlow.collect { emit(StreamState.Ready(it) as StreamState<List<T>>) }
                }.catch { e ->
                    if (e is CancellationException) throw e
                    emit(StreamState.Error(e.message ?: "Failed to load $label"))
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), StreamState.Loading)

    val memoriesState: StateFlow<StreamState<List<MemoryEntry>>> =
        unwrapFirestoreStream(repository.observeMemories(currentUserId), "memories")

    val messagesState: StateFlow<StreamState<List<ConversationMessage>>> =
        unwrapFirestoreStream(repository.observeMessages(currentUserId), "messages")

    val productivityState: StateFlow<StreamState<List<ProductivityItem>>> =
        unwrapFirestoreStream(repository.observeProductivity(currentUserId), "productivity")

    val routinesState: StateFlow<StreamState<List<AutomationRoutine>>> =
        unwrapFirestoreStream(repository.observeRoutines(currentUserId), "routines")

    val taskLogsState: StateFlow<StreamState<List<TaskRunLog>>> =
        unwrapFirestoreStream(repository.observeTaskLogs(currentUserId), "task logs")

    private var isProcessingTurn = false

    init {
        viewModelScope.launch {
            repository.ensureUserProfile(
                displayName = userDisplayName,
                preferredLanguage = settings.value.preferredLanguage,
                personalityMode = settings.value.personalityMode
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            _installedApps.value = controlEngine.listInstalledApps()
        }
        // Periodic lightweight telemetry refresh
        viewModelScope.launch {
            while (true) {
                val snap = telemetryProvider.snapshot()
                _telemetry.value = snap
                if (!snap.isOnline && !isProcessingTurn && !isListening.value && !isSpeaking.value) {
                    _coreState.value = CoreVisualState.OFFLINE
                } else if (snap.isOnline && _coreState.value == CoreVisualState.OFFLINE) {
                    _coreState.value = CoreVisualState.IDLE
                }
                delay(10_000L)
            }
        }
        // Keep VoiceEngine synced with user settings
        viewModelScope.launch {
            settings.collectLatest { s ->
                voiceEngine.updateSettings(s)
            }
        }
        // Sync core visual state with voice states when idle
        viewModelScope.launch {
            combine(isListening, isSpeaking) { listening, speaking -> listening to speaking }
                .collectLatest { (listening, speaking) ->
                    when {
                        listening -> _coreState.value = CoreVisualState.LISTENING
                        speaking -> _coreState.value = CoreVisualState.SPEAKING
                        !isProcessingTurn -> {
                            _coreState.value = if (_telemetry.value.isOnline) {
                                CoreVisualState.IDLE
                            } else {
                                CoreVisualState.OFFLINE
                            }
                        }
                    }
                }
        }
        // Listen for "Hey Replay" wake-word trigger
        viewModelScope.launch {
            WakeWordBus.wakeEvents.collect { transcript ->
                val remainder = transcript
                    .replace(Regex("(?i)(hey|ok|hello)?\\s*replay[,:]?"), "")
                    .trim()
                if (remainder.length > 3) {
                    submitUserCommand(remainder, speakReply = true)
                } else {
                    voiceEngine.speak("Yes, I'm listening. How can I assist you?") {
                        startVoiceListening()
                    }
                }
            }
        }
        // Announce incoming notifications when explicitly enabled
        viewModelScope.launch {
            ReplayNotificationListenerService.incomingEvents.collect { notif ->
                if (settings.value.announceNotifications && !isListening.value && !isProcessingTurn) {
                    voiceEngine.speak("Notification from ${notif.appName}: ${notif.title}. ${notif.text}")
                }
            }
        }
    }

    fun refreshTelemetryAndApps() {
        _telemetry.value = telemetryProvider.snapshot()
        viewModelScope.launch(Dispatchers.IO) {
            _installedApps.value = controlEngine.listInstalledApps()
        }
    }

    fun clearNotices() {
        _errorNotice.value = null
        _statusBanner.value = null
    }

    fun startVoiceListening() {
        _errorNotice.value = null
        voiceEngine.startListening(
            onResult = { spokenText ->
                submitUserCommand(spokenText, speakReply = true)
            },
            onError = { errMsg ->
                _statusBanner.value = errMsg
                if (_coreState.value == CoreVisualState.LISTENING) {
                    _coreState.value = if (_telemetry.value.isOnline) CoreVisualState.IDLE else CoreVisualState.OFFLINE
                }
            }
        )
    }

    fun stopVoiceListening() {
        voiceEngine.stopListening()
    }

    fun interruptAssistant() {
        voiceEngine.interruptSpeaking()
        _coreState.value = if (_telemetry.value.isOnline) CoreVisualState.IDLE else CoreVisualState.OFFLINE
    }

    fun submitUserCommand(rawInput: String, speakReply: Boolean = true) {
        val input = rawInput.trim()
        if (input.isBlank() || isProcessingTurn) return

        viewModelScope.launch {
            isProcessingTurn = true
            _errorNotice.value = null
            _statusBanner.value = null
            _streamingReply.value = ""
            _activeSteps.value = emptyList()
            _pendingConfirmation.value = null

            val snap = telemetryProvider.snapshot()
            _telemetry.value = snap

            // Handle pure wake greeting directly with low latency
            if (input.lowercase().matches(Regex("^(hey|hi|hello|ok)?\\s*replay[.!?]?$"))) {
                repository.addMessage(MessageSender.USER, input, IntentCategory.CONVERSATION)
                val greeting = "Yes, I'm listening. How can I assist you?"
                repository.addMessage(MessageSender.REPLAY, greeting, IntentCategory.CONVERSATION)
                _streamingReply.value = greeting
                if (speakReply) {
                    speakAndMaybeContinue(greeting)
                }
                isProcessingTurn = false
                return@launch
            }

            // Check custom Automation Routines first
            val routines = (routinesState.value as? StreamState.Ready)?.data.orEmpty()
            val matchedRoutine = routines.firstOrNull {
                it.enabled && input.lowercase().contains(it.triggerPhrase.lowercase())
            }
            if (matchedRoutine != null) {
                executeRoutineInternal(matchedRoutine, input, speakReply)
                isProcessingTurn = false
                return@launch
            }

            repository.addMessage(MessageSender.USER, input, IntentCategory.CONVERSATION)
            _coreState.value = CoreVisualState.THINKING

            try {
                val memories = (memoriesState.value as? StreamState.Ready)?.data.orEmpty()
                val recentMsgs = (messagesState.value as? StreamState.Ready)?.data.orEmpty()
                val prodItems = (productivityState.value as? StreamState.Ready)?.data.orEmpty()
                val appNames = _installedApps.value.map { it.appName }

                val plan = if (snap.isOnline) {
                    aiBrain.planUserObjective(
                        userPrompt = input,
                        memories = memories,
                        recentMessages = recentMsgs,
                        productivity = prodItems,
                        installedAppsSample = appNames,
                        deviceSummary = telemetryProvider.formatTelemetrySummary(),
                        settings = settings.value
                    )
                } else {
                    aiBrain.buildOfflineFallbackPlan(input)
                }

                // Offer memory approval banner only if non-sensitive
                if (plan.suggestedMemoryTitle != null && plan.suggestedMemoryContent != null) {
                    val combined = "${plan.suggestedMemoryTitle} ${plan.suggestedMemoryContent}".lowercase()
                    val isSensitiveMemory = listOf("password", "pin", "otp", "api key", "secret", "cvv", "token")
                        .any { it in combined }
                    if (!isSensitiveMemory) {
                        _memorySuggestion.value = MemorySuggestion(
                            title = plan.suggestedMemoryTitle,
                            content = plan.suggestedMemoryContent,
                            category = plan.suggestedMemoryCategory ?: MemoryCategory.GENERAL
                        )
                    }
                }

                executePlanAndSynthesize(
                    userPrompt = input,
                    plan = plan,
                    memories = memories,
                    recentMsgs = recentMsgs,
                    isOnline = snap.isOnline,
                    speakReply = speakReply
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI request timed out", e)
                _coreState.value = CoreVisualState.ERROR
                val msg = "REPLAY neural core timed out. Please verify connectivity and retry."
                _errorNotice.value = msg
                repository.addMessage(MessageSender.REPLAY, msg, IntentCategory.ERROR)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Command processing failed", e)
                _coreState.value = CoreVisualState.ERROR
                val msg = e.localizedMessage ?: "REPLAY encountered an unexpected error."
                _errorNotice.value = msg
                repository.addMessage(MessageSender.REPLAY, "Diagnostic Alert: $msg", IntentCategory.ERROR)
            } finally {
                isProcessingTurn = false
            }
        }
    }

    private suspend fun executePlanAndSynthesize(
        userPrompt: String,
        plan: AgentPlan,
        memories: List<MemoryEntry>,
        recentMsgs: List<ConversationMessage>,
        isOnline: Boolean,
        speakReply: Boolean
    ) {
        val steps = plan.steps.toMutableList()
        _activeSteps.value = steps
        val collectedWebResults = mutableListOf<WebSearchResult>()

        if (steps.isNotEmpty()) {
            _coreState.value = CoreVisualState.EXECUTING
        }

        for (index in steps.indices) {
            val step = steps[index]
            if (step.sensitive) {
                steps[index] = step.copy(
                    status = StepExecutionStatus.AWAITING_CONFIRMATION,
                    resultDetail = "Awaiting explicit user approval."
                )
                _activeSteps.value = steps.toList()
                val remaining = steps.drop(index + 1)
                val actionPrompt = "Confirm action: ${step.title} (${step.target})"
                _pendingConfirmation.value = PendingSensitiveAction(
                    id = UUID.randomUUID().toString(),
                    title = step.title,
                    description = "REPLAY requires your explicit confirmation before preparing: ${step.target} ${step.secondaryArg}".trim(),
                    step = steps[index],
                    remainingSteps = remaining,
                    objective = plan.objective
                )
                val waitMsg = "Confirmation required: $actionPrompt. Please approve or deny on screen."
                _streamingReply.value = waitMsg
                repository.addMessage(
                    MessageSender.REPLAY,
                    waitMsg,
                    IntentCategory.SENSITIVE_ACTION,
                    planStepsSummary = steps.joinToString("\n") { "${it.title}: ${it.status.name}" }
                )
                repository.addTaskLog(
                    objective = plan.objective,
                    status = TaskRunStatus.AWAITING_CONFIRMATION,
                    stepsSummary = steps.joinToString(" | ") { "${it.title} (${it.status.name})" }
                )
                if (speakReply) {
                    voiceEngine.speak("Please confirm on screen before I proceed with ${step.title}.")
                }
                return
            }

            steps[index] = step.copy(status = StepExecutionStatus.RUNNING)
            _activeSteps.value = steps.toList()

            val outcome = executeNonSensitiveStep(step, collectedWebResults)
            steps[index] = step.copy(
                status = if (outcome.first) StepExecutionStatus.SUCCEEDED else StepExecutionStatus.FAILED,
                resultDetail = outcome.second
            )
            _activeSteps.value = steps.toList()
        }

        // Synthesize final reply
        _coreState.value = CoreVisualState.THINKING
        val finalReply = if (isOnline) {
            aiBrain.streamSynthesizedReply(
                userPrompt = userPrompt,
                plan = plan,
                executedSteps = steps,
                webResults = collectedWebResults,
                memories = memories,
                recentMessages = recentMsgs,
                settings = settings.value,
                onTokenDelta = { partial -> _streamingReply.value = partial }
            )
        } else {
            val offlineSummary = if (steps.isEmpty()) {
                plan.directReplyHint.ifBlank { "Offline mode active." }
            } else {
                steps.joinToString("\n") { "${it.title}: ${it.resultDetail}" }
            }
            _streamingReply.value = offlineSummary
            offlineSummary
        }

        val stepsSummary = if (steps.isNotEmpty()) {
            steps.joinToString("\n") { "• ${it.title} [${it.status.name}]: ${it.resultDetail}" }
        } else null
        val sourcesSummary = if (collectedWebResults.isNotEmpty()) {
            collectedWebResults.joinToString("\n") { "${it.title}: ${it.url}" }
        } else null

        repository.addMessage(
            sender = MessageSender.REPLAY,
            text = finalReply,
            intentCategory = plan.intentCategory,
            planStepsSummary = stepsSummary,
            sourcesSummary = sourcesSummary
        )

        if (steps.isNotEmpty()) {
            val allOk = steps.all { it.status == StepExecutionStatus.SUCCEEDED }
            val anyOk = steps.any { it.status == StepExecutionStatus.SUCCEEDED }
            val runStatus = when {
                allOk -> TaskRunStatus.COMPLETED
                anyOk -> TaskRunStatus.PARTIAL
                else -> TaskRunStatus.FAILED
            }
            repository.addTaskLog(
                objective = plan.objective,
                status = runStatus,
                stepsSummary = stepsSummary.orEmpty()
            )
        }

        if (speakReply) {
            speakAndMaybeContinue(finalReply)
        } else {
            _coreState.value = if (_telemetry.value.isOnline) CoreVisualState.IDLE else CoreVisualState.OFFLINE
        }
    }

    private suspend fun executeNonSensitiveStep(
        step: PlannedStep,
        webResultsOut: MutableList<WebSearchResult>
    ): Pair<Boolean, String> {
        return when (step.actionType) {
            AgentActionType.SEARCH_WEB -> {
                val results = webEngine.searchWeb(step.target.ifBlank { step.title })
                if (results.isNotEmpty()) {
                    webResultsOut += results
                    true to "Found ${results.size} web sources (${results.joinToString { it.source }})."
                } else {
                    false to "No web search results returned for '${step.target}'."
                }
            }
            AgentActionType.GET_WEATHER -> {
                val wx = webEngine.fetchWeather(step.target.ifBlank { "New Delhi" })
                wx.fold(
                    onSuccess = { true to it },
                    onFailure = { false to (it.localizedMessage ?: "Weather lookup failed.") }
                )
            }
            AgentActionType.DEVICE_INFO -> {
                val summary = telemetryProvider.formatTelemetrySummary()
                true to summary
            }
            AgentActionType.OPEN_APP -> {
                val res = controlEngine.launchApp(step.target)
                res.succeeded to res.message
            }
            AgentActionType.OPEN_SETTINGS -> {
                val res = controlEngine.openSettingsScreen(step.target)
                res.succeeded to res.message
            }
            AgentActionType.OPEN_WEBSITE -> {
                val res = controlEngine.openWebsite(step.target)
                res.succeeded to res.message
            }
            AgentActionType.MEDIA_CONTROL -> {
                val res = controlEngine.controlMedia(step.target, step.secondaryArg)
                res.succeeded to res.message
            }
            AgentActionType.CREATE_REMINDER -> {
                val res = repository.addProductivityItem(
                    kind = ProductivityKind.REMINDER,
                    title = step.target.ifBlank { step.title },
                    details = step.secondaryArg.ifBlank { step.title },
                    dueLabel = step.secondaryArg.takeIf { it.isNotBlank() }?.take(60)
                )
                res.fold(
                    onSuccess = { true to "Saved reminder '${step.target}'." },
                    onFailure = { false to (it.localizedMessage ?: "Failed to save reminder.") }
                )
            }
            AgentActionType.CREATE_NOTE -> {
                val res = repository.addProductivityItem(
                    kind = ProductivityKind.NOTE,
                    title = step.target.ifBlank { "Voice Note" },
                    details = step.secondaryArg.ifBlank { step.target }
                )
                res.fold(
                    onSuccess = { true to "Saved note '${step.target}'." },
                    onFailure = { false to (it.localizedMessage ?: "Failed to save note.") }
                )
            }
            AgentActionType.CREATE_TASK -> {
                val res = repository.addProductivityItem(
                    kind = ProductivityKind.TASK,
                    title = step.target.ifBlank { step.title },
                    details = step.secondaryArg
                )
                res.fold(
                    onSuccess = { true to "Added task '${step.target}'." },
                    onFailure = { false to (it.localizedMessage ?: "Failed to add task.") }
                )
            }
            AgentActionType.SET_ALARM -> {
                val res = controlEngine.setAlarm(step.target, step.secondaryArg)
                res.succeeded to res.message
            }
            AgentActionType.CREATE_CALENDAR_EVENT -> {
                val res = controlEngine.createCalendarEvent(step.target, step.secondaryArg)
                res.succeeded to res.message
            }
            AgentActionType.READ_NOTIFICATIONS -> {
                val granted = ReplayNotificationListenerService.isPermissionGranted(appContext)
                if (!granted) {
                    false to "Notification access is not enabled in Android Settings."
                } else {
                    val items = ReplayNotificationListenerService.notifications.value
                    if (items.isEmpty()) {
                        true to "No unread captured notifications."
                    } else {
                        val summary = items.take(5).joinToString(" | ") { "${it.appName}: ${it.title} — ${it.text}" }
                        true to summary
                    }
                }
            }
            AgentActionType.READ_CLIPBOARD -> {
                val res = controlEngine.readClipboard()
                res.succeeded to res.message
            }
            AgentActionType.ACCESSIBILITY_GLOBAL_ACTION -> {
                val res = controlEngine.performAccessibilityAction(step.target)
                res.succeeded to res.message
            }
            AgentActionType.CALCULATE -> {
                val res = controlEngine.evaluateCalculatorExpression(step.target)
                res.succeeded to res.message
            }
            AgentActionType.SAVE_MEMORY -> {
                val res = repository.addMemory(
                    title = step.target.ifBlank { "Preference" },
                    content = step.secondaryArg.ifBlank { step.title },
                    category = MemoryCategory.GENERAL,
                    approved = true
                )
                res.fold(
                    onSuccess = { true to "Saved to personal memory." },
                    onFailure = { false to (it.localizedMessage ?: "Memory save failed.") }
                )
            }
            AgentActionType.PREPARE_CALL,
            AgentActionType.PREPARE_SMS,
            AgentActionType.OPEN_WHATSAPP,
            AgentActionType.NONE -> false to "Requires confirmation or unsupported."
        }
    }

    fun resolvePendingConfirmation(approved: Boolean) {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null

        viewModelScope.launch {
            if (!approved) {
                val deniedText = "Understood. Cancelled '${pending.title}'."
                _streamingReply.value = deniedText
                repository.addMessage(MessageSender.REPLAY, deniedText, IntentCategory.SENSITIVE_ACTION)
                repository.addTaskLog(pending.objective, TaskRunStatus.CANCELLED, "User denied ${pending.title}")
                voiceEngine.speak(deniedText)
                return@launch
            }

            _coreState.value = CoreVisualState.EXECUTING
            val outcome = when (pending.step.actionType) {
                AgentActionType.PREPARE_CALL -> controlEngine.prepareDial(pending.step.target)
                AgentActionType.PREPARE_SMS -> controlEngine.prepareSms(pending.step.target, pending.step.secondaryArg)
                AgentActionType.OPEN_WHATSAPP -> controlEngine.openWhatsApp(pending.step.target, pending.step.secondaryArg)
                else -> controlEngine.launchApp(pending.step.target)
            }

            val updatedSteps = _activeSteps.value.map { s ->
                if (s.id == pending.step.id) {
                    s.copy(
                        status = if (outcome.succeeded) StepExecutionStatus.SUCCEEDED else StepExecutionStatus.FAILED,
                        resultDetail = outcome.message
                    )
                } else s
            }
            _activeSteps.value = updatedSteps
            _streamingReply.value = outcome.message
            repository.addMessage(MessageSender.REPLAY, outcome.message, IntentCategory.PHONE_COMMAND)
            repository.addTaskLog(
                objective = pending.objective,
                status = if (outcome.succeeded) TaskRunStatus.COMPLETED else TaskRunStatus.FAILED,
                stepsSummary = "${pending.step.title}: ${outcome.message}"
            )
            speakAndMaybeContinue(outcome.message)
        }
    }

    private suspend fun executeRoutineInternal(
        routine: AutomationRoutine,
        triggerInput: String,
        speakReply: Boolean
    ) {
        repository.addMessage(MessageSender.USER, triggerInput, IntentCategory.MULTI_STEP_TASK)
        _coreState.value = CoreVisualState.EXECUTING
        val steps = routine.actions.mapIndexed { idx, action ->
            val type = when {
                action.contains("WEATHER", true) -> AgentActionType.GET_WEATHER
                action.contains("REMINDER", true) -> AgentActionType.DEVICE_INFO
                action.contains("NOTIFICATION", true) -> AgentActionType.READ_NOTIFICATIONS
                action.contains("WIFI", true) -> AgentActionType.OPEN_SETTINGS
                action.contains("MEDIA", true) -> AgentActionType.MEDIA_CONTROL
                else -> AgentActionType.DEVICE_INFO
            }
            PlannedStep(
                id = "rt_${idx}",
                title = action.replace("_", " "),
                actionType = type,
                target = if (type == AgentActionType.OPEN_SETTINGS) "wifi" else ""
            )
        }.toMutableList()
        _activeSteps.value = steps

        val webResults = mutableListOf<WebSearchResult>()
        for (i in steps.indices) {
            val res = executeNonSensitiveStep(steps[i], webResults)
            steps[i] = steps[i].copy(
                status = if (res.first) StepExecutionStatus.SUCCEEDED else StepExecutionStatus.FAILED,
                resultDetail = res.second
            )
            _activeSteps.value = steps.toList()
        }

        val summary = "Routine '${routine.triggerPhrase}' executed:\n" +
            steps.joinToString("\n") { "• ${it.title}: ${it.resultDetail}" }
        _streamingReply.value = summary
        repository.addMessage(MessageSender.REPLAY, summary, IntentCategory.MULTI_STEP_TASK)
        repository.addTaskLog(routine.triggerPhrase, TaskRunStatus.COMPLETED, summary)
        if (speakReply) speakAndMaybeContinue(summary)
    }

    fun runDailyBriefing() {
        val prod = (productivityState.value as? StreamState.Ready)?.data.orEmpty().filter { !it.completed }
        val pendingCount = prod.size
        val notifCount = ReplayNotificationListenerService.notifications.value.size
        val prompt = "Give me my executive Daily Briefing right now. Check weather for New Delhi, report my device telemetry, summarize my $pendingCount active reminders/tasks (${prod.take(5).joinToString { it.title }}), and summarize my $notifCount notifications."
        submitUserCommand(prompt, speakReply = true)
    }

    fun analyzeImageUri(uri: Uri, prompt: String) {
        viewModelScope.launch {
            isProcessingTurn = true
            _coreState.value = CoreVisualState.THINKING
            _errorNotice.value = null
            _streamingReply.value = ""
            try {
                val bitmap: Bitmap = withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    } ?: throw IllegalStateException("Unable to read selected image.")
                }
                val userMsg = "[Image Attached] ${prompt.ifBlank { "Analyze this image." }}"
                repository.addMessage(MessageSender.USER, userMsg, IntentCategory.INFORMATION)
                val reply = aiBrain.analyzeImageMultimodal(bitmap, prompt, settings.value) { delta ->
                    _streamingReply.value = delta
                }
                repository.addMessage(MessageSender.REPLAY, reply, IntentCategory.INFORMATION)
                speakAndMaybeContinue(reply)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Image analysis failed", e)
                _coreState.value = CoreVisualState.ERROR
                _errorNotice.value = e.localizedMessage ?: "Visual analysis failed."
            } finally {
                isProcessingTurn = false
            }
        }
    }

    fun analyzeBitmap(bitmap: Bitmap, prompt: String) {
        viewModelScope.launch {
            isProcessingTurn = true
            _coreState.value = CoreVisualState.THINKING
            _errorNotice.value = null
            _streamingReply.value = ""
            try {
                val userMsg = "[Camera Capture] ${prompt.ifBlank { "Inspect what the camera sees." }}"
                repository.addMessage(MessageSender.USER, userMsg, IntentCategory.INFORMATION)
                val reply = aiBrain.analyzeImageMultimodal(bitmap, prompt, settings.value) { delta ->
                    _streamingReply.value = delta
                }
                repository.addMessage(MessageSender.REPLAY, reply, IntentCategory.INFORMATION)
                speakAndMaybeContinue(reply)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Camera visual analysis failed", e)
                _coreState.value = CoreVisualState.ERROR
                _errorNotice.value = e.localizedMessage ?: "Camera analysis failed."
            } finally {
                isProcessingTurn = false
            }
        }
    }

    fun analyzeDocumentUri(uri: Uri, prompt: String) {
        viewModelScope.launch {
            val extracted = withContext(Dispatchers.IO) {
                try {
                    appContext.contentResolver.openInputStream(uri)?.use { stream ->
                        val reader = BufferedReader(InputStreamReader(stream))
                        val sb = StringBuilder()
                        var line: String? = reader.readLine()
                        while (line != null && sb.length < 12_000) {
                            sb.appendLine(line)
                            line = reader.readLine()
                        }
                        sb.toString()
                    }.orEmpty()
                } catch (_: Exception) {
                    ""
                }
            }
            if (extracted.isBlank()) {
                _errorNotice.value = "Could not extract readable text from this file. Try a text, markdown, JSON, or CSV document."
                return@launch
            }
            val query = "${prompt.ifBlank { "Summarize and explain the key points of this document" }}:\n\n$extracted"
            submitUserCommand(query, speakReply = true)
        }
    }

    private fun speakAndMaybeContinue(text: String) {
        voiceEngine.speak(text) {
            if (settings.value.continuousConversation && !settings.value.pushToTalkMode) {
                startVoiceListening()
            }
        }
    }

    // Memory CRUD
    fun approveMemorySuggestion() {
        val s = _memorySuggestion.value ?: return
        _memorySuggestion.value = null
        addMemory(s.title, s.content, s.category)
    }

    fun dismissMemorySuggestion() {
        _memorySuggestion.value = null
    }

    fun addMemory(title: String, content: String, category: MemoryCategory) {
        val combined = "$title $content".lowercase()
        if (listOf("password", "pin", "otp", "api key", "secret", "cvv").any { it in combined }) {
            _errorNotice.value = "Security Policy: Passwords, PINs, and API keys cannot be saved as memories."
            return
        }
        viewModelScope.launch {
            repository.addMemory(title, content, category, approved = true).fold(
                onSuccess = { _statusBanner.value = "Memory stored." },
                onFailure = { _errorNotice.value = it.localizedMessage ?: "Failed to save memory." }
            )
        }
    }

    fun updateMemory(memoryId: String, title: String, content: String, category: MemoryCategory) {
        viewModelScope.launch {
            repository.updateMemory(memoryId, title, content, category, approved = true).fold(
                onSuccess = { _statusBanner.value = "Memory updated." },
                onFailure = { _errorNotice.value = it.localizedMessage ?: "Failed to update memory." }
            )
        }
    }

    fun deleteMemory(memoryId: String) {
        viewModelScope.launch {
            repository.deleteMemory(memoryId).onFailure {
                _errorNotice.value = it.localizedMessage ?: "Failed to delete memory."
            }
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            repository.clearAllMemories().fold(
                onSuccess = { _statusBanner.value = "All personal memories cleared." },
                onFailure = { _errorNotice.value = it.localizedMessage ?: "Failed to clear memories." }
            )
        }
    }

    fun clearConversationHistory() {
        viewModelScope.launch {
            repository.clearConversationHistory().fold(
                onSuccess = {
                    _streamingReply.value = ""
                    _statusBanner.value = "Conversation history cleared."
                },
                onFailure = { _errorNotice.value = it.localizedMessage ?: "Failed to clear conversation." }
            )
        }
    }

    // Productivity CRUD
    fun addProductivityItem(kind: ProductivityKind, title: String, details: String, dueLabel: String? = null) {
        viewModelScope.launch {
            repository.addProductivityItem(kind, title, details, dueLabel).fold(
                onSuccess = { _statusBanner.value = "${kind.label} saved." },
                onFailure = { _errorNotice.value = it.localizedMessage ?: "Failed to save item." }
            )
        }
    }

    fun toggleProductivityCompleted(itemId: String, completed: Boolean) {
        viewModelScope.launch {
            repository.toggleProductivityCompleted(itemId, completed).onFailure {
                _errorNotice.value = it.localizedMessage ?: "Update failed."
            }
        }
    }

    fun deleteProductivityItem(itemId: String) {
        viewModelScope.launch {
            repository.deleteProductivityItem(itemId).onFailure {
                _errorNotice.value = it.localizedMessage ?: "Delete failed."
            }
        }
    }

    // Automation Routines
    fun addRoutine(triggerPhrase: String, description: String, actions: List<String>) {
        viewModelScope.launch {
            repository.addRoutine(triggerPhrase, description, actions).fold(
                onSuccess = { _statusBanner.value = "Automation routine created." },
                onFailure = { _errorNotice.value = it.localizedMessage ?: "Failed to create routine." }
            )
        }
    }

    fun toggleRoutineEnabled(routineId: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleRoutineEnabled(routineId, enabled).onFailure {
                _errorNotice.value = it.localizedMessage ?: "Failed to update routine."
            }
        }
    }

    fun deleteRoutine(routineId: String) {
        viewModelScope.launch {
            repository.deleteRoutine(routineId).onFailure {
                _errorNotice.value = it.localizedMessage ?: "Failed to delete routine."
            }
        }
    }

    fun runRoutineNow(routine: AutomationRoutine) {
        submitUserCommand(routine.triggerPhrase, speakReply = true)
    }

    // Settings & Voice Personalization
    fun updateSettings(transform: (ReplayUserSettings) -> ReplayUserSettings) {
        viewModelScope.launch {
            prefsStore.updateSettings(transform)
            val updated = transform(settings.value)
            repository.ensureUserProfile(
                userDisplayName,
                updated.preferredLanguage,
                updated.personalityMode
            )
        }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.updateSettings { it.copy(wakeWordEnabled = enabled) }
            if (enabled) {
                WakeWordForegroundService.start(appContext)
            } else {
                WakeWordForegroundService.stop(appContext)
            }
        }
    }

    fun testVoiceOutput() {
        voiceEngine.speak("Systems online. I am REPLAY, your personal artificial intelligence. All modules are operating within nominal parameters.")
    }

    // Secure API Configuration Dashboard
    fun saveApiKey(slot: CredentialSlot, key: String) {
        val ok = credentialStore.saveSecret(slot, key)
        _providerSettings.value = credentialStore.getProviderSettings()
        if (ok) {
            _statusBanner.value = "${slot.label} encrypted and saved in Android Keystore."
        } else {
            _errorNotice.value = "Invalid or empty key."
        }
    }

    fun removeApiKey(slot: CredentialSlot) {
        credentialStore.removeSecret(slot)
        _providerSettings.value = credentialStore.getProviderSettings()
        _statusBanner.value = "${slot.label} removed."
    }

    fun saveExternalEndpoints(
        aiBaseUrl: String,
        aiModel: String,
        ttsEndpointUrl: String,
        ttsModel: String,
        ttsVoice: String,
        searchEndpointUrl: String
    ) {
        credentialStore.saveEndpointConfig(
            aiBaseUrl = aiBaseUrl,
            aiModel = aiModel,
            ttsEndpointUrl = ttsEndpointUrl,
            ttsModel = ttsModel,
            ttsVoice = ttsVoice,
            searchEndpointUrl = searchEndpointUrl
        )
        _providerSettings.value = credentialStore.getProviderSettings()
        _statusBanner.value = "Provider endpoints saved."
    }

    fun testAiConnection(mode: AiProviderMode) {
        viewModelScope.launch {
            _apiDiagnostic.value = ApiDiagnosticStatus(mode.label, null, "Testing connection...")
            val result = aiBrain.testConnection(mode)
            _apiDiagnostic.value = result.fold(
                onSuccess = { ApiDiagnosticStatus(mode.label, true, it) },
                onFailure = { ApiDiagnosticStatus(mode.label, false, it.localizedMessage ?: "Connection failed") }
            )
        }
    }

    fun testTtsConnection(mode: TtsProviderMode) {
        viewModelScope.launch {
            if (mode == TtsProviderMode.ANDROID_DEFAULT) {
                testVoiceOutput()
                _apiDiagnostic.value = ApiDiagnosticStatus(mode.label, true, voiceDiagnostic.value)
            } else {
                _apiDiagnostic.value = ApiDiagnosticStatus(mode.label, null, "Testing external TTS...")
                val result = voiceEngine.testExternalTtsConnection()
                _apiDiagnostic.value = result.fold(
                    onSuccess = { ApiDiagnosticStatus(mode.label, true, it) },
                    onFailure = { ApiDiagnosticStatus(mode.label, false, it.localizedMessage ?: "TTS connection failed") }
                )
            }
        }
    }

    fun testWebSearchConnection() {
        viewModelScope.launch {
            _apiDiagnostic.value = ApiDiagnosticStatus("Web Intelligence", null, "Testing search endpoints...")
            val result = webEngine.testConnectivity()
            _apiDiagnostic.value = result.fold(
                onSuccess = { ApiDiagnosticStatus("Web Intelligence", true, it) },
                onFailure = { ApiDiagnosticStatus("Web Intelligence", false, it.localizedMessage ?: "Search test failed") }
            )
        }
    }

    fun launchInstalledApp(packageNameOrName: String) {
        val res = controlEngine.launchApp(packageNameOrName)
        if (res.succeeded) _statusBanner.value = res.message else _errorNotice.value = res.message
    }

    fun openAndroidSettings(target: String) {
        val res = controlEngine.openSettingsScreen(target)
        if (!res.succeeded) _errorNotice.value = res.message
    }

    fun clearNotifications() {
        ReplayNotificationListenerService.clearCaptured()
    }

    fun summarizeNotificationsWithAi() {
        val items = ReplayNotificationListenerService.notifications.value
        if (items.isEmpty()) {
            _statusBanner.value = "No captured notifications to summarize."
            return
        }
        val text = items.take(10).joinToString("\n") { "${it.appName} - ${it.title}: ${it.text}" }
        submitUserCommand("Summarize these recent notifications concisely and highlight anything urgent:\n$text", speakReply = true)
    }

    override fun onCleared() {
        super.onCleared()
        voiceEngine.release()
    }

    private companion object {
        const val TAG = "ReplayViewModel"
    }
}
