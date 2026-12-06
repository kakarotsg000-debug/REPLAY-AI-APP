package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ReplayRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun <T> observeSubcollection(
        userId: String,
        collection: String,
        orderField: String = "createdAt",
        descending: Boolean = true,
        mapper: (DocumentSnapshot) -> T?
    ): Flow<List<T>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch for $collection" }
        val path = "users/$uid/$collection"
        val direction = if (descending) Query.Direction.DESCENDING else Query.Direction.ASCENDING
        emitAll(
            db.collection("users").document(uid).collection(collection)
                .orderBy(orderField, direction)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull(mapper)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMemories(userId: String): Flow<List<MemoryEntry>> =
        observeSubcollection(userId, "memories") { doc ->
            doc.toObject(MemoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }

    fun observeMessages(userId: String): Flow<List<ConversationMessage>> =
        observeSubcollection(userId, "messages", descending = false) { doc ->
            doc.toObject(ConversationMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }

    fun observeProductivity(userId: String): Flow<List<ProductivityItem>> =
        observeSubcollection(userId, "productivity") { doc ->
            doc.toObject(ProductivityItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }

    fun observeRoutines(userId: String): Flow<List<AutomationRoutine>> =
        observeSubcollection(userId, "routines") { doc ->
            doc.toObject(AutomationRoutine::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }

    fun observeTaskLogs(userId: String): Flow<List<TaskRunLog>> =
        observeSubcollection(userId, "task_logs") { doc ->
            doc.toObject(TaskRunLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }

    suspend fun ensureUserProfile(
        displayName: String,
        preferredLanguage: PreferredLanguage,
        personalityMode: PersonalityMode
    ): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            path = docRef.path
            val snapshot = docRef.get().await()
            val safeName = displayName.trim().ifBlank { "Commander" }.take(60)
            if (!snapshot.exists()) {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to safeName,
                        "preferredLanguage" to preferredLanguage.name,
                        "personalityMode" to personalityMode.name,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "displayName" to safeName,
                        "preferredLanguage" to preferredLanguage.name,
                        "personalityMode" to personalityMode.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun addMemory(
        title: String,
        content: String,
        category: MemoryCategory,
        approved: Boolean = true
    ): Result<Unit> {
        var path = "users/unknown/memories"
        return try {
            val uid = requireUserId()
            require(title.trim().isNotEmpty()) { "Memory title cannot be empty" }
            require(content.trim().isNotEmpty()) { "Memory content cannot be empty" }
            val docRef = db.collection("users").document(uid).collection("memories").document()
            path = docRef.path
            val entry = MemoryEntry(
                userId = uid,
                category = category.name,
                title = title,
                content = content,
                approved = approved
            )
            docRef.set(entry.toCreateMap(uid)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateMemory(
        memoryId: String,
        title: String,
        content: String,
        category: MemoryCategory,
        approved: Boolean
    ): Result<Unit> {
        var path = "users/unknown/memories/$memoryId"
        return try {
            val uid = requireUserId()
            require(memoryId.isNotBlank()) { "Memory ID must not be blank" }
            require(title.trim().isNotEmpty()) { "Memory title cannot be empty" }
            require(content.trim().isNotEmpty()) { "Memory content cannot be empty" }
            val docRef = db.collection("users").document(uid).collection("memories").document(memoryId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "title" to title.trim().take(120),
                    "content" to content.trim().take(1000),
                    "category" to category.name,
                    "approved" to approved,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMemory(memoryId: String): Result<Unit> =
        deleteSubdocument("memories", memoryId)

    suspend fun clearAllMemories(): Result<Unit> =
        clearSubcollection("memories")

    suspend fun addMessage(
        sender: MessageSender,
        text: String,
        intentCategory: IntentCategory,
        planStepsSummary: String? = null,
        sourcesSummary: String? = null
    ): Result<Unit> {
        var path = "users/unknown/messages"
        return try {
            val uid = requireUserId()
            val safeText = text.trim().ifBlank { return Result.success(Unit) }
            val docRef = db.collection("users").document(uid).collection("messages").document()
            path = docRef.path
            val msg = ConversationMessage(
                userId = uid,
                sender = sender.name,
                text = safeText,
                intentCategory = intentCategory.name,
                planStepsSummary = planStepsSummary,
                sourcesSummary = sourcesSummary
            )
            docRef.set(msg.toCreateMap(uid)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun clearConversationHistory(): Result<Unit> =
        clearSubcollection("messages")

    suspend fun addProductivityItem(
        kind: ProductivityKind,
        title: String,
        details: String,
        dueLabel: String? = null
    ): Result<Unit> {
        var path = "users/unknown/productivity"
        return try {
            val uid = requireUserId()
            require(title.trim().isNotEmpty()) { "Title cannot be empty" }
            val docRef = db.collection("users").document(uid).collection("productivity").document()
            path = docRef.path
            val item = ProductivityItem(
                userId = uid,
                kind = kind.name,
                title = title,
                details = details,
                dueLabel = dueLabel,
                completed = false
            )
            docRef.set(item.toCreateMap(uid)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleProductivityCompleted(itemId: String, completed: Boolean): Result<Unit> {
        var path = "users/unknown/productivity/$itemId"
        return try {
            val uid = requireUserId()
            require(itemId.isNotBlank())
            val docRef = db.collection("users").document(uid).collection("productivity").document(itemId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "completed" to completed,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteProductivityItem(itemId: String): Result<Unit> =
        deleteSubdocument("productivity", itemId)

    suspend fun addRoutine(
        triggerPhrase: String,
        description: String,
        actions: List<String>
    ): Result<Unit> {
        var path = "users/unknown/routines"
        return try {
            val uid = requireUserId()
            require(triggerPhrase.trim().isNotEmpty()) { "Trigger phrase cannot be empty" }
            val docRef = db.collection("users").document(uid).collection("routines").document()
            path = docRef.path
            val routine = AutomationRoutine(
                userId = uid,
                triggerPhrase = triggerPhrase,
                description = description.ifBlank { triggerPhrase },
                actions = actions,
                enabled = true
            )
            docRef.set(routine.toCreateMap(uid)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleRoutineEnabled(routineId: String, enabled: Boolean): Result<Unit> {
        var path = "users/unknown/routines/$routineId"
        return try {
            val uid = requireUserId()
            require(routineId.isNotBlank())
            val docRef = db.collection("users").document(uid).collection("routines").document(routineId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "enabled" to enabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteRoutine(routineId: String): Result<Unit> =
        deleteSubdocument("routines", routineId)

    suspend fun addTaskLog(
        objective: String,
        status: TaskRunStatus,
        stepsSummary: String
    ): Result<Unit> {
        var path = "users/unknown/task_logs"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("task_logs").document()
            path = docRef.path
            val log = TaskRunLog(
                userId = uid,
                objective = objective.ifBlank { "Assistant command" },
                status = status.name,
                stepsSummary = stepsSummary
            )
            docRef.set(log.toCreateMap(uid)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    private suspend fun deleteSubdocument(collection: String, docId: String): Result<Unit> {
        var path = "users/unknown/$collection/$docId"
        return try {
            val uid = requireUserId()
            require(docId.isNotBlank()) { "Document ID cannot be blank" }
            val docRef = db.collection("users").document(uid).collection(collection).document(docId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private suspend fun clearSubcollection(collection: String): Result<Unit> {
        var path = "users/unknown/$collection"
        return try {
            val uid = requireUserId()
            val colRef = db.collection("users").document(uid).collection(collection)
            path = colRef.path
            val snapshot = colRef.get().await()
            if (snapshot.isEmpty) return Result.success(Unit)
            snapshot.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc -> batch.delete(doc.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
