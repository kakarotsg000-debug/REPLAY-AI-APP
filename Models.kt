package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

inline fun <reified T : Enum<T>> safeEnumOf(raw: String?, default: T): T {
    if (raw.isNullOrBlank()) return default
    return enumValues<T>().firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: default
}

enum class PreferredLanguage(val label: String, val localeTag: String) {
    AUTO("Auto (EN / HI / Hinglish)", "en-IN"),
    ENGLISH("English", "en-US"),
    HINDI("Hindi", "hi-IN"),
    HINGLISH("Hinglish", "en-IN")
}

enum class PersonalityMode(val label: String, val directive: String) {
    JARVIS_CALM("JARVIS Calm", "Calm, composed, intelligent, subtly formal and confident."),
    EXECUTIVE("Executive", "Crisp, strategic, high-signal briefings and direct action."),
    TUTOR("AI Tutor", "Patient, structured, insightful step-by-step explanations."),
    CONCISE("Tactical Brief", "Ultra-short, precise, zero fluff telemetry responses.")
}

enum class AiProviderMode(val label: String) {
    GEMINI_AI_LOGIC("Gemini (Firebase AI Logic)"),
    EXTERNAL_COMPATIBLE("External OpenAI-Compatible API")
}

enum class TtsProviderMode(val label: String) {
    ANDROID_DEFAULT("Android Neural TTS"),
    EXTERNAL_API("External TTS API")
}

enum class MemoryCategory(val label: String) {
    PREFERENCE("Preference"),
    PROJECT("Project"),
    HABIT("Habit"),
    APP("App"),
    GENERAL("General")
}

enum class MessageSender {
    USER,
    REPLAY,
    SYSTEM
}

enum class IntentCategory(val label: String) {
    CONVERSATION("Conversation"),
    INFORMATION("Information"),
    PHONE_COMMAND("Device Control"),
    MULTI_STEP_TASK("Autonomous Task"),
    SENSITIVE_ACTION("Confirmation Required"),
    ERROR("Diagnostic")
}

enum class ProductivityKind(val label: String) {
    REMINDER("Reminder"),
    NOTE("Note"),
    TASK("Task"),
    SCHEDULE("Schedule")
}

enum class TaskRunStatus(val label: String) {
    COMPLETED("Completed"),
    PARTIAL("Partial"),
    FAILED("Failed"),
    CANCELLED("Cancelled"),
    AWAITING_CONFIRMATION("Awaiting Confirmation")
}

enum class CoreVisualState(val label: String) {
    IDLE("STANDBY"),
    LISTENING("LISTENING"),
    THINKING("ANALYZING"),
    SPEAKING("RESPONDING"),
    EXECUTING("EXECUTING"),
    ERROR("ALERT"),
    OFFLINE("OFFLINE")
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val preferredLanguage: String = PreferredLanguage.AUTO.name,
    val personalityMode: String = PersonalityMode.JARVIS_CALM.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MemoryEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = MemoryCategory.GENERAL.name,
    val title: String = "",
    val content: String = "",
    val approved: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun categoryEnum(): MemoryCategory = safeEnumOf(category, MemoryCategory.GENERAL)

    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "category" to categoryEnum().name,
        "title" to title.trim().take(120),
        "content" to content.trim().take(1000),
        "approved" to approved,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class ConversationMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sender: String = MessageSender.USER.name,
    val text: String = "",
    val intentCategory: String = IntentCategory.CONVERSATION.name,
    val planStepsSummary: String? = null,
    val sourcesSummary: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun senderEnum(): MessageSender = safeEnumOf(sender, MessageSender.USER)
    fun intentEnum(): IntentCategory = safeEnumOf(intentCategory, IntentCategory.CONVERSATION)

    fun toCreateMap(uid: String): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "userId" to uid,
            "sender" to senderEnum().name,
            "text" to text.trim().take(4000),
            "intentCategory" to intentEnum().name,
            "planStepsSummary" to planStepsSummary?.trim()?.takeIf { it.isNotEmpty() }?.take(2000),
            "sourcesSummary" to sourcesSummary?.trim()?.takeIf { it.isNotEmpty() }?.take(1000),
            "createdAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class ProductivityItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val kind: String = ProductivityKind.TASK.name,
    val title: String = "",
    val details: String = "",
    val dueLabel: String? = null,
    val completed: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun kindEnum(): ProductivityKind = safeEnumOf(kind, ProductivityKind.TASK)

    fun toCreateMap(uid: String): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "userId" to uid,
            "kind" to kindEnum().name,
            "title" to title.trim().take(150),
            "details" to details.trim().take(2000),
            "dueLabel" to dueLabel?.trim()?.takeIf { it.isNotEmpty() }?.take(80),
            "completed" to completed,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class AutomationRoutine(
    @DocumentId val id: String = "",
    val userId: String = "",
    val triggerPhrase: String = "",
    val description: String = "",
    val actions: List<String> = emptyList(),
    val enabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> {
        val safeActions = actions.map { it.trim() }.filter { it.isNotEmpty() }.take(10)
            .ifEmpty { listOf("DEVICE_INFO") }
        return mapOf(
            "userId" to uid,
            "triggerPhrase" to triggerPhrase.trim().take(100),
            "description" to description.trim().take(300),
            "actions" to safeActions,
            "enabled" to enabled,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }
}

@Keep
@IgnoreExtraProperties
data class TaskRunLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val objective: String = "",
    val status: String = TaskRunStatus.COMPLETED.name,
    val stepsSummary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun statusEnum(): TaskRunStatus = safeEnumOf(status, TaskRunStatus.COMPLETED)

    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "objective" to objective.trim().take(300),
        "status" to statusEnum().name,
        "stepsSummary" to stepsSummary.trim().take(2000).ifEmpty { "Executed" },
        "createdAt" to FieldValue.serverTimestamp()
    )
}

// Runtime Execution & Agent Models
enum class AgentActionType {
    NONE,
    SEARCH_WEB,
    GET_WEATHER,
    DEVICE_INFO,
    OPEN_APP,
    OPEN_SETTINGS,
    OPEN_WEBSITE,
    MEDIA_CONTROL,
    CREATE_REMINDER,
    CREATE_NOTE,
    CREATE_TASK,
    SET_ALARM,
    CREATE_CALENDAR_EVENT,
    PREPARE_CALL,
    PREPARE_SMS,
    OPEN_WHATSAPP,
    READ_NOTIFICATIONS,
    READ_CLIPBOARD,
    ACCESSIBILITY_GLOBAL_ACTION,
    SAVE_MEMORY,
    CALCULATE
}

enum class StepExecutionStatus {
    PENDING,
    RUNNING,
    SUCCEEDED,
    FAILED,
    AWAITING_CONFIRMATION,
    SKIPPED
}

data class PlannedStep(
    val id: String,
    val title: String,
    val actionType: AgentActionType,
    val target: String = "",
    val secondaryArg: String = "",
    val sensitive: Boolean = false,
    val status: StepExecutionStatus = StepExecutionStatus.PENDING,
    val resultDetail: String = ""
)

data class AgentPlan(
    val intentCategory: IntentCategory,
    val objective: String,
    val steps: List<PlannedStep>,
    val directReplyHint: String = "",
    val suggestedMemoryTitle: String? = null,
    val suggestedMemoryContent: String? = null,
    val suggestedMemoryCategory: MemoryCategory? = null
)

data class PendingSensitiveAction(
    val id: String,
    val title: String,
    val description: String,
    val step: PlannedStep,
    val remainingSteps: List<PlannedStep>,
    val objective: String
)

data class DeviceTelemetry(
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val deviceModel: String = "",
    val androidVersion: String = "",
    val availableStorageGb: Double = 0.0,
    val totalStorageGb: Double = 0.0,
    val availableRamMb: Long = 0L,
    val totalRamMb: Long = 0L,
    val isOnline: Boolean = true,
    val networkTransport: String = "Offline",
    val dateTimeFormatted: String = ""
)

data class InstalledAppInfo(
    val appName: String,
    val packageName: String
)

data class CapturedNotification(
    val id: String,
    val appName: String,
    val packageName: String,
    val title: String,
    val text: String,
    val timestampMillis: Long
)

data class WebSearchResult(
    val title: String,
    val snippet: String,
    val url: String,
    val source: String
)
