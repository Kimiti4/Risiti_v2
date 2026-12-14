package com.example.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.model.CustomerBalance
import com.example.data.model.EntryKind
import com.example.data.model.LedgerEntry
import com.example.data.model.PaymentMethod
import com.example.data.model.ShopProfile
import com.google.firebase.Timestamp
import java.io.File
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CurrencyFormatter {
    fun formatAmount(amountMinor: Long, currency: String): String {
        val code = currency.uppercase(Locale.US).ifBlank { "KES" }
        val wholeUnits = amountMinor / 100L
        val cents = kotlin.math.abs(amountMinor % 100L)
        val numberFormat = NumberFormat.getNumberInstance(Locale.US)
        return if (cents == 0L && code in setOf("KES", "TZS", "UGX", "RWF")) {
            "$code ${numberFormat.format(wholeUnits)}"
        } else {
            val decimalFormat = NumberFormat.getNumberInstance(Locale.US).apply {
                minimumFractionDigits = if (cents == 0L) 0 else 2
                maximumFractionDigits = 2
            }
            "$code ${decimalFormat.format(amountMinor / 100.0)}"
        }
    }

    fun formatReceiptNumber(receiptNo: Long): String {
        return "#RST-${receiptNo.toString().padStart(4, '0')}"
    }

    fun formatTimestampShort(timestamp: Timestamp?): String {
        val date = timestamp?.toDate() ?: Date()
        return SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(date)
    }

    fun formatMonthKey(timestamp: Timestamp?): String {
        val date = timestamp?.toDate() ?: Date()
        return SimpleDateFormat("yyyy-MM", Locale.US).format(date)
    }

    fun formatMonthLabel(monthKey: String): String {
        return try {
            val parsed = SimpleDateFormat("yyyy-MM", Locale.US).parse(monthKey)
            if (parsed != null) {
                SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(parsed)
            } else monthKey
        } catch (_: Exception) {
            monthKey
        }
    }

    fun buildReceiptShareText(entry: LedgerEntry, shop: ShopProfile?): String {
        val shopName = shop?.shopName?.ifBlank { "Risiti Shop" } ?: "Risiti Shop"
        val place = shop?.place?.takeIf { it.isNotBlank() }
        val kindLabel = when (entry.entryKind) {
            EntryKind.SALE -> "RECEIPT"
            EntryKind.EXPENSE -> "EXPENSE VOUCHER"
            EntryKind.PAYMENT_IN -> "PAYMENT RECEIPT"
        }
        val paymentLabel = entry.payment.displayLabel
        val sb = StringBuilder()
        sb.appendLine("*$shopName*${if (place != null) " ($place)" else ""}")
        sb.appendLine("$kindLabel ${formatReceiptNumber(entry.receiptNo)}")
        sb.appendLine("Date: ${formatTimestampShort(entry.createdAt)}")
        sb.appendLine("--------------------------------")
        if (!entry.customerName.isNullOrBlank()) {
            sb.appendLine("Customer: ${entry.customerName}")
        }
        if (entry.lines.isNotEmpty()) {
            entry.lines.forEach { line -> sb.appendLine("• $line") }
        } else {
            sb.appendLine("• ${entry.itemsSummary}")
        }
        sb.appendLine("--------------------------------")
        sb.appendLine("*Total: ${formatAmount(entry.amountMinor, entry.currency)}*")
        sb.appendLine("Paid via: $paymentLabel")
        if (entry.reversedByEntryId != null || entry.reversesId != null) {
            sb.appendLine("Status: REVERSED / VOID")
        } else if (entry.payment == PaymentMethod.CREDIT) {
            sb.appendLine("Status: Balance Owed (Credit)")
        }
        sb.append("Thank you for your business!")
        return sb.toString()
    }

    fun buildDebtReminderText(balance: CustomerBalance, currency: String, shop: ShopProfile?): String {
        val shopName = shop?.shopName?.ifBlank { "our shop" } ?: "our shop"
        val formatted = formatAmount(balance.owedMinor, currency)
        return "Hello ${balance.customerName}, friendly reminder from $shopName: your current credit balance is $formatted. Please let us know once settled via M-Pesa or cash. Thank you!"
    }

    fun normalizeWhatsAppPhone(rawPhone: String?, currency: String?): String? {
        val cleaned = rawPhone?.trim().orEmpty()
        if (cleaned.isEmpty()) return null
        val digitsOnly = cleaned.filter { it.isDigit() }
        if (digitsOnly.length < 7) return null

        val expanded = if (digitsOnly.startsWith("0") && !cleaned.startsWith("+")) {
            val prefix = when (currency?.uppercase(Locale.US)) {
                "KES" -> "254"
                "TZS" -> "255"
                "UGX" -> "256"
                "RWF" -> "250"
                "NGN" -> "234"
                "GHS" -> "233"
                else -> ""
            }
            if (prefix.isNotEmpty() && digitsOnly.length in 9..10) {
                prefix + digitsOnly.drop(1)
            } else {
                digitsOnly
            }
        } else {
            digitsOnly
        }
        return expanded.takeIf { it.length in 7..15 }
    }

    fun openWhatsAppOrShare(
        context: Context,
        phoneNumber: String?,
        currency: String?,
        fallbackTitle: String,
        messageText: String
    ) {
        val waDigits = normalizeWhatsAppPhone(phoneNumber, currency)
        if (waDigits != null) {
            val uri = Uri.parse("https://wa.me/$waDigits?text=${Uri.encode(messageText)}")
            val waIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(waIntent)
                return
            } catch (_: ActivityNotFoundException) {
                // Fall back to system share sheet when no handler can open wa.me links
            }
        }
        sharePlainText(context, fallbackTitle, messageText)
    }

    fun sharePlainText(context: Context, title: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    fun exportEntriesCsvAndShare(
        context: Context,
        entries: List<LedgerEntry>,
        monthLabel: String
    ) {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = monthLabel.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val csvFile = File(exportDir, "risiti_ledger_${safeName}.csv")
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

        csvFile.bufferedWriter().use { writer ->
            writer.appendLine("ReceiptNo,Date,Kind,Customer,Items,PaymentMethod,Currency,Amount,Status,SourceText")
            entries.forEach { entry ->
                val dateStr = dateFormat.format((entry.createdAt ?: Timestamp.now()).toDate())
                val status = when {
                    entry.reversesId != null -> "REVERSAL"
                    entry.reversedByEntryId != null -> "REVERSED"
                    entry.payment == PaymentMethod.CREDIT -> "UNPAID_CREDIT"
                    else -> "ACTIVE"
                }
                val amountDecimal = String.format(Locale.US, "%.2f", entry.amountMinor / 100.0)
                val row = listOf(
                    formatReceiptNumber(entry.receiptNo),
                    dateStr,
                    entry.kind,
                    entry.customerName.orEmpty(),
                    entry.itemsSummary,
                    entry.paymentMethod,
                    entry.currency,
                    amountDecimal,
                    status,
                    entry.sourceText
                ).joinToString(",") { cell ->
                    "\"${cell.replace("\"", "\"\"")}\""
                }
                writer.appendLine(row)
            }
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            csvFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Risiti Ledger - $monthLabel")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Export Ledger CSV"))
    }
}
