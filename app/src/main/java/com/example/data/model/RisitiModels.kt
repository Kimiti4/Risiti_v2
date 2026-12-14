package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class EntryKind(val rawValue: String, val displayLabel: String) {
    SALE("sale", "Sale"),
    EXPENSE("expense", "Expense"),
    PAYMENT_IN("payment_in", "Debt Paid");

    companion object {
        fun fromRaw(raw: String): EntryKind =
            entries.firstOrNull { it.rawValue.equals(raw.trim(), ignoreCase = true) } ?: SALE
    }
}

enum class PaymentMethod(val rawValue: String, val displayLabel: String) {
    MPESA("mpesa", "M-Pesa"),
    CASH("cash", "Cash"),
    CREDIT("credit", "Credit (Owed)"),
    BANK("bank", "Bank"),
    OTHER("other", "Other");

    companion object {
        fun fromRaw(raw: String): PaymentMethod =
            entries.firstOrNull { it.rawValue.equals(raw.trim(), ignoreCase = true) } ?: CASH
    }
}

@Keep
@IgnoreExtraProperties
data class ShopProfile(
    val userId: String = "",
    val shopName: String = "My Shop",
    val place: String = "Nairobi",
    val currency: String = "KES",
    val nextReceiptNo: Long = 1L,
    val quickItems: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class QuickItem(
    val raw: String,
    val name: String,
    val priceMajor: Double,
    val paymentMethod: PaymentMethod
) {
    fun serialize(): String = "${name.replace("|", " ").trim()}|${
        if (priceMajor % 1.0 == 0.0) priceMajor.toLong().toString() else priceMajor.toString()
    }|${paymentMethod.rawValue}"

    companion object {
        fun parse(raw: String): QuickItem? {
            val parts = raw.split("|")
            if (parts.size < 3) return null
            val name = parts[0].trim()
            val price = parts[1].trim().toDoubleOrNull() ?: return null
            if (name.isEmpty() || price <= 0.0) return null
            val pm = PaymentMethod.fromRaw(parts[2])
            return QuickItem(raw = raw, name = name, priceMajor = price, paymentMethod = pm)
        }
    }
}

@Keep
@IgnoreExtraProperties
data class LedgerEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val kind: String = EntryKind.SALE.rawValue,
    val amountMinor: Long = 0L,
    val currency: String = "KES",
    val paymentMethod: String = PaymentMethod.CASH.rawValue,
    val customerName: String? = null,
    val itemsSummary: String = "",
    val lines: List<String> = emptyList(),
    val sourceText: String = "",
    val receiptNo: Long = 1L,
    val reversesId: String? = null,
    val reversedByEntryId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val entryKind: EntryKind
        get() = EntryKind.fromRaw(kind)

    val payment: PaymentMethod
        get() = PaymentMethod.fromRaw(paymentMethod)

    val isActive: Boolean
        get() = reversesId == null && reversedByEntryId == null
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sender: String = "user",
    val inputType: String = "text",
    val text: String = "",
    val linkedEntryId: String? = null,
    val receiptNo: Long? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CustomerContact(
    @DocumentId val id: String = "",
    val userId: String = "",
    val customerKey: String = "",
    val customerName: String = "",
    val phoneNumber: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun normalizeCustomerKey(name: String): String = name.trim().lowercase()

fun toCustomerDocId(name: String): String =
    normalizeCustomerKey(name)
        .replace(Regex("[^a-z0-9]+"), "_")
        .trim('_')
        .ifEmpty { "customer_${name.hashCode().toUInt()}" }
        .take(100)

data class PendingChatDraft(
    val botMessageId: String,
    val kind: EntryKind,
    val amountMajor: Double,
    val currency: String,
    val paymentMethod: PaymentMethod,
    val customerName: String?,
    val itemsSummary: String,
    val lines: List<String>,
    val sourceText: String,
    val reason: String?
)

data class CustomerBalance(
    val customerKey: String,
    val customerName: String,
    val owedMinor: Long,
    val unpaidEntriesCount: Int,
    val lastActivity: Timestamp?
)

data class MonthlySummaryStats(
    val monthKey: String,
    val monthLabel: String,
    val totalSalesMinor: Long,
    val totalExpensesMinor: Long,
    val totalPaymentsInMinor: Long,
    val outstandingCreditMinor: Long,
    val mpesaMinor: Long,
    val cashMinor: Long,
    val bankOtherMinor: Long,
    val activeEntryCount: Int,
    val debtors: List<CustomerBalance>
) {
    val netCashflowMinor: Long
        get() = (totalSalesMinor - outstandingCreditMinor + totalPaymentsInMinor) - totalExpensesMinor
}

fun computeCustomerBalances(entries: List<LedgerEntry>): List<CustomerBalance> {
    val active = entries.filter { it.isActive && !it.customerName.isNullOrBlank() }
    val grouped = active.groupBy { it.customerName!!.trim().lowercase() }
    return grouped.mapNotNull { (key, list) ->
        val displayName = list.first().customerName!!.trim()
        var owed = 0L
        var unpaidCount = 0
        list.forEach { entry ->
            when {
                entry.entryKind == EntryKind.SALE && entry.payment == PaymentMethod.CREDIT -> {
                    owed += entry.amountMinor
                    unpaidCount += 1
                }
                entry.entryKind == EntryKind.PAYMENT_IN -> {
                    owed -= entry.amountMinor
                }
            }
        }
        if (owed > 0L) {
            CustomerBalance(
                customerKey = key,
                customerName = displayName,
                owedMinor = owed,
                unpaidEntriesCount = unpaidCount,
                lastActivity = list.maxByOrNull { it.createdAt?.seconds ?: 0L }?.createdAt
            )
        } else null
    }.sortedByDescending { it.owedMinor }
}
