package com.example.ui.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiIntent
import com.example.data.ai.RisitiAiService
import com.example.data.model.ChatMessage
import com.example.data.model.CustomerContact
import com.example.data.model.EntryKind
import com.example.data.model.LedgerEntry
import com.example.data.model.MonthlySummaryStats
import com.example.data.model.PaymentMethod
import com.example.data.model.PendingChatDraft
import com.example.data.model.ShopProfile
import com.example.data.model.UiState
import com.example.data.model.computeCustomerBalances
import com.example.data.model.normalizeCustomerKey
import com.example.data.repository.RisitiRepository
import com.example.util.CurrencyFormatter
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

sealed interface SummaryGenerationState {
    data object Idle : SummaryGenerationState
    data object Loading : SummaryGenerationState
    data class Streaming(val text: String) : SummaryGenerationState
    data class Success(val text: String) : SummaryGenerationState
    data class Error(val message: String) : SummaryGenerationState
}

class RisitiViewModel(
    private val repository: RisitiRepository,
    private val aiService: RisitiAiService,
    private val currentUserId: String,
    defaultShopName: String
) : ViewModel() {

    val shopProfileState: StateFlow<UiState<ShopProfile?>> = repository.observeShopProfile(currentUserId)
        .map<ShopProfile?, UiState<ShopProfile?>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreErrorOrRethrow(error)
            Log.w(TAG, "Error observing shop profile", root)
            emit(UiState.Error(root.message ?: "Failed to load shop profile"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val entriesState: StateFlow<UiState<List<LedgerEntry>>> = repository.observeEntries(currentUserId)
        .map<List<LedgerEntry>, UiState<List<LedgerEntry>>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreErrorOrRethrow(error)
            Log.w(TAG, "Error observing ledger entries", root)
            emit(UiState.Error(root.message ?: "Failed to load ledger entries"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val messagesState: StateFlow<UiState<List<ChatMessage>>> = repository.observeMessages(currentUserId)
        .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreErrorOrRethrow(error)
            Log.w(TAG, "Error observing chat messages", root)
            emit(UiState.Error(root.message ?: "Failed to load messages"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val customerPhonesByKey: StateFlow<Map<String, String>> = repository.observeCustomerContacts(currentUserId)
        .map { contacts ->
            contacts.associate {
                normalizeCustomerKey(it.customerKey.ifBlank { it.customerName }) to it.phoneNumber
            }
        }
        .catch { error ->
            val root = unwrapFirestoreErrorOrRethrow(error)
            Log.w(TAG, "Error observing customer contacts", root)
            emit(emptyMap())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyMap()
        )

    private val _isProcessingAi = MutableStateFlow(false)
    val isProcessingAi: StateFlow<Boolean> = _isProcessingAi.asStateFlow()

    private val _aiError = MutableStateFlow<String?>(null)
    val aiError: StateFlow<String?> = _aiError.asStateFlow()

    private val _actionFeedback = MutableStateFlow<String?>(null)
    val actionFeedback: StateFlow<String?> = _actionFeedback.asStateFlow()

    private val _summaryGenerationState = MutableStateFlow<SummaryGenerationState>(SummaryGenerationState.Idle)
    val summaryGenerationState: StateFlow<SummaryGenerationState> = _summaryGenerationState.asStateFlow()

    private val _pendingDraft = MutableStateFlow<PendingChatDraft?>(null)
    val pendingDraft: StateFlow<PendingChatDraft?> = _pendingDraft.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureShopProfile(currentUserId, defaultShopName)
                .onFailure { err ->
                    _actionFeedback.value = err.localizedMessage ?: "Failed to initialize shop profile"
                }
        }
    }

    private fun unwrapFirestoreErrorOrRethrow(error: Throwable): Throwable {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        return firestoreError ?: error
    }

    fun clearAiError() {
        _aiError.value = null
    }

    fun clearActionFeedback() {
        _actionFeedback.value = null
    }

    fun confirmPendingDraft(draft: PendingChatDraft) {
        val amountMinor = (draft.amountMajor * 100.0).roundToLong()
        if (amountMinor <= 0L) {
            _actionFeedback.value = "Tap Edit to enter an amount first"
            return
        }
        viewModelScope.launch {
            val shop = (shopProfileState.value as? UiState.Success)?.data
            val nextNo = shop?.nextReceiptNo ?: 1L
            val formatted = CurrencyFormatter.formatAmount(amountMinor, draft.currency)
            repository.commitEntryWithOptionalBotReply(
                userId = currentUserId,
                kind = draft.kind,
                amountMinor = amountMinor,
                currency = draft.currency,
                paymentMethod = draft.paymentMethod,
                customerName = draft.customerName,
                itemsSummary = draft.itemsSummary,
                lines = draft.lines,
                sourceText = draft.sourceText,
                receiptNo = nextNo,
                botReplyText = "Confirmed ${draft.itemsSummary} ($formatted)."
            ).onSuccess {
                _pendingDraft.value = null
                _actionFeedback.value = "Saved ${draft.kind.displayLabel}: $formatted"
            }.onFailure { err ->
                _actionFeedback.value = err.localizedMessage ?: "Failed to save draft"
            }
        }
    }

    fun confirmEditedDraft(
        draft: PendingChatDraft,
        kind: EntryKind,
        amountMajor: Double,
        paymentMethod: PaymentMethod,
        customerName: String?,
        itemsSummary: String
    ) {
        val amountMinor = (amountMajor * 100.0).roundToLong()
        if (amountMinor <= 0L || itemsSummary.isBlank()) {
            _actionFeedback.value = "Please enter a description and valid amount"
            return
        }
        viewModelScope.launch {
            val shop = (shopProfileState.value as? UiState.Success)?.data
            val nextNo = shop?.nextReceiptNo ?: 1L
            val cleanSummary = itemsSummary.trim()
            val formatted = CurrencyFormatter.formatAmount(amountMinor, draft.currency)
            repository.commitEntryWithOptionalBotReply(
                userId = currentUserId,
                kind = kind,
                amountMinor = amountMinor,
                currency = draft.currency,
                paymentMethod = paymentMethod,
                customerName = customerName,
                itemsSummary = cleanSummary,
                lines = listOf("$cleanSummary — $formatted"),
                sourceText = draft.sourceText,
                receiptNo = nextNo,
                botReplyText = "Saved $cleanSummary ($formatted via ${paymentMethod.displayLabel})."
            ).onSuccess {
                _pendingDraft.value = null
                _actionFeedback.value = "Saved ${kind.displayLabel}: $formatted"
            }.onFailure { err ->
                _actionFeedback.value = err.localizedMessage ?: "Failed to save edited draft"
            }
        }
    }

    fun cancelPendingDraft() {
        _pendingDraft.value = null
        _actionFeedback.value = "Draft cancelled"
    }

    fun sendBookkeepingInput(
        userText: String,
        audioBytes: ByteArray? = null,
        audioDurationSec: Long? = null,
        imageBitmap: Bitmap? = null
    ) {
        val trimmedText = userText.trim()
        if (trimmedText.isEmpty() && audioBytes == null && imageBitmap == null) return
        if (_isProcessingAi.value) return

        viewModelScope.launch {
            _isProcessingAi.value = true
            _aiError.value = null
            _pendingDraft.value = null
            try {
                val shop = (shopProfileState.value as? UiState.Success)?.data
                val defaultCurrency = shop?.currency ?: "KES"
                val nextReceiptNo = shop?.nextReceiptNo ?: 1L
                val entries = (entriesState.value as? UiState.Success)?.data.orEmpty()
                val activeEntries = entries.filter { it.isActive }
                val knownCustomers = activeEntries.mapNotNull { it.customerName }.distinct()

                val inputType = when {
                    audioBytes != null -> "voice"
                    imageBitmap != null -> "image"
                    else -> "text"
                }
                val displayUserMsg = when {
                    audioBytes != null -> "Voice note (${audioDurationSec ?: 1}s)${if (trimmedText.isNotEmpty()) ": $trimmedText" else ""}"
                    imageBitmap != null -> "Receipt photo${if (trimmedText.isNotEmpty()) ": $trimmedText" else ""}"
                    else -> trimmedText
                }

                repository.addChatMessage(
                    userId = currentUserId,
                    sender = "user",
                    inputType = inputType,
                    text = displayUserMsg
                ).onFailure { err ->
                    _aiError.value = err.localizedMessage ?: "Could not save message"
                    return@launch
                }

                val ledgerContext = buildLedgerSnapshotSummary(activeEntries, defaultCurrency)

                val aiResult = aiService.parseBookkeepingInput(
                    userText = trimmedText,
                    defaultCurrency = defaultCurrency,
                    knownCustomers = knownCustomers,
                    ledgerContextSummary = ledgerContext,
                    audioBytes = audioBytes,
                    imageBitmap = imageBitmap
                )

                when (aiResult.intent) {
                    AiIntent.LOG_ENTRY, AiIntent.CLARIFY -> {
                        val amountMinor = (aiResult.amountMajor * 100.0).roundToLong()
                        val kind = EntryKind.fromRaw(aiResult.kind)
                        val payment = PaymentMethod.fromRaw(aiResult.paymentMethod)
                        val summary = aiResult.itemsSummary.ifBlank {
                            aiResult.transcriptOrOcr.ifBlank { kind.displayLabel }
                        }
                        val lines = aiResult.lines.ifEmpty {
                            if (amountMinor > 0L) {
                                listOf("$summary — ${CurrencyFormatter.formatAmount(amountMinor, aiResult.currency)}")
                            } else {
                                listOf(summary)
                            }
                        }
                        val source = aiResult.transcriptOrOcr.ifBlank { displayUserMsg }
                        val creditMissingCustomer = payment == PaymentMethod.CREDIT && aiResult.customerName.isNullOrBlank()
                        val hasTransactionDetails = aiResult.intent == AiIntent.LOG_ENTRY ||
                            amountMinor > 0L ||
                            aiResult.itemsSummary.isNotBlank() ||
                            !aiResult.customerName.isNullOrBlank()

                        val shouldAskConfirmation = hasTransactionDetails && (
                            aiResult.intent == AiIntent.CLARIFY ||
                                aiResult.needsConfirmation ||
                                amountMinor <= 0L ||
                                creditMissingCustomer
                            )

                        if (shouldAskConfirmation) {
                            val promptText = buildString {
                                if (inputType != "text" && aiResult.transcriptOrOcr.isNotBlank()) {
                                    appendLine("Heard: \"${aiResult.transcriptOrOcr}\"")
                                }
                                append(
                                    aiResult.replyMessage.ifBlank {
                                        if (amountMinor <= 0L) {
                                            "I caught \"$summary\", tap Edit below to enter the amount."
                                        } else {
                                            "Please review and confirm this entry before saving."
                                        }
                                    }
                                )
                            }
                            repository.addChatMessage(
                                userId = currentUserId,
                                sender = "bot",
                                inputType = "text",
                                text = promptText
                            ).onSuccess { botMsgId ->
                                val reason = aiResult.uncertaintyReason ?: when {
                                    amountMinor <= 0L -> "Missing amount"
                                    creditMissingCustomer -> "Customer name needed for credit"
                                    else -> "Please verify details"
                                }
                                _pendingDraft.value = PendingChatDraft(
                                    botMessageId = botMsgId,
                                    kind = kind,
                                    amountMajor = aiResult.amountMajor.coerceAtLeast(0.0),
                                    currency = aiResult.currency,
                                    paymentMethod = payment,
                                    customerName = aiResult.customerName,
                                    itemsSummary = summary,
                                    lines = lines,
                                    sourceText = source,
                                    reason = reason
                                )
                            }.onFailure { err ->
                                _aiError.value = err.localizedMessage ?: "Failed to save bot reply"
                            }
                        } else if (amountMinor > 0L) {
                            val botReply = buildString {
                                if (inputType != "text" && aiResult.transcriptOrOcr.isNotBlank()) {
                                    appendLine("Heard: \"${aiResult.transcriptOrOcr}\"")
                                }
                                append(aiResult.replyMessage)
                            }

                            repository.commitEntryWithOptionalBotReply(
                                userId = currentUserId,
                                kind = kind,
                                amountMinor = amountMinor,
                                currency = aiResult.currency,
                                paymentMethod = payment,
                                customerName = aiResult.customerName,
                                itemsSummary = summary,
                                lines = lines,
                                sourceText = source,
                                receiptNo = nextReceiptNo,
                                botReplyText = botReply
                            ).onFailure { err ->
                                _aiError.value = err.localizedMessage ?: "Failed to log entry to Firestore"
                            }
                        } else {
                            repository.addChatMessage(
                                userId = currentUserId,
                                sender = "bot",
                                inputType = "text",
                                text = aiResult.replyMessage.ifBlank {
                                    "Could you share the amount and item details?"
                                }
                            ).onFailure { err ->
                                _aiError.value = err.localizedMessage ?: "Failed to save bot reply"
                            }
                        }
                    }

                    AiIntent.UNDO_LAST -> {
                        val latestActive = activeEntries.firstOrNull()
                        if (latestActive == null) {
                            repository.addChatMessage(
                                userId = currentUserId,
                                sender = "bot",
                                inputType = "text",
                                text = "There are no active entries left to undo."
                            )
                        } else {
                            repository.reverseEntry(currentUserId, latestActive, nextReceiptNo)
                                .onSuccess {
                                    repository.addChatMessage(
                                        userId = currentUserId,
                                        sender = "bot",
                                        inputType = "text",
                                        text = "Reversed ${CurrencyFormatter.formatReceiptNumber(latestActive.receiptNo)} (${latestActive.itemsSummary}, ${CurrencyFormatter.formatAmount(latestActive.amountMinor, latestActive.currency)})."
                                    )
                                }
                                .onFailure { err ->
                                    _aiError.value = err.localizedMessage ?: "Failed to undo entry"
                                }
                        }
                    }

                    AiIntent.QUERY_SUMMARY, AiIntent.CHAT -> {
                        val reply = buildString {
                            if (inputType != "text" && aiResult.transcriptOrOcr.isNotBlank()) {
                                appendLine("Heard: \"${aiResult.transcriptOrOcr}\"")
                            }
                            append(aiResult.replyMessage)
                        }
                        repository.addChatMessage(
                            userId = currentUserId,
                            sender = "bot",
                            inputType = "text",
                            text = reply
                        ).onFailure { err ->
                            _aiError.value = err.localizedMessage ?: "Failed to save bot reply"
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI bookkeeping request timed out", e)
                _aiError.value = "AI assistant timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI bookkeeping request failed", e)
                _aiError.value = e.localizedMessage ?: "Failed to process message with Gemini."
            } finally {
                _isProcessingAi.value = false
            }
        }
    }

    fun undoEntry(entry: LedgerEntry) {
        viewModelScope.launch {
            val shop = (shopProfileState.value as? UiState.Success)?.data
            val nextNo = shop?.nextReceiptNo ?: 1L
            repository.reverseEntry(currentUserId, entry, nextNo)
                .onSuccess {
                    _actionFeedback.value = "Reversed ${CurrencyFormatter.formatReceiptNumber(entry.receiptNo)}"
                }
                .onFailure { err ->
                    _actionFeedback.value = err.localizedMessage ?: "Failed to reverse entry"
                }
        }
    }

    fun markEntryPaid(entry: LedgerEntry, paymentMethod: PaymentMethod) {
        viewModelScope.launch {
            repository.markEntryPaid(currentUserId, entry.id, paymentMethod)
                .onSuccess {
                    _actionFeedback.value = "Marked ${CurrencyFormatter.formatReceiptNumber(entry.receiptNo)} paid via ${paymentMethod.displayLabel}"
                }
                .onFailure { err ->
                    _actionFeedback.value = err.localizedMessage ?: "Failed to update payment status"
                }
        }
    }

    fun recordDebtPayment(
        customerName: String,
        amountMajor: Double,
        paymentMethod: PaymentMethod
    ) {
        val amountMinor = (amountMajor * 100.0).roundToLong()
        if (amountMinor <= 0L) {
            _actionFeedback.value = "Enter an amount greater than 0"
            return
        }
        viewModelScope.launch {
            val shop = (shopProfileState.value as? UiState.Success)?.data
            val currency = shop?.currency ?: "KES"
            val nextNo = shop?.nextReceiptNo ?: 1L
            val formatted = CurrencyFormatter.formatAmount(amountMinor, currency)
            repository.commitEntryWithOptionalBotReply(
                userId = currentUserId,
                kind = EntryKind.PAYMENT_IN,
                amountMinor = amountMinor,
                currency = currency,
                paymentMethod = paymentMethod,
                customerName = customerName,
                itemsSummary = "Credit repayment from $customerName",
                lines = listOf("Debt payment - $formatted"),
                sourceText = "$customerName paid $amountMajor ${paymentMethod.rawValue}",
                receiptNo = nextNo,
                botReplyText = "Recorded payment of $formatted from $customerName via ${paymentMethod.displayLabel}."
            ).onSuccess {
                _actionFeedback.value = "Recorded payment from $customerName"
            }.onFailure { err ->
                _actionFeedback.value = err.localizedMessage ?: "Failed to record payment"
            }
        }
    }

    fun addManualEntry(
        kind: EntryKind,
        amountMajor: Double,
        paymentMethod: PaymentMethod,
        customerName: String?,
        itemsSummary: String
    ) {
        val amountMinor = (amountMajor * 100.0).roundToLong()
        if (amountMinor <= 0L || itemsSummary.isBlank()) {
            _actionFeedback.value = "Please enter an item description and valid amount"
            return
        }
        viewModelScope.launch {
            val shop = (shopProfileState.value as? UiState.Success)?.data
            val currency = shop?.currency ?: "KES"
            val nextNo = shop?.nextReceiptNo ?: 1L
            val cleanSummary = itemsSummary.trim()
            val formatted = CurrencyFormatter.formatAmount(amountMinor, currency)
            repository.commitEntryWithOptionalBotReply(
                userId = currentUserId,
                kind = kind,
                amountMinor = amountMinor,
                currency = currency,
                paymentMethod = paymentMethod,
                customerName = customerName,
                itemsSummary = cleanSummary,
                lines = listOf("$cleanSummary - $formatted"),
                sourceText = "Manual: $cleanSummary $amountMajor ${paymentMethod.rawValue}",
                receiptNo = nextNo
            ).onSuccess {
                _actionFeedback.value = "Saved ${kind.displayLabel}: $formatted"
            }.onFailure { err ->
                _actionFeedback.value = err.localizedMessage ?: "Failed to save entry"
            }
        }
    }

    fun updateEntry(
        entryId: String,
        kind: EntryKind,
        amountMajor: Double,
        paymentMethod: PaymentMethod,
        customerName: String?,
        itemsSummary: String
    ) {
        val amountMinor = (amountMajor * 100.0).roundToLong()
        if (amountMinor <= 0L || itemsSummary.isBlank()) {
            _actionFeedback.value = "Please enter a valid amount and description"
            return
        }
        viewModelScope.launch {
            repository.updateEntry(
                userId = currentUserId,
                entryId = entryId,
                kind = kind,
                amountMinor = amountMinor,
                paymentMethod = paymentMethod,
                customerName = customerName,
                itemsSummary = itemsSummary
            ).onSuccess {
                _actionFeedback.value = "Entry updated"
            }.onFailure { err ->
                _actionFeedback.value = err.localizedMessage ?: "Failed to update entry"
            }
        }
    }

    fun deleteEntry(entryId: String) {
        viewModelScope.launch {
            repository.deleteEntry(currentUserId, entryId)
                .onSuccess { _actionFeedback.value = "Entry deleted" }
                .onFailure { err -> _actionFeedback.value = err.localizedMessage ?: "Failed to delete entry" }
        }
    }

    fun updateShopProfile(shopName: String, place: String, currency: String) {
        viewModelScope.launch {
            repository.updateShopProfile(currentUserId, shopName, place, currency)
                .onSuccess { _actionFeedback.value = "Shop settings saved" }
                .onFailure { err -> _actionFeedback.value = err.localizedMessage ?: "Failed to save shop settings" }
        }
    }

    fun saveCustomerPhone(customerName: String, phoneNumber: String) {
        viewModelScope.launch {
            repository.upsertCustomerPhone(currentUserId, customerName, phoneNumber)
                .onSuccess { _actionFeedback.value = "Saved WhatsApp number for $customerName" }
                .onFailure { err -> _actionFeedback.value = err.localizedMessage ?: "Failed to save phone number" }
        }
    }

    fun deleteCustomerPhone(customerName: String) {
        viewModelScope.launch {
            repository.deleteCustomerPhone(currentUserId, customerName)
                .onSuccess { _actionFeedback.value = "Removed WhatsApp number for $customerName" }
                .onFailure { err -> _actionFeedback.value = err.localizedMessage ?: "Failed to remove phone number" }
        }
    }

    fun addQuickItem(name: String, priceMajor: Double, paymentMethod: PaymentMethod) {
        val cleanName = name.replace("|", " ").trim()
        if (cleanName.isEmpty() || priceMajor <= 0.0) {
            _actionFeedback.value = "Enter an item name and valid price"
            return
        }
        viewModelScope.launch {
            val existing = (shopProfileState.value as? UiState.Success)?.data?.quickItems.orEmpty()
            val serialized = com.example.data.model.QuickItem(
                raw = "",
                name = cleanName,
                priceMajor = priceMajor,
                paymentMethod = paymentMethod
            ).serialize()
            val updated = (listOf(serialized) + existing.filterNot { it == serialized }).take(12)
            repository.updateQuickItems(currentUserId, updated)
                .onSuccess { _actionFeedback.value = "Pinned quick item: $cleanName" }
                .onFailure { err -> _actionFeedback.value = err.localizedMessage ?: "Failed to save quick item" }
        }
    }

    fun removeQuickItem(rawItem: String) {
        viewModelScope.launch {
            val existing = (shopProfileState.value as? UiState.Success)?.data?.quickItems.orEmpty()
            val updated = existing.filterNot { it == rawItem }
            repository.updateQuickItems(currentUserId, updated)
                .onSuccess { _actionFeedback.value = "Removed quick item" }
                .onFailure { err -> _actionFeedback.value = err.localizedMessage ?: "Failed to remove quick item" }
        }
    }

    fun quickLogItem(item: com.example.data.model.QuickItem) {
        viewModelScope.launch {
            val shop = (shopProfileState.value as? UiState.Success)?.data
            val currency = shop?.currency ?: "KES"
            val nextNo = shop?.nextReceiptNo ?: 1L
            val amountMinor = (item.priceMajor * 100.0).roundToLong()
            val formatted = CurrencyFormatter.formatAmount(amountMinor, currency)
            val userText = "Quick sale: ${item.name}, $formatted (${item.paymentMethod.displayLabel})"

            repository.addChatMessage(
                userId = currentUserId,
                sender = "user",
                inputType = "text",
                text = userText
            ).onFailure { err ->
                _actionFeedback.value = err.localizedMessage ?: "Failed to log quick sale"
                return@launch
            }

            repository.commitEntryWithOptionalBotReply(
                userId = currentUserId,
                kind = EntryKind.SALE,
                amountMinor = amountMinor,
                currency = currency,
                paymentMethod = item.paymentMethod,
                customerName = null,
                itemsSummary = item.name,
                lines = listOf("${item.name} — $formatted"),
                sourceText = userText,
                receiptNo = nextNo,
                botReplyText = "Logged ${item.name} ($formatted via ${item.paymentMethod.displayLabel})."
            ).onFailure { err ->
                _actionFeedback.value = err.localizedMessage ?: "Failed to save quick sale"
            }
        }
    }

    fun generateMonthEndSummary(stats: MonthlySummaryStats) {
        viewModelScope.launch {
            val shop = (shopProfileState.value as? UiState.Success)?.data
            val shopName = shop?.shopName ?: "My Shop"
            val currency = shop?.currency ?: "KES"
            _summaryGenerationState.value = SummaryGenerationState.Loading
            try {
                var latestText = ""
                aiService.streamMonthEndSummary(shopName, currency, stats).collect { chunk ->
                    latestText = chunk
                    _summaryGenerationState.value = SummaryGenerationState.Streaming(chunk)
                }
                if (latestText.isNotBlank()) {
                    _summaryGenerationState.value = SummaryGenerationState.Success(latestText)
                } else {
                    _summaryGenerationState.value = SummaryGenerationState.Error("Summary returned empty.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Month-end summary timed out", e)
                _summaryGenerationState.value = SummaryGenerationState.Error("Summary timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Month-end summary failed", e)
                _summaryGenerationState.value = SummaryGenerationState.Error(
                    e.localizedMessage ?: "Failed to generate month-end summary."
                )
            }
        }
    }

    private fun buildLedgerSnapshotSummary(activeEntries: List<LedgerEntry>, currency: String): String {
        val totalSales = activeEntries.filter { it.entryKind == EntryKind.SALE }.sumOf { it.amountMinor }
        val totalExpenses = activeEntries.filter { it.entryKind == EntryKind.EXPENSE }.sumOf { it.amountMinor }
        val balances = computeCustomerBalances(activeEntries)
        val debtors = if (balances.isEmpty()) "None" else balances.take(10).joinToString("; ") {
            "${it.customerName}: ${CurrencyFormatter.formatAmount(it.owedMinor, currency)}"
        }
        val latest = activeEntries.firstOrNull()?.let {
            "${CurrencyFormatter.formatReceiptNumber(it.receiptNo)} (${it.itemsSummary}, ${CurrencyFormatter.formatAmount(it.amountMinor, it.currency)})"
        } ?: "None"
        return """
            Active entries count: ${activeEntries.size}
            Total sales: ${CurrencyFormatter.formatAmount(totalSales, currency)}
            Total expenses: ${CurrencyFormatter.formatAmount(totalExpenses, currency)}
            Customers who owe money: $debtors
            Latest entry: $latest
        """.trimIndent()
    }

    private companion object {
        const val TAG = "RisitiViewModel"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
