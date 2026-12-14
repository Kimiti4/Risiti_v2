package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.ChatMessage
import com.example.data.model.CustomerContact
import com.example.data.model.EntryKind
import com.example.data.model.LedgerEntry
import com.example.data.model.PaymentMethod
import com.example.data.model.ShopProfile
import com.example.data.model.normalizeCustomerKey
import com.example.data.model.toCustomerDocId
import com.example.util.OperationType
import com.example.util.handleFirestoreError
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

class RisitiRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeShopProfile(userId: String): Flow<ShopProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed; refusing cross-user read." }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(ShopProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    handleFlowError(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeEntries(userId: String): Flow<List<LedgerEntry>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed; refusing cross-user read." }
        val path = "users/$uid/entries"
        emitAll(
            db.collection("users").document(uid).collection("entries")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(LedgerEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeMessages(userId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed; refusing cross-user read." }
        val path = "users/$uid/messages"
        emitAll(
            db.collection("users").document(uid).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeCustomerContacts(userId: String): Flow<List<CustomerContact>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed; refusing cross-user read." }
        val path = "users/$uid/customers"
        emitAll(
            db.collection("users").document(uid).collection("customers")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(CustomerContact::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    private fun handleFlowError(
        error: Throwable,
        operationType: OperationType,
        path: String,
        uid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }

    suspend fun ensureShopProfile(
        userId: String,
        defaultShopName: String
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val safeName = defaultShopName.trim().ifBlank { "My Shop" }.take(80)
                val payload = mapOf(
                    "userId" to uid,
                    "shopName" to safeName,
                    "place" to "Nairobi",
                    "currency" to "KES",
                    "nextReceiptNo" to 1L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateShopProfile(
        userId: String,
        shopName: String,
        place: String,
        currency: String
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val safeName = shopName.trim().take(80)
            require(safeName.isNotEmpty()) { "Shop name cannot be empty." }
            val safePlace = place.trim().take(60)
            val safeCurrency = currency.trim().uppercase().take(3).padEnd(3, 'S')
            require(safeCurrency.length == 3) { "Currency must be a 3-letter code." }

            db.collection("users").document(uid).update(
                mapOf(
                    "shopName" to safeName,
                    "place" to safePlace,
                    "currency" to safeCurrency,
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

    suspend fun updateQuickItems(
        userId: String,
        quickItems: List<String>
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val safeItems = quickItems
                .map { it.trim().take(80) }
                .filter { it.isNotEmpty() }
                .distinct()
                .take(12)

            db.collection("users").document(uid).update(
                mapOf(
                    "quickItems" to safeItems,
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

    suspend fun addChatMessage(
        userId: String,
        sender: String,
        inputType: String,
        text: String,
        linkedEntryId: String? = null,
        receiptNo: Long? = null
    ): Result<String> {
        val path = "users/$userId/messages"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val safeText = text.trim().take(2000)
            require(safeText.isNotEmpty()) { "Message cannot be empty." }

            val docRef = db.collection("users").document(uid).collection("messages").document()
            val payload = mapOf(
                "userId" to uid,
                "sender" to sender,
                "inputType" to inputType,
                "text" to safeText,
                "linkedEntryId" to linkedEntryId?.takeIf { it.isNotBlank() },
                "receiptNo" to receiptNo?.takeIf { it >= 1L },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun commitEntryWithOptionalBotReply(
        userId: String,
        kind: EntryKind,
        amountMinor: Long,
        currency: String,
        paymentMethod: PaymentMethod,
        customerName: String?,
        itemsSummary: String,
        lines: List<String>,
        sourceText: String,
        receiptNo: Long,
        botReplyText: String? = null
    ): Result<String> {
        val path = "users/$userId/entries"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(amountMinor in 1L..100_000_000_000L) { "Amount must be greater than zero." }
            val safeSummary = itemsSummary.trim().ifBlank { kind.displayLabel }.take(200)
            val safeSource = sourceText.trim().ifBlank { safeSummary }.take(500)
            val safeCustomer = customerName?.trim()?.takeIf { it.isNotEmpty() }?.take(80)
            val safeLines = lines.map { it.trim().take(180) }.filter { it.isNotEmpty() }.take(20)
            val safeCurrency = currency.trim().uppercase().take(3).ifBlank { "KES" }
            val safeReceiptNo = receiptNo.coerceIn(1L, 10_000_000L)

            val userRef = db.collection("users").document(uid)
            val entryRef = userRef.collection("entries").document()
            val batch = db.batch()

            val entryPayload = mapOf(
                "userId" to uid,
                "kind" to kind.rawValue,
                "amountMinor" to amountMinor,
                "currency" to safeCurrency,
                "paymentMethod" to paymentMethod.rawValue,
                "customerName" to safeCustomer,
                "itemsSummary" to safeSummary,
                "lines" to safeLines,
                "sourceText" to safeSource,
                "receiptNo" to safeReceiptNo,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            batch.set(entryRef, entryPayload)
            batch.update(
                userRef,
                mapOf(
                    "nextReceiptNo" to (safeReceiptNo + 1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            if (!botReplyText.isNullOrBlank()) {
                val msgRef = userRef.collection("messages").document()
                val msgPayload = mapOf(
                    "userId" to uid,
                    "sender" to "bot",
                    "inputType" to "text",
                    "text" to botReplyText.trim().take(2000),
                    "linkedEntryId" to entryRef.id,
                    "receiptNo" to safeReceiptNo,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.set(msgRef, msgPayload)
            }

            batch.commit().await()
            Result.success(entryRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun reverseEntry(
        userId: String,
        original: LedgerEntry,
        nextReceiptNo: Long
    ): Result<String> {
        val path = "users/$userId/entries/${original.id}"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(original.id.isNotBlank()) { "Entry ID required to reverse." }
            require(original.isActive) { "This entry has already been reversed." }

            val userRef = db.collection("users").document(uid)
            val origRef = userRef.collection("entries").document(original.id)
            val revRef = userRef.collection("entries").document()
            val safeReceiptNo = nextReceiptNo.coerceIn(1L, 10_000_000L)

            val batch = db.batch()
            val revPayload = mapOf(
                "userId" to uid,
                "kind" to original.kind,
                "amountMinor" to original.amountMinor,
                "currency" to original.currency,
                "paymentMethod" to original.paymentMethod,
                "customerName" to original.customerName?.takeIf { it.isNotBlank() },
                "itemsSummary" to "VOID: ${original.itemsSummary}".take(200),
                "lines" to listOf("Reversal of receipt #RST-${original.receiptNo.toString().padStart(4, '0')}"),
                "sourceText" to "Undo ${original.sourceText}".take(500),
                "receiptNo" to safeReceiptNo,
                "reversesId" to original.id,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            batch.set(revRef, revPayload)
            batch.update(
                origRef,
                mapOf(
                    "reversedByEntryId" to revRef.id,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                userRef,
                mapOf(
                    "nextReceiptNo" to (safeReceiptNo + 1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(revRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun markEntryPaid(
        userId: String,
        entryId: String,
        paymentMethod: PaymentMethod
    ): Result<Unit> {
        val path = "users/$userId/entries/$entryId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(entryId.isNotBlank()) { "Entry ID cannot be blank." }
            db.collection("users").document(uid).collection("entries").document(entryId)
                .update(
                    mapOf(
                        "paymentMethod" to paymentMethod.rawValue,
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

    suspend fun updateEntry(
        userId: String,
        entryId: String,
        kind: EntryKind,
        amountMinor: Long,
        paymentMethod: PaymentMethod,
        customerName: String?,
        itemsSummary: String
    ): Result<Unit> {
        val path = "users/$userId/entries/$entryId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(entryId.isNotBlank()) { "Entry ID cannot be blank." }
            require(amountMinor in 1L..100_000_000_000L) { "Amount must be greater than zero." }
            val safeSummary = itemsSummary.trim().take(200)
            require(safeSummary.isNotEmpty()) { "Description cannot be empty." }

            val updates = mutableMapOf<String, Any>(
                "kind" to kind.rawValue,
                "amountMinor" to amountMinor,
                "paymentMethod" to paymentMethod.rawValue,
                "itemsSummary" to safeSummary,
                "lines" to listOf(safeSummary),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val safeCustomer = customerName?.trim()?.takeIf { it.isNotEmpty() }?.take(80)
            if (safeCustomer != null) {
                updates["customerName"] = safeCustomer
            }

            db.collection("users").document(uid).collection("entries").document(entryId)
                .update(updates)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteEntry(userId: String, entryId: String): Result<Unit> {
        val path = "users/$userId/entries/$entryId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(entryId.isNotBlank()) { "Entry ID cannot be blank." }
            db.collection("users").document(uid).collection("entries").document(entryId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertCustomerPhone(
        userId: String,
        customerName: String,
        phoneNumber: String
    ): Result<Unit> {
        val cleanName = customerName.trim().take(80)
        val cleanKey = normalizeCustomerKey(cleanName).take(80)
        val docId = toCustomerDocId(cleanName)
        val path = "users/$userId/customers/$docId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(cleanName.isNotEmpty() && cleanKey.isNotEmpty()) { "Customer name cannot be empty." }
            val safePhone = phoneNumber.trim().take(24)
            require(safePhone.count { it.isDigit() } >= 6 && safePhone.length >= 6) {
                "Enter a valid phone number (at least 6 digits)."
            }

            val docRef = db.collection("users").document(uid).collection("customers").document(docId)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "customerKey" to cleanKey,
                        "customerName" to cleanName,
                        "phoneNumber" to safePhone,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "customerKey" to cleanKey,
                        "customerName" to cleanName,
                        "phoneNumber" to safePhone,
                        "createdAt" to FieldValue.serverTimestamp(),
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

    suspend fun deleteCustomerPhone(
        userId: String,
        customerName: String
    ): Result<Unit> {
        val docId = toCustomerDocId(customerName)
        val path = "users/$userId/customers/$docId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            db.collection("users").document(uid).collection("customers").document(docId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
