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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.EntryKind
import com.example.data.model.LedgerEntry
import com.example.data.model.PaymentMethod
import com.example.data.model.ShopProfile
import com.example.data.model.UiState
import com.example.data.model.computeCustomerBalances
import com.example.ui.components.KindBadge
import com.example.ui.components.PaymentBadge
import com.example.ui.theme.JetBrainsMono
import com.example.util.CurrencyFormatter

private enum class LedgerFilter(val label: String) {
    ALL("All"),
    SALES("Sales"),
    EXPENSES("Expenses"),
    CREDIT("Credit")
}

@Composable
fun LedgerScreen(
    entriesState: UiState<List<LedgerEntry>>,
    shop: ShopProfile?,
    onOpenEntryDetail: (LedgerEntry) -> Unit,
    onAddManualClick: () -> Unit
) {
    val context = LocalContext.current
    val currency = shop?.currency ?: "KES"
    var selectedFilter by remember { mutableStateOf(LedgerFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }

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
                val activeEntries = remember(allEntries) { allEntries.filter { it.isActive } }
                val totalSales = remember(activeEntries) {
                    activeEntries.filter { it.entryKind == EntryKind.SALE }.sumOf { it.amountMinor }
                }
                val totalExpenses = remember(activeEntries) {
                    activeEntries.filter { it.entryKind == EntryKind.EXPENSE }.sumOf { it.amountMinor }
                }
                val customerBalances = remember(allEntries) { computeCustomerBalances(allEntries) }
                val totalOwed = remember(customerBalances) { customerBalances.sumOf { it.owedMinor } }

                val filteredEntries = remember(allEntries, selectedFilter, searchQuery) {
                    val q = searchQuery.trim().lowercase()
                    allEntries.filter { entry ->
                        val matchesTab = when (selectedFilter) {
                            LedgerFilter.ALL -> true
                            LedgerFilter.SALES -> entry.entryKind == EntryKind.SALE
                            LedgerFilter.EXPENSES -> entry.entryKind == EntryKind.EXPENSE
                            LedgerFilter.CREDIT -> entry.isActive && entry.entryKind == EntryKind.SALE && entry.payment == PaymentMethod.CREDIT
                        }
                        val matchesQuery = q.isEmpty() ||
                            entry.itemsSummary.lowercase().contains(q) ||
                            (entry.customerName?.lowercase()?.contains(q) == true) ||
                            CurrencyFormatter.formatReceiptNumber(entry.receiptNo).lowercase().contains(q)
                        matchesTab && matchesQuery
                    }
                }

                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item(key = "kpi_strip") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            KpiCard(
                                label = "Sales",
                                amount = CurrencyFormatter.formatAmount(totalSales, currency),
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            KpiCard(
                                label = "Expenses",
                                amount = CurrencyFormatter.formatAmount(totalExpenses, currency),
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            KpiCard(
                                label = "Owed",
                                amount = CurrencyFormatter.formatAmount(totalOwed, currency),
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    item(key = "search_and_export") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search ledger") },
                                placeholder = { Text("Search customer or item...") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("ledger_search_input")
                            )
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.size(52.dp)
                            ) {
                                IconButton(
                                    onClick = {
                                        CurrencyFormatter.exportEntriesCsvAndShare(
                                            context = context,
                                            entries = activeEntries,
                                            monthLabel = "All_Entries"
                                        )
                                    },
                                    enabled = activeEntries.isNotEmpty(),
                                    modifier = Modifier.testTag("export_csv_button")
                                ) {
                                    Icon(
                                        Icons.Default.Download,
                                        contentDescription = "Export CSV",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }

                    item(key = "filter_chips") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(LedgerFilter.entries) { filter ->
                                FilterChip(
                                    selected = selectedFilter == filter,
                                    onClick = { selectedFilter = filter },
                                    label = { Text(filter.label) },
                                    modifier = Modifier.testTag("ledger_filter_${filter.name.lowercase()}")
                                )
                            }
                        }
                    }

                    if (filteredEntries.isEmpty()) {
                        item(key = "empty_entries") {
                            EmptyLedgerState(
                                title = "Your ledger is ready",
                                subtitle = "Chat with Risiti or tap + to log your first sale, expense, or credit payment."
                            )
                        }
                    } else {
                        items(filteredEntries, key = { it.id }) { entry ->
                            LedgerEntryRow(
                                entry = entry,
                                onClick = { onOpenEntryDetail(entry) }
                            )
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onAddManualClick,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("add_manual_entry_fab")
        ) {
            Icon(Icons.Default.Add, contentDescription = "Add manual ledger entry")
        }
    }
}

@Composable
private fun KpiCard(
    label: String,
    amount: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = containerColor
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor.copy(alpha = 0.85f)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = amount,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = JetBrainsMono,
                    fontWeight = FontWeight.Bold
                ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LedgerEntryRow(
    entry: LedgerEntry,
    onClick: () -> Unit
) {
    val strikeThrough = if (!entry.isActive) TextDecoration.LineThrough else TextDecoration.None
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ledger_entry_card_${entry.id}")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    KindBadge(entry = entry)
                    Text(
                        text = CurrencyFormatter.formatReceiptNumber(entry.receiptNo),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = entry.itemsSummary,
                    style = MaterialTheme.typography.titleMedium,
                    textDecoration = strikeThrough,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildString {
                    if (!entry.customerName.isNullOrBlank()) {
                        append(entry.customerName)
                        append(" • ")
                    }
                    append(CurrencyFormatter.formatTimestampShort(entry.createdAt))
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = CurrencyFormatter.formatAmount(entry.amountMinor, entry.currency),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = JetBrainsMono,
                        fontWeight = FontWeight.Bold
                    ),
                    textDecoration = strikeThrough,
                    color = when {
                        !entry.isActive -> MaterialTheme.colorScheme.onSurfaceVariant
                        entry.entryKind == EntryKind.EXPENSE -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.primary
                    }
                )
                Spacer(Modifier.height(4.dp))
                PaymentBadge(payment = entry.payment)
            }
        }
    }
}

@Composable
private fun EmptyLedgerState(title: String, subtitle: String) {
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
                contentDescription = "Empty ledger illustration",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(14.dp))
            )
            Text(text = title, style = MaterialTheme.typography.titleLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
