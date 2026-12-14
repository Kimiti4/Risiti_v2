package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.MonthlySummaryStats
import com.example.util.CurrencyFormatter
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
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "RisitiAiService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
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
    "deadline exceeded",
)

enum class AiIntent {
    LOG_ENTRY,
    UNDO_LAST,
    QUERY_SUMMARY,
    CLARIFY,
    CHAT;

    companion object {
        fun fromRaw(raw: String): AiIntent =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: CHAT
    }
}

data class AiBookkeepingResult(
    val intent: AiIntent,
    val kind: String,
    val amountMajor: Double,
    val currency: String,
    val paymentMethod: String,
    val customerName: String?,
    val itemsSummary: String,
    val lines: List<String>,
    val transcriptOrOcr: String,
    val replyMessage: String,
    val needsConfirmation: Boolean = false,
    val uncertaintyReason: String? = null
)

class RisitiAiService {

    private val parserSchema = Schema.obj(
        properties = mapOf(
            "intent" to Schema.enumeration(
                values = listOf("LOG_ENTRY", "UNDO_LAST", "QUERY_SUMMARY", "CLARIFY", "CHAT"),
                description = "LOG_ENTRY when logging a sale, expense, or debt payment; UNDO_LAST when user asks to undo/reverse the last entry; QUERY_SUMMARY when user asks about totals or who owes money; CLARIFY when an amount is missing or unclear; CHAT for greetings/help."
            ),
            "kind" to Schema.enumeration(
                values = listOf("sale", "expense", "payment_in"),
                description = "sale for goods/services sold; expense for stock purchases, rent, transport, bills; payment_in when a customer pays back an existing debt."
            ),
            "amountMajor" to Schema.double(
                description = "Numeric total amount in major currency units (e.g., 4500.0 for 4,500). 0.0 if not applicable or missing."
            ),
            "currency" to Schema.string(
                description = "3-letter currency code such as KES, USD, TZS, UGX."
            ),
            "paymentMethod" to Schema.enumeration(
                values = listOf("mpesa", "cash", "credit", "bank", "other"),
                description = "Payment channel. Use credit if sold on credit/deni/pay later/owes."
            ),
            "customerName" to Schema.string(
                description = "Customer or supplier name if mentioned (e.g. Mama Njeri), empty string if none.",
                nullable = true
            ),
            "itemsSummary" to Schema.string(
                description = "Concise summary of items or expense purpose (e.g. 3 sacks of flour)."
            ),
            "lines" to Schema.array(
                items = Schema.string(),
                description = "1 to 5 clean itemized receipt lines."
            ),
            "transcriptOrOcr" to Schema.string(
                description = "Verbatim transcript if audio was sent, or concise summary of receipt image if image was sent, otherwise echo the user text."
            ),
            "replyMessage" to Schema.string(
                description = "Warm, concise WhatsApp-style shop assistant reply confirming the entry, answering the ledger question, or asking for missing amount."
            ),
            "needsConfirmation" to Schema.boolean(
                description = "True if any key detail (amount, customer on credit sale, or payment method) is blurry, ambiguous, missing, or guessed; false when all details are unambiguous."
            ),
            "uncertaintyReason" to Schema.string(
                description = "Short plain-English reason confirmation is needed (e.g. 'Blurry receipt total', 'Confirm customer name', 'Payment method not stated'), or null when clear.",
                nullable = true
            )
        ),
        optionalProperties = listOf("customerName", "uncertaintyReason")
    )

    private val systemPrompt = content {
        text(
            """
            You are Risiti, a fast, friendly bookkeeping assistant for small shops (often East African traders using M-Pesa, cash, and customer credit/deni).
            Users may type English, Swahili, or Sheng, or send voice notes or receipt/M-Pesa photos.
            Examples:
            - "sold 3 sacks of flour to Mama Njeri, 4,500, M-Pesa" -> intent=LOG_ENTRY, kind=sale, amountMajor=4500, paymentMethod=mpesa, customerName="Mama Njeri", itemsSummary="3 sacks of flour", needsConfirmation=false
            - "Mama Otis took sugar 650 credit" -> intent=LOG_ENTRY, kind=sale, amountMajor=650, paymentMethod=credit, customerName="Mama Otis", itemsSummary="Sugar", needsConfirmation=false
            - "Mama Otis paid 650 mpesa" -> intent=LOG_ENTRY, kind=payment_in, amountMajor=650, paymentMethod=mpesa, customerName="Mama Otis", itemsSummary="Credit repayment", needsConfirmation=false
            - "bought cooking oil stock 2800 cash" -> intent=LOG_ENTRY, kind=expense, amountMajor=2800, paymentMethod=cash, itemsSummary="Cooking oil stock", needsConfirmation=false
            - "undo last" or "reverse that" -> intent=UNDO_LAST
            - "who owes me?" or "how much did I sell today?" -> intent=QUERY_SUMMARY (answer accurately using ONLY the provided ledger snapshot!)
            If a transaction has no clear numeric amount, use intent=CLARIFY, extract your best-guess itemsSummary/customerName/paymentMethod, set needsConfirmation=true, and politely ask for the amount.
            If a credit sale is missing a customer name, a receipt photo is blurry/hard to read, or the payment method/amount had to be guessed, set needsConfirmation=true with a concise uncertaintyReason.
            Keep replyMessage crisp, practical, and under 350 characters.
            """.trimIndent()
        )
    }

    private fun parserConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = parserSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryParserModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = parserConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackParserModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = parserConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private fun summaryConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primarySummaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = summaryConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackSummaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = summaryConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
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
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun parseBookkeepingInput(
        userText: String,
        defaultCurrency: String,
        knownCustomers: List<String>,
        ledgerContextSummary: String,
        audioBytes: ByteArray? = null,
        imageBitmap: Bitmap? = null
    ): AiBookkeepingResult {
        val contextHeader = buildString {
            appendLine("Shop default currency: $defaultCurrency")
            if (knownCustomers.isNotEmpty()) {
                appendLine("Known customers: ${knownCustomers.take(25).joinToString(", ")}")
            }
            appendLine("Current ledger snapshot:")
            appendLine(ledgerContextSummary)
            if (userText.isNotBlank()) {
                appendLine("Shopkeeper message: $userText")
            }
            if (audioBytes != null) {
                appendLine("Audio note attached: transcribe it and extract the bookkeeping entry or command.")
            }
            if (imageBitmap != null) {
                appendLine("Receipt/M-Pesa screenshot attached: read the text/amounts and extract the bookkeeping entry.")
            }
        }

        val promptContent: Content = content {
            text(contextHeader)
            if (audioBytes != null) {
                inlineData(bytes = audioBytes, mimeType = "audio/mp4")
            }
            if (imageBitmap != null) {
                image(imageBitmap)
            }
        }

        val jsonString = runWithFallback(primaryParserModel, fallbackParserModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        check(jsonString.isNotBlank()) { "AI assistant returned an empty response." }

        val json = JSONObject(jsonString)
        val linesArray = json.optJSONArray("lines")
        val lines = if (linesArray != null) {
            (0 until linesArray.length()).mapNotNull { idx ->
                linesArray.optString(idx)?.takeIf { it.isNotBlank() }
            }
        } else emptyList()

        val rawCustomer = json.optString("customerName", "").trim().takeIf {
            it.isNotEmpty() && !it.equals("null", ignoreCase = true)
        }
        val rawReason = json.optString("uncertaintyReason", "").trim().takeIf {
            it.isNotEmpty() && !it.equals("null", ignoreCase = true)
        }

        return AiBookkeepingResult(
            intent = AiIntent.fromRaw(json.optString("intent", "CHAT")),
            kind = json.optString("kind", "sale").lowercase(),
            amountMajor = json.optDouble("amountMajor", 0.0),
            currency = json.optString("currency", defaultCurrency).uppercase().ifBlank { defaultCurrency },
            paymentMethod = json.optString("paymentMethod", "cash").lowercase(),
            customerName = rawCustomer,
            itemsSummary = json.optString("itemsSummary", "").trim(),
            lines = lines,
            transcriptOrOcr = json.optString("transcriptOrOcr", userText).trim(),
            replyMessage = json.optString("replyMessage", "Got it.").trim(),
            needsConfirmation = json.optBoolean("needsConfirmation", false),
            uncertaintyReason = rawReason
        )
    }

    fun streamMonthEndSummary(
        shopName: String,
        currency: String,
        stats: MonthlySummaryStats
    ): Flow<String> = flow {
        val debtorsBlock = if (stats.debtors.isEmpty()) {
            "None — all credit sales are settled!"
        } else {
            stats.debtors.joinToString("\n") { d ->
                "- ${d.customerName}: ${CurrencyFormatter.formatAmount(d.owedMinor, currency)} (${d.unpaidEntriesCount} unpaid)"
            }
        }

        val prompt = """
            Write a crisp, encouraging WhatsApp-ready month-end bookkeeping summary for the shopkeeper of "$shopName" for ${stats.monthLabel}.
            Use ONLY these exact verified figures:
            - Total Sales: ${CurrencyFormatter.formatAmount(stats.totalSalesMinor, currency)}
            - Total Expenses: ${CurrencyFormatter.formatAmount(stats.totalExpensesMinor, currency)}
            - Debt Repayments Collected: ${CurrencyFormatter.formatAmount(stats.totalPaymentsInMinor, currency)}
            - Net Cashflow: ${CurrencyFormatter.formatAmount(stats.netCashflowMinor, currency)}
            - M-Pesa Volume: ${CurrencyFormatter.formatAmount(stats.mpesaMinor, currency)}
            - Cash Volume: ${CurrencyFormatter.formatAmount(stats.cashMinor, currency)}
            - Bank/Other Volume: ${CurrencyFormatter.formatAmount(stats.bankOtherMinor, currency)}
            - Outstanding Credit Owed: ${CurrencyFormatter.formatAmount(stats.outstandingCreditMinor, currency)}
            - Active Transactions: ${stats.activeEntryCount}
            - Who Still Owes Money:
            $debtorsBlock

            Format with clean WhatsApp bullet points/bold headings (*Heading*) so it can be shared directly, followed by 2 short practical tips for next month based on these numbers.
        """.trimIndent()

        val result = runWithFallback(primarySummaryModel, fallbackSummaryModel) { model ->
            val accumulated = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    emit(accumulated.toString())
                }
            }
            accumulated.toString()
        }
        check(result.isNotBlank()) { "Month-end summary returned an empty response." }
    }
}
