package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.data.model.EntryKind
import com.example.data.model.LedgerEntry
import com.example.data.model.PaymentMethod
import com.example.data.model.ShopProfile
import com.example.util.CurrencyFormatter

@Composable
fun PaymentBadge(payment: PaymentMethod, modifier: Modifier = Modifier) {
    val (bg, fg) = when (payment) {
        PaymentMethod.MPESA -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        PaymentMethod.CASH -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        PaymentMethod.CREDIT -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        PaymentMethod.BANK -> Color(0xFFDBEAFE) to Color(0xFF1E3A8A)
        PaymentMethod.OTHER -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = payment.displayLabel,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun KindBadge(entry: LedgerEntry, modifier: Modifier = Modifier) {
    val (label, bg, fg) = when {
        !entry.isActive -> Triple("VOID", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
        entry.entryKind == EntryKind.SALE -> Triple("SALE", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
        entry.entryKind == EntryKind.EXPENSE -> Triple("EXPENSE", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
        else -> Triple("DEBT PAID", Color(0xFFDCFCE7), Color(0xFF166534))
    }
    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun CleanReceiptCard(
    entry: LedgerEntry,
    shop: ShopProfile?,
    onShare: () -> Unit,
    onUndo: (() -> Unit)? = null,
    onMarkPaid: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    hasWhatsAppNumber: Boolean = false,
    modifier: Modifier = Modifier
) {
    val strikeThrough = if (!entry.isActive) TextDecoration.LineThrough else TextDecoration.None
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        tonalElevation = 1.dp,
        onClick = { onClick?.invoke() },
        enabled = onClick != null
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.ReceiptLong,
                        contentDescription = "Receipt",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = CurrencyFormatter.formatReceiptNumber(entry.receiptNo),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                KindBadge(entry = entry)
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = "${shop?.shopName ?: "My Shop"} • ${CurrencyFormatter.formatTimestampShort(entry.createdAt)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!entry.customerName.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Customer: ${entry.customerName}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
            )

            val lines = entry.lines.ifEmpty { listOf(entry.itemsSummary) }
            lines.forEach { line ->
                Text(
                    text = "• $line",
                    style = MaterialTheme.typography.bodyMedium,
                    textDecoration = strikeThrough,
                    modifier = Modifier.padding(vertical = 1.dp)
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PaymentBadge(payment = entry.payment)
                Text(
                    text = CurrencyFormatter.formatAmount(entry.amountMinor, entry.currency),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = com.example.ui.theme.JetBrainsMono,
                        fontWeight = FontWeight.Bold
                    ),
                    textDecoration = strikeThrough,
                    color = if (!entry.isActive) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onShare,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("receipt_share_button"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(
                        if (hasWhatsAppNumber) Icons.AutoMirrored.Filled.Chat else Icons.Default.Share,
                        contentDescription = if (hasWhatsAppNumber) "Send receipt on WhatsApp" else "Share receipt",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (hasWhatsAppNumber) "WhatsApp" else "Share",
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                if (entry.isActive && entry.payment == PaymentMethod.CREDIT && onMarkPaid != null) {
                    Button(
                        onClick = onMarkPaid,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("receipt_mark_paid_button"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = "Mark paid",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Paid", style = MaterialTheme.typography.labelMedium)
                    }
                } else if (entry.isActive && onUndo != null) {
                    TextButton(
                        onClick = onUndo,
                        modifier = Modifier.testTag("receipt_undo_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Undo,
                            contentDescription = "Undo entry",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Undo", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceiptDetailSheet(
    entry: LedgerEntry,
    shop: ShopProfile?,
    customerPhone: String? = null,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onMarkPaid: (PaymentMethod) -> Unit,
    onEdit: () -> Unit,
    onUndo: () -> Unit,
    onDelete: () -> Unit,
    onEditCustomerPhone: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CleanReceiptCard(
                entry = entry,
                shop = shop,
                onShare = onShare,
                onUndo = if (entry.isActive) onUndo else null,
                onMarkPaid = null,
                hasWhatsAppNumber = !customerPhone.isNullOrBlank()
            )

            if (!entry.customerName.isNullOrBlank() && onEditCustomerPhone != null) {
                OutlinedButton(
                    onClick = onEditCustomerPhone,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("receipt_customer_phone_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Phone,
                        contentDescription = "Edit customer WhatsApp number",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (customerPhone.isNullOrBlank()) {
                            "Add WhatsApp # for ${entry.customerName}"
                        } else {
                            "${entry.customerName}: $customerPhone (Edit)"
                        }
                    )
                }
            }

            if (entry.sourceText.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Original message",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "\"${entry.sourceText}\"",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            if (entry.isActive && entry.payment == PaymentMethod.CREDIT) {
                Text(
                    text = "Settle Credit",
                    style = MaterialTheme.typography.titleMedium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onMarkPaid(PaymentMethod.MPESA); onDismiss() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Paid M-Pesa")
                    }
                    OutlinedButton(
                        onClick = { onMarkPaid(PaymentMethod.CASH); onDismiss() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Paid Cash")
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (entry.isActive) {
                    OutlinedButton(
                        onClick = onEdit,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Edit")
                    }
                }
                OutlinedButton(
                    onClick = { onDelete(); onDismiss() },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Delete")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntryEditorDialog(
    title: String,
    initialKind: EntryKind = EntryKind.SALE,
    initialAmountMajor: String = "",
    initialPayment: PaymentMethod = PaymentMethod.MPESA,
    initialCustomer: String = "",
    initialSummary: String = "",
    currency: String = "KES",
    onDismiss: () -> Unit,
    onConfirm: (EntryKind, Double, PaymentMethod, String?, String) -> Unit
) {
    var selectedKind by remember { mutableStateOf(initialKind) }
    var amountText by remember { mutableStateOf(initialAmountMajor) }
    var selectedPayment by remember { mutableStateOf(initialPayment) }
    var customerText by remember { mutableStateOf(initialCustomer) }
    var summaryText by remember { mutableStateOf(initialSummary) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Type", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EntryKind.entries.forEach { kind ->
                        FilterChip(
                            selected = selectedKind == kind,
                            onClick = { selectedKind = kind },
                            label = { Text(kind.displayLabel) }
                        )
                    }
                }

                OutlinedTextField(
                    value = summaryText,
                    onValueChange = { summaryText = it },
                    label = { Text("Items / Description") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("entry_summary_input")
                )

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount ($currency)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("entry_amount_input")
                )

                OutlinedTextField(
                    value = customerText,
                    onValueChange = { customerText = it },
                    label = { Text("Customer / Supplier (optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("entry_customer_input")
                )

                Text("Payment Method", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PaymentMethod.entries.forEach { method ->
                        FilterChip(
                            selected = selectedPayment == method,
                            onClick = { selectedPayment = method },
                            label = { Text(method.displayLabel) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            val parsedAmount = amountText.replace(",", "").toDoubleOrNull() ?: 0.0
            Button(
                onClick = {
                    onConfirm(
                        selectedKind,
                        parsedAmount,
                        selectedPayment,
                        customerText.trim().takeIf { it.isNotEmpty() },
                        summaryText.trim()
                    )
                    onDismiss()
                },
                enabled = parsedAmount > 0.0 && summaryText.isNotBlank(),
                modifier = Modifier.testTag("entry_save_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ShopSettingsSheet(
    shop: ShopProfile?,
    userEmail: String?,
    onDismiss: () -> Unit,
    onSaveShop: (String, String, String) -> Unit,
    onSignOut: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var shopName by remember(shop) { mutableStateOf(shop?.shopName ?: "My Shop") }
    var place by remember(shop) { mutableStateOf(shop?.place ?: "Nairobi") }
    var currency by remember(shop) { mutableStateOf(shop?.currency ?: "KES") }
    val commonCurrencies = listOf("KES", "TZS", "UGX", "USD", "NGN", "GHS")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Storefront,
                    contentDescription = "Shop settings",
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text("Shop Settings", style = MaterialTheme.typography.titleLarge)
            }

            OutlinedTextField(
                value = shopName,
                onValueChange = { shopName = it },
                label = { Text("Shop Name (on receipts)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = place,
                onValueChange = { place = it },
                label = { Text("Town / Market") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text("Default Currency", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                commonCurrencies.forEach { code ->
                    FilterChip(
                        selected = currency.equals(code, ignoreCase = true),
                        onClick = { currency = code },
                        label = { Text(code) }
                    )
                }
            }

            Button(
                onClick = {
                    onSaveShop(shopName, place, currency)
                    onDismiss()
                },
                enabled = shopName.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("save_shop_settings_button")
            ) {
                Text("Save Shop Profile")
            }

            HorizontalDivider()

            if (!userEmail.isNullOrBlank()) {
                Text(
                    text = "Signed in as $userEmail",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            OutlinedButton(
                onClick = {
                    onDismiss()
                    onSignOut()
                },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sign_out_button")
            ) {
                Icon(Icons.Default.Logout, contentDescription = "Sign out", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Sign Out")
            }
        }
    }
}

@Composable
fun CustomerPhoneDialog(
    customerName: String,
    initialPhone: String?,
    currency: String,
    onDismiss: () -> Unit,
    onSavePhone: (String) -> Unit,
    onRemovePhone: (() -> Unit)? = null,
    onSendAfterSave: ((String) -> Unit)? = null,
    onShareFallback: (() -> Unit)? = null
) {
    var phoneText by remember(customerName, initialPhone) { mutableStateOf(initialPhone.orEmpty()) }
    val normalized = CurrencyFormatter.normalizeWhatsAppPhone(phoneText, currency)
    val isValid = normalized != null && phoneText.trim().length in 6..24

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("WhatsApp # • $customerName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Save ${customerName}'s WhatsApp number to send reminders and receipts directly to their chat.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = phoneText,
                    onValueChange = { phoneText = it },
                    label = { Text("Phone number (e.g. 0712345678)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_phone_input")
                )
                if (normalized != null) {
                    Text(
                        text = "WhatsApp link: +$normalized",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (onShareFallback != null) {
                    TextButton(
                        onClick = {
                            onDismiss()
                            onShareFallback()
                        },
                        modifier = Modifier.testTag("share_fallback_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share via other apps instead")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = phoneText.trim()
                    onSavePhone(clean)
                    onDismiss()
                    onSendAfterSave?.invoke(clean)
                },
                enabled = isValid,
                modifier = Modifier.testTag("save_customer_phone_button")
            ) {
                Text(if (onSendAfterSave != null) "Save & WhatsApp" else "Save")
            }
        },
        dismissButton = {
            Row {
                if (!initialPhone.isNullOrBlank() && onRemovePhone != null) {
                    TextButton(
                        onClick = {
                            onRemovePhone()
                            onDismiss()
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.testTag("remove_customer_phone_button")
                    ) {
                        Text("Remove")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}
