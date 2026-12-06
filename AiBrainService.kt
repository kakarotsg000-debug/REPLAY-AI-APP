package com.example.brain

import android.graphics.Bitmap
import android.util.Log
import com.example.data.AgentActionType
import com.example.data.AgentPlan
import com.example.data.ConversationMessage
import com.example.data.IntentCategory
import com.example.data.MemoryCategory
import com.example.data.MemoryEntry
import com.example.data.MessageSender
import com.example.data.PersonalityMode
import com.example.data.PlannedStep
import com.example.data.PreferredLanguage
import com.example.data.ProductivityItem
import com.example.data.WebSearchResult
import com.example.data.safeEnumOf
import com.example.security.CredentialSlot
import com.example.security.ReplayUserSettings
import com.example.security.SecureCredentialStore
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

class AiBrainService(
    private val credentialStore: SecureCredentialStore
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

    private val plannerSchema = Schema.obj(
        properties = mapOf(
            "intentCategory" to Schema.enumeration(
                values = listOf(
                    "CONVERSATION",
                    "INFORMATION",
                    "PHONE_COMMAND",
                    "MULTI_STEP_TASK",
                    "SENSITIVE_ACTION"
                ),
                description = "Primary intent classification."
            ),
            "objective" to Schema.string(description = "Concise summary of the user's goal."),
            "directReplyHint" to Schema.string(description = "Brief guidance for final JARVIS response."),
            "steps" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Human-readable step title."),
                        "actionType" to Schema.enumeration(
                            values = AgentActionType.entries.map { it.name },
                            description = "Executable engine action."
                        ),
                        "target" to Schema.string(description = "Primary parameter (app name, query, contact, city, time, URL, expression, title)."),
                        "secondaryArg" to Schema.string(description = "Secondary parameter (SMS body, note details, calendar description)."),
                        "sensitive" to Schema.boolean(description = "True if calling, sending messages, or modifying sensitive state.")
                    ),
                    optionalProperties = listOf("target", "secondaryArg", "sensitive")
                ),
                description = "Ordered execution plan steps."
            ),
            "suggestedMemoryTitle" to Schema.string(description = "Short memory title if user shared a durable non-sensitive preference/project.", nullable = true),
            "suggestedMemoryContent" to Schema.string(description = "Non-sensitive memory content.", nullable = true),
            "suggestedMemoryCategory" to Schema.enumeration(
                values = MemoryCategory.entries.map { it.name },
                description = "Memory category."
            )
        ),
        optionalProperties = listOf(
            "directReplyHint",
            "suggestedMemoryTitle",
            "suggestedMemoryContent",
            "suggestedMemoryCategory"
        )
    )

    private fun buildPlannerConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = plannerSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun buildTextConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val plannerSystemInstruction = content {
        text(
            """
            You are the autonomous task planner for REPLAY AI, a JARVIS-inspired personal Android AI agent.
            Always address yourself as REPLAY. Understand English, Hindi, Hinglish, incomplete sentences, and context.
            Analyze the user's request and decompose it into safe, executable steps:
            - Use SEARCH_WEB for factual/news/research queries that need internet lookup.
            - Use GET_WEATHER for weather queries (target = city name).
            - Use DEVICE_INFO for battery, RAM, storage, connectivity, device model, or time checks.
            - Use OPEN_APP to launch installed apps (target = app name like YouTube, WhatsApp, Spotify, Maps, Chrome).
            - Use OPEN_SETTINGS for Wi-Fi, Bluetooth, Display, Sound, Battery, Location, Accessibility, or App settings.
            - Use OPEN_WEBSITE for opening URLs (target = https:// URL).
            - Use MEDIA_CONTROL for play, pause, resume, next, previous, volume_up, volume_down, mute, or youtube search (target = command, secondaryArg = search query).
            - Use CREATE_REMINDER, CREATE_NOTE, CREATE_TASK for productivity items (target = title, secondaryArg = details or due time).
            - Use SET_ALARM (target = HH:MM or 7:30 AM, secondaryArg = label).
            - Use CREATE_CALENDAR_EVENT (target = event title, secondaryArg = description).
            - Use PREPARE_CALL, PREPARE_SMS, OPEN_WHATSAPP for communication — ALWAYS set sensitive = true for these!
            - Use READ_NOTIFICATIONS, READ_CLIPBOARD, ACCESSIBILITY_GLOBAL_ACTION (target = HOME/BACK/RECENTS/NOTIFICATIONS/QUICK_SETTINGS).
            - Use CALCULATE for math expressions (target = expression).
            - Use NONE for pure conversation, translation, tutoring, or explanation without tool execution.
            CRITICAL PRIVACY RULE: Never suggest saving passwords, PINs, API keys, OTPs, or secrets into suggestedMemoryContent.
            """.trimIndent()
        )
    }

    private val primaryPlannerModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildPlannerConfig(ThinkingLevel.LOW),
            systemInstruction = plannerSystemInstruction
        )
    }

    private val fallbackPlannerModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildPlannerConfig(ThinkingLevel.MINIMAL),
            systemInstruction = plannerSystemInstruction
        )
    }

    private val primaryChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildTextConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildTextConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun planUserObjective(
        userPrompt: String,
        memories: List<MemoryEntry>,
        recentMessages: List<ConversationMessage>,
        productivity: List<ProductivityItem>,
        installedAppsSample: List<String>,
        deviceSummary: String,
        settings: ReplayUserSettings
    ): AgentPlan {
        val contextPrompt = buildPlannerContextPrompt(
            userPrompt = userPrompt,
            memories = memories,
            recentMessages = recentMessages,
            productivity = productivity,
            installedAppsSample = installedAppsSample,
            deviceSummary = deviceSummary,
            settings = settings
        )

        if (settings.aiProviderMode == com.example.data.AiProviderMode.EXTERNAL_COMPATIBLE) {
            val key = credentialStore.readSecret(CredentialSlot.EXTERNAL_AI_KEY)
            if (!key.isNullOrBlank()) {
                return planWithExternalProvider(contextPrompt, key)
            }
        }

        val jsonText = runWithFallback(primaryPlannerModel, fallbackPlannerModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(contextPrompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("REPLAY planner returned an empty response.")
        }
        return parseAgentPlanJson(jsonText, userPrompt)
    }

    suspend fun streamSynthesizedReply(
        userPrompt: String,
        plan: AgentPlan,
        executedSteps: List<PlannedStep>,
        webResults: List<WebSearchResult>,
        memories: List<MemoryEntry>,
        recentMessages: List<ConversationMessage>,
        settings: ReplayUserSettings,
        onTokenDelta: (String) -> Unit
    ): String {
        val synthesisPrompt = buildSynthesisPrompt(
            userPrompt = userPrompt,
            plan = plan,
            executedSteps = executedSteps,
            webResults = webResults,
            memories = memories,
            settings = settings
        )

        if (settings.aiProviderMode == com.example.data.AiProviderMode.EXTERNAL_COMPATIBLE) {
            val key = credentialStore.readSecret(CredentialSlot.EXTERNAL_AI_KEY)
            if (!key.isNullOrBlank()) {
                val reply = chatWithExternalProvider(synthesisPrompt, key)
                onTokenDelta(reply)
                return reply
            }
        }

        val history: List<Content> = recentMessages.takeLast(8).map { msg ->
            val role = if (msg.senderEnum() == MessageSender.USER) "user" else "model"
            content(role) { text(msg.text) }
        }

        return runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val chat = model.startChat(history = history)
            val accumulated = StringBuilder()
            chat.sendMessageStream(synthesisPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onTokenDelta(accumulated.toString())
                }
            }
            accumulated.toString().ifBlank {
                throw IllegalStateException("Model returned an empty response.")
            }
        }
    }

    suspend fun analyzeImageMultimodal(
        bitmap: Bitmap,
        prompt: String,
        settings: ReplayUserSettings,
        onTokenDelta: (String) -> Unit
    ): String {
        val scaled = scaleBitmapForPayload(bitmap, maxDim = 1280)
        val systemDirective = """
            You are REPLAY, a JARVIS-inspired intelligent Android AI assistant.
            Respond in ${settings.preferredLanguage.label} with tone: ${settings.personalityMode.directive}
            Analyze the provided image carefully, extract any visible text/QR details/objects/context, and answer clearly.
        """.trimIndent()
        val multimodalPrompt = content {
            image(scaled)
            text("$systemDirective\n\nUser request: ${prompt.ifBlank { "Analyze this image in detail." }}")
        }

        return runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val accumulated = StringBuilder()
            model.generateContentStream(multimodalPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onTokenDelta(accumulated.toString())
                }
            }
            accumulated.toString().ifBlank {
                throw IllegalStateException("Visual analysis returned no output.")
            }
        }
    }

    suspend fun testConnection(mode: com.example.data.AiProviderMode): Result<String> {
        return try {
            if (mode == com.example.data.AiProviderMode.EXTERNAL_COMPATIBLE) {
                val key = credentialStore.readSecret(CredentialSlot.EXTERNAL_AI_KEY)
                    ?: return Result.failure(IllegalStateException("No External AI API key stored in Secure Vault."))
                val reply = chatWithExternalProvider("Reply with exactly: REPLAY_OK", key)
                Result.success("External AI Provider connected: ${reply.take(60)}")
            } else {
                val reply = runWithFallback(primaryChatModel, fallbackChatModel) { model ->
                    model.generateContent("Respond with exactly: REPLAY_CORE_ONLINE").text.orEmpty()
                }
                if (reply.isNotBlank()) {
                    Result.success("Gemini AI Logic online (${reply.trim().take(48)})")
                } else {
                    Result.failure(IllegalStateException("Gemini returned empty diagnostic response."))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI connection test failed", e)
            Result.failure(e)
        }
    }

    fun buildOfflineFallbackPlan(userPrompt: String): AgentPlan {
        val lower = userPrompt.lowercase().trim()
        return when {
            "battery" in lower || "storage" in lower || "ram" in lower || "memory" in lower || "time" in lower || "status" in lower ->
                AgentPlan(
                    intentCategory = IntentCategory.PHONE_COMMAND,
                    objective = "Check device telemetry offline",
                    steps = listOf(
                        PlannedStep(
                            id = UUID.randomUUID().toString(),
                            title = "Read local device telemetry",
                            actionType = AgentActionType.DEVICE_INFO
                        )
                    )
                )
            lower.startsWith("open ") -> {
                val target = userPrompt.substringAfter("open ", "").trim()
                val isSettings = listOf("wifi", "bluetooth", "display", "sound", "battery", "location", "settings", "accessibility")
                    .any { it in target.lowercase() }
                AgentPlan(
                    intentCategory = IntentCategory.PHONE_COMMAND,
                    objective = "Open $target offline",
                    steps = listOf(
                        PlannedStep(
                            id = UUID.randomUUID().toString(),
                            title = if (isSettings) "Open $target settings" else "Launch $target",
                            actionType = if (isSettings) AgentActionType.OPEN_SETTINGS else AgentActionType.OPEN_APP,
                            target = target
                        )
                    )
                )
            }
            "pause" in lower || "play" in lower || "resume" in lower || "volume" in lower ->
                AgentPlan(
                    intentCategory = IntentCategory.PHONE_COMMAND,
                    objective = "Control local media playback",
                    steps = listOf(
                        PlannedStep(
                            id = UUID.randomUUID().toString(),
                            title = "Dispatch media command",
                            actionType = AgentActionType.MEDIA_CONTROL,
                            target = lower
                        )
                    )
                )
            "calculate" in lower || Regex("""^[\d\s+\-*/().^]+$""").matches(lower) -> {
                val expr = lower.removePrefix("calculate").trim()
                AgentPlan(
                    intentCategory = IntentCategory.PHONE_COMMAND,
                    objective = "Evaluate local calculation",
                    steps = listOf(
                        PlannedStep(
                            id = UUID.randomUUID().toString(),
                            title = "Compute $expr",
                            actionType = AgentActionType.CALCULATE,
                            target = expr
                        )
                    )
                )
            }
            else ->
                AgentPlan(
                    intentCategory = IntentCategory.CONVERSATION,
                    objective = "Offline response",
                    steps = emptyList(),
                    directReplyHint = "Device is offline. Basic local commands (open apps, settings, battery/storage check, media control, calculator) remain available."
                )
        }
    }

    private suspend fun planWithExternalProvider(prompt: String, apiKey: String): AgentPlan =
        withContext(Dispatchers.IO) {
            val cfg = credentialStore.getProviderSettings()
            val url = cfg.aiBaseUrl.trimEnd('/') + "/chat/completions"
            val bodyJson = JSONObject().apply {
                put("model", cfg.aiModel)
                put("response_format", JSONObject().put("type", "json_object"))
                put(
                    "messages",
                    JSONArray().apply {
                        put(
                            JSONObject().apply {
                                put("role", "system")
                                put(
                                    "content",
                                    "Return strictly valid JSON with keys: intentCategory, objective, directReplyHint, steps (array of {title, actionType, target, secondaryArg, sensitive}). Valid actionType values: ${AgentActionType.entries.joinToString { it.name }}."
                                )
                            }
                        )
                        put(JSONObject().apply { put("role", "user"); put("content", prompt) })
                    }
                )
            }
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $apiKey")
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("External AI API error HTTP ${resp.code}: ${resp.message}")
                }
                val raw = resp.body?.string().orEmpty()
                val content = JSONObject(raw)
                    .getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
                parseAgentPlanJson(content, prompt)
            }
        }

    private suspend fun chatWithExternalProvider(prompt: String, apiKey: String): String =
        withContext(Dispatchers.IO) {
            val cfg = credentialStore.getProviderSettings()
            val url = cfg.aiBaseUrl.trimEnd('/') + "/chat/completions"
            val bodyJson = JSONObject().apply {
                put("model", cfg.aiModel)
                put(
                    "messages",
                    JSONArray().apply {
                        put(
                            JSONObject().apply {
                                put("role", "system")
                                put("content", "You are REPLAY, an intelligent JARVIS-inspired Android personal AI assistant.")
                            }
                        )
                        put(JSONObject().apply { put("role", "user"); put("content", prompt) })
                    }
                )
            }
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $apiKey")
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("External AI API error HTTP ${resp.code}: ${resp.message}")
                }
                val raw = resp.body?.string().orEmpty()
                JSONObject(raw)
                    .getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
            }
        }

    private fun parseAgentPlanJson(jsonString: String, fallbackObjective: String): AgentPlan {
        val json = JSONObject(jsonString)
        val intent = safeEnumOf(json.optString("intentCategory"), IntentCategory.CONVERSATION)
        val objective = json.optString("objective").ifBlank { fallbackObjective.take(120) }
        val replyHint = json.optString("directReplyHint")
        val stepsArr = json.optJSONArray("steps") ?: JSONArray()
        val steps = (0 until stepsArr.length()).mapNotNull { i ->
            val obj = stepsArr.optJSONObject(i) ?: return@mapNotNull null
            val action = safeEnumOf(obj.optString("actionType"), AgentActionType.NONE)
            if (action == AgentActionType.NONE) return@mapNotNull null
            val sensitiveFlag = obj.optBoolean("sensitive", false) ||
                action in setOf(
                    AgentActionType.PREPARE_CALL,
                    AgentActionType.PREPARE_SMS,
                    AgentActionType.OPEN_WHATSAPP
                )
            PlannedStep(
                id = UUID.randomUUID().toString(),
                title = obj.optString("title").ifBlank { action.name },
                actionType = action,
                target = obj.optString("target"),
                secondaryArg = obj.optString("secondaryArg"),
                sensitive = sensitiveFlag
            )
        }

        val memTitle = json.optString("suggestedMemoryTitle").takeIf { it.isNotBlank() && it != "null" }
        val memContent = json.optString("suggestedMemoryContent").takeIf { it.isNotBlank() && it != "null" }
        val memCategory = safeEnumOf(json.optString("suggestedMemoryCategory"), MemoryCategory.GENERAL)

        return AgentPlan(
            intentCategory = intent,
            objective = objective,
            steps = steps,
            directReplyHint = replyHint,
            suggestedMemoryTitle = memTitle,
            suggestedMemoryContent = memContent,
            suggestedMemoryCategory = if (memTitle != null && memContent != null) memCategory else null
        )
    }

    private fun buildPlannerContextPrompt(
        userPrompt: String,
        memories: List<MemoryEntry>,
        recentMessages: List<ConversationMessage>,
        productivity: List<ProductivityItem>,
        installedAppsSample: List<String>,
        deviceSummary: String,
        settings: ReplayUserSettings
    ): String {
        val memoryBlock = memories.filter { it.approved }.take(15).joinToString("\n") {
            "- [${it.category}] ${it.title}: ${it.content}"
        }.ifBlank { "None stored yet." }

        val prodBlock = productivity.filter { !it.completed }.take(10).joinToString("\n") {
            "- [${it.kind}] ${it.title}${it.dueLabel?.let { d -> " ($d)" } ?: ""}"
        }.ifBlank { "No pending items." }

        val recentBlock = recentMessages.takeLast(6).joinToString("\n") {
            "${it.sender}: ${it.text.take(180)}"
        }.ifBlank { "New session." }

        return """
            User Language Preference: ${settings.preferredLanguage.label}
            Installed Apps Sample: ${installedAppsSample.take(35).joinToString(", ")}
            Device Status:
            $deviceSummary

            Approved Personal Memories:
            $memoryBlock

            Active Reminders/Notes/Tasks:
            $prodBlock

            Recent Conversation Context:
            $recentBlock

            User Message:
            $userPrompt
        """.trimIndent()
    }

    private fun buildSynthesisPrompt(
        userPrompt: String,
        plan: AgentPlan,
        executedSteps: List<PlannedStep>,
        webResults: List<WebSearchResult>,
        memories: List<MemoryEntry>,
        settings: ReplayUserSettings
    ): String {
        val stepsReport = if (executedSteps.isEmpty()) {
            "No device actions were required."
        } else {
            executedSteps.joinToString("\n") { step ->
                "- ${step.title} [${step.status.name}]: ${step.resultDetail}"
            }
        }

        val sourcesBlock = if (webResults.isEmpty()) {
            "No external web results fetched."
        } else {
            webResults.joinToString("\n") { res ->
                "- ${res.title} (${res.source}): ${res.snippet} [URL: ${res.url}]"
            }
        }

        val memoryBlock = memories.filter { it.approved }.take(12).joinToString("\n") {
            "- ${it.title}: ${it.content}"
        }.ifBlank { "None" }

        return """
            SYSTEM ROLE:
            You are REPLAY, an advanced personal AI assistant inspired by JARVIS.
            Personality: ${settings.personalityMode.directive}
            Language Rule: ${settings.preferredLanguage.label}. If the user writes in Hindi or Hinglish, respond naturally in that matching style unless configured otherwise.
            Truthfulness Rule: Report ONLY what actually succeeded or failed in the Executed Steps below. NEVER pretend a failed or unexecuted command succeeded.
            Citation Rule: When web results were used for factual information, include the relevant source names/URLs concisely.

            Approved Memories:
            $memoryBlock

            Objective: ${plan.objective}
            Planner Hint: ${plan.directReplyHint}

            Executed Steps Outcomes:
            $stepsReport

            Web Intelligence Results:
            $sourcesBlock

            User Input:
            $userPrompt
        """.trimIndent()
    }

    private fun scaleBitmapForPayload(bitmap: Bitmap, maxDim: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= maxDim && height <= maxDim) return bitmap
        val ratio = width.toFloat() / height.toFloat()
        val (targetW, targetH) = if (ratio >= 1f) {
            maxDim to (maxDim / ratio).toInt().coerceAtLeast(1)
        } else {
            (maxDim * ratio).toInt().coerceAtLeast(1) to maxDim
        }
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    companion object {
        private const val TAG = "AiBrainService"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )
    }
}
