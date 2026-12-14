package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CustomerBalance
import com.example.data.model.LedgerEntry
import com.example.data.model.PaymentMethod
import com.example.data.model.ShopProfile
import com.example.data.model.UiState
import com.example.data.model.computeCustomerBalances
import com.example.data.model.normalizeCustomerKey
import com.example.ui.components.CustomerPhoneDialog
import com.example.ui.theme.JetBrainsMono
import com.example.util.CurrencyFormatter

@Composable
fun WhoOwesScreen(
    entriesState: UiState<List<LedgerEntry>>,
    shop: ShopProfile?,
    customerPhonesByKey: Map<String, String>,
    onRecordDebtPayment: (String, Double, PaymentMethod) -> Unit,
    onSaveCustomerPhone: (String, String) -> Unit,
    onDeleteCustomerPhone: (String) -> Unit
) {
    val context = LocalContext.current
    val currency = shop?.currency ?: "KES"
    var searchQuery by remember { mutableStateOf("") }
    var settlingCustomer by remember { mutableStateOf<CustomerBalance?>(null) }
    var phoneEditingDebtor by remember { mutableStateOf<Pair<CustomerBalance, Boolean>?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        when (entriesState) {
            is UiState.Loading -> {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
            is UiState.Error -> {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                ) {
                    Text(
                        text = entriesState.message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
            is UiState.Success -> {
                val allEntries = entriesState.data
                val customerBalances = remember(allEntries) { computeCustomerBalances(allEntries) }
                val totalOwedMinor = remember(customerBalances) { customerBalances.sumOf { it.owedMinor } }
                val filteredDebtors = remember(customerBalances, searchQuery) {
                    val q = searchQuery.trim().lowercase()
                    customerBalances.filter {
                        q.isEmpty() || it.customerName.lowercase().contains(q)
                    }
                }

                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item(key = "who_owes_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.weight(1.4f)
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = "Total Owed to Shop",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = CurrencyFormatter.formatAmount(totalOwedMinor, currency),
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontFamily = JetBrainsMono,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = "Customers",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "${customerBalances.size}",
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontFamily = JetBrainsMono,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }

                    if (customerBalances.isNotEmpty()) {
                        item(key = "who_owes_search") {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search customers") },
                                placeholder = { Text("Search customer name...") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("who_owes_search_input")
                            )
                        }
                    }

                    if (filteredDebtors.isEmpty()) {
                        item(key = "empty_who_owes") {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.img_empty_ledger),
                                        contentDescription = "No unpaid balances illustration",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(160.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                    )
                                    Text(
                                        text = if (customerBalances.isEmpty()) "All clear — nobody owes!" else "No matching customer",
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    Text(
                                        text = if (customerBalances.isEmpty()) {
                                            "When a customer buys on credit (e.g. \"Mama Otis took sugar 650 credit\"), their balance appears here."
                                        } else {
                                            "Try a different customer name in the search box."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        items(filteredDebtors, key = { it.customerKey }) { balance ->
                            val savedPhone = customerPhonesByKey[normalizeCustomerKey(balance.customerName)]
                            DebtorBalanceCard(
                                balance = balance,
                                phoneNumber = savedPhone,
                                currency = currency,
                                onSettleClick = { settlingCustomer = balance },
                                onEditPhoneClick = { phoneEditingDebtor = balance to false },
                                onRemindClick = {
                                    val msg = CurrencyFormatter.buildDebtReminderText(balance, currency, shop)
                                    if (!savedPhone.isNullOrBlank()) {
                                        CurrencyFormatter.openWhatsAppOrShare(
                                            context = context,
                                            phoneNumber = savedPhone,
                                            currency = currency,
                                            fallbackTitle = "Payment Reminder",
                                            messageText = msg
                                        )
                                    } else {
                                        phoneEditingDebtor = balance to true
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    settlingCustomer?.let { debtor ->
        SettleCustomerDebtDialog(
            debtor = debtor,
            currency = currency,
            onDismiss = { settlingCustomer = null },
            onConfirm = { amountMajor, method ->
                onRecordDebtPayment(debtor.customerName, amountMajor, method)
                settlingCustomer = null
            }
        )
    }

    phoneEditingDebtor?.let { (debtor, sendAfterSave) ->
        val existingPhone = customerPhonesByKey[normalizeCustomerKey(debtor.customerName)]
        val reminderMsg = CurrencyFormatter.buildDebtReminderText(debtor, currency, shop)
        CustomerPhoneDialog(
            customerName = debtor.customerName,
            initialPhone = existingPhone,
            currency = currency,
            onDismiss = { phoneEditingDebtor = null },
            onSavePhone = { phone -> onSaveCustomerPhone(debtor.customerName, phone) },
            onRemovePhone = if (!existingPhone.isNullOrBlank()) {
                { onDeleteCustomerPhone(debtor.customerName) }
            } else null,
            onSendAfterSave = if (sendAfterSave) {
                { savedPhone ->
                    CurrencyFormatter.openWhatsAppOrShare(
                        context = context,
                        phoneNumber = savedPhone,
                        currency = currency,
                        fallbackTitle = "Payment Reminder",
                        messageText = reminderMsg
                    )
                }
            } else null,
            onShareFallback = if (sendAfterSave) {
                { CurrencyFormatter.sharePlainText(context, "Payment Reminder", reminderMsg) }
            } else null
        )
    }
}

@Composable
private fun DebtorBalanceCard(
    balance: CustomerBalance,
    phoneNumber: String?,
    currency: String,
    onSettleClick: () -> Unit,
    onEditPhoneClick: () -> Unit,
    onRemindClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("debtor_card_${balance.customerKey}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = balance.customerName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${balance.unpaidEntriesCount} credit sale(s) • Last: ${CurrencyFormatter.formatTimestampShort(balance.lastActivity)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = CurrencyFormatter.formatAmount(balance.owedMinor, currency),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = JetBrainsMono,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = !phoneNumber.isNullOrBlank(),
                    onClick = onEditPhoneClick,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Phone,
                            contentDescription = "Edit WhatsApp number",
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = {
                        Text(
                            text = if (phoneNumber.isNullOrBlank()) "Add WhatsApp #" else "WhatsApp: $phoneNumber",
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    modifier = Modifier.testTag("edit_debtor_phone_button_${balance.customerKey}")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onRemindClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("remind_debtor_button_${balance.customerKey}")
                ) {
                    Icon(
                        imageVector = if (!phoneNumber.isNullOrBlank()) Icons.AutoMirrored.Filled.Chat else Icons.Default.Share,
                        contentDescription = "Send WhatsApp reminder",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (!phoneNumber.isNullOrBlank()) "WhatsApp" else "Remind")
                }
                Button(
                    onClick = onSettleClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settle_debtor_button_${balance.customerKey}")
                ) {
                    Icon(Icons.Default.Payments, contentDescription = "Record payment", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Record Paid")
                }
            }
        }
    }
}

@Composable
private fun SettleCustomerDebtDialog(
    debtor: CustomerBalance,
    currency: String,
    onDismiss: () -> Unit,
    onConfirm: (Double, PaymentMethod) -> Unit
) {
    var amountText by remember { mutableStateOf((debtor.owedMinor / 100.0).toString().removeSuffix(".0")) }
    var method by remember { mutableStateOf(PaymentMethod.MPESA) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Payment: ${debtor.customerName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Outstanding balance: ${CurrencyFormatter.formatAmount(debtor.owedMinor, currency)}",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount Paid ($currency)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settle_debt_amount_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(PaymentMethod.MPESA, PaymentMethod.CASH, PaymentMethod.BANK).forEach { pm ->
                        FilterChip(
                            selected = method == pm,
                            onClick = { method = pm },
                            label = { Text(pm.displayLabel) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            val parsed = amountText.replace(",", "").toDoubleOrNull() ?: 0.0
            Button(
                onClick = { onConfirm(parsed, method) },
                enabled = parsed > 0.0,
                modifier = Modifier.testTag("confirm_settle_debt_button")
            ) {
                Text("Save Payment")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
