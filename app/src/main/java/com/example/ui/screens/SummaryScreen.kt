package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.EntryKind
import com.example.data.model.LedgerEntry
import com.example.data.model.MonthlySummaryStats
import com.example.data.model.PaymentMethod
import com.example.data.model.ShopProfile
import com.example.data.model.UiState
import com.example.data.model.computeCustomerBalances
import com.example.ui.theme.JetBrainsMono
import com.example.ui.viewmodel.SummaryGenerationState
import com.example.util.CurrencyFormatter
import com.google.firebase.Timestamp

@Composable
fun SummaryScreen(
    entriesState: UiState<List<LedgerEntry>>,
    shop: ShopProfile?,
    summaryState: SummaryGenerationState,
    onGenerateAiSummary: (MonthlySummaryStats) -> Unit
) {
    val context = LocalContext.current
    val currency = shop?.currency ?: "KES"

    when (entriesState) {
        is UiState.Loading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        is UiState.Error -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = entriesState.message,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(24.dp)
                )
            }
        }
        is UiState.Success -> {
            val allEntries = entriesState.data
            val activeEntries = remember(allEntries) { allEntries.filter { it.isActive } }
            val currentMonthKey = remember { CurrencyFormatter.formatMonthKey(Timestamp.now()) }
            val availableMonths = remember(activeEntries, currentMonthKey) {
                (activeEntries.map { CurrencyFormatter.formatMonthKey(it.createdAt) } + currentMonthKey)
                    .distinct()
                    .sortedDescending()
            }
            var selectedMonthKey by remember(availableMonths) {
                mutableStateOf(availableMonths.firstOrNull() ?: currentMonthKey)
            }

            val monthEntries = remember(activeEntries, selectedMonthKey) {
                activeEntries.filter { CurrencyFormatter.formatMonthKey(it.createdAt) == selectedMonthKey }
            }

            val stats = remember(monthEntries, activeEntries, selectedMonthKey) {
                val totalSales = monthEntries.filter { it.entryKind == EntryKind.SALE }.sumOf { it.amountMinor }
                val totalExpenses = monthEntries.filter { it.entryKind == EntryKind.EXPENSE }.sumOf { it.amountMinor }
                val totalPaymentsIn = monthEntries.filter { it.entryKind == EntryKind.PAYMENT_IN }.sumOf { it.amountMinor }
                val creditSales = monthEntries.filter {
                    it.entryKind == EntryKind.SALE && it.payment == PaymentMethod.CREDIT
                }.sumOf { it.amountMinor }
                val mpesa = monthEntries.filter {
                    it.entryKind != EntryKind.EXPENSE && it.payment == PaymentMethod.MPESA
                }.sumOf { it.amountMinor }
                val cash = monthEntries.filter {
                    it.entryKind != EntryKind.EXPENSE && it.payment == PaymentMethod.CASH
                }.sumOf { it.amountMinor }
                val bankOther = monthEntries.filter {
                    it.entryKind != EntryKind.EXPENSE &&
                        (it.payment == PaymentMethod.BANK || it.payment == PaymentMethod.OTHER)
                }.sumOf { it.amountMinor }
                val debtors = computeCustomerBalances(activeEntries)

                MonthlySummaryStats(
                    monthKey = selectedMonthKey,
                    monthLabel = CurrencyFormatter.formatMonthLabel(selectedMonthKey),
                    totalSalesMinor = totalSales,
                    totalExpensesMinor = totalExpenses,
                    totalPaymentsInMinor = totalPaymentsIn,
                    outstandingCreditMinor = creditSales,
                    mpesaMinor = mpesa,
                    cashMinor = cash,
                    bankOtherMinor = bankOther,
                    activeEntryCount = monthEntries.size,
                    debtors = debtors
                )
            }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "month_chips") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(availableMonths) { key ->
                            FilterChip(
                                selected = selectedMonthKey == key,
                                onClick = { selectedMonthKey = key },
                                label = { Text(CurrencyFormatter.formatMonthLabel(key)) }
                            )
                        }
                    }
                }

                item(key = "overview_card") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "${stats.monthLabel} Overview",
                                style = MaterialTheme.typography.titleLarge
                            )

                            SummaryMetricRow(
                                label = "Total Sales",
                                value = CurrencyFormatter.formatAmount(stats.totalSalesMinor, currency),
                                valueColor = MaterialTheme.colorScheme.primary
                            )
                            SummaryMetricRow(
                                label = "Total Expenses",
                                value = CurrencyFormatter.formatAmount(stats.totalExpensesMinor, currency),
                                valueColor = MaterialTheme.colorScheme.tertiary
                            )
                            SummaryMetricRow(
                                label = "Debt Repayments Collected",
                                value = CurrencyFormatter.formatAmount(stats.totalPaymentsInMinor, currency),
                                valueColor = MaterialTheme.colorScheme.primary
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                            SummaryMetricRow(
                                label = "Net Cashflow",
                                value = CurrencyFormatter.formatAmount(stats.netCashflowMinor, currency),
                                valueColor = MaterialTheme.colorScheme.onSurface,
                                bold = true
                            )

                            Spacer(Modifier.height(4.dp))
                            CashflowBarChart(
                                sales = stats.totalSalesMinor.toFloat(),
                                expenses = stats.totalExpensesMinor.toFloat(),
                                mpesa = stats.mpesaMinor.toFloat(),
                                cash = stats.cashMinor.toFloat(),
                                credit = stats.outstandingCreditMinor.toFloat(),
                                salesColor = MaterialTheme.colorScheme.primary,
                                expenseColor = MaterialTheme.colorScheme.tertiary,
                                mpesaColor = Color(0xFF16A34A),
                                cashColor = Color(0xFF0284C7),
                                creditColor = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }

                item(key = "debtors_overview") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Who Still Owes Money",
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (stats.debtors.isEmpty()) {
                                Text(
                                    text = "No outstanding credit balances.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                stats.debtors.forEach { debtor ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${debtor.customerName} (${debtor.unpaidEntriesCount})",
                                            style = MaterialTheme.typography.bodyLarge
                                        )
                                        Text(
                                            text = CurrencyFormatter.formatAmount(debtor.owedMinor, currency),
                                            style = MaterialTheme.typography.bodyLarge.copy(
                                                fontFamily = JetBrainsMono,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "ai_month_end_card") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.AutoAwesome,
                                    contentDescription = "AI Summary",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "AI Month-End WhatsApp Report",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }

                            when (summaryState) {
                                is SummaryGenerationState.Idle -> {
                                    Text(
                                        text = "Generate a crisp, ready-to-share month-end summary covering sales, expenses, M-Pesa vs cash mix, and unpaid customer balances.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                is SummaryGenerationState.Loading -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                        Text("Drafting month-end report...")
                                    }
                                }
                                is SummaryGenerationState.Streaming -> {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surface
                                    ) {
                                        Text(
                                            text = summaryState.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.padding(14.dp)
                                        )
                                    }
                                }
                                is SummaryGenerationState.Success -> {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surface
                                    ) {
                                        Text(
                                            text = summaryState.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.padding(14.dp)
                                        )
                                    }
                                }
                                is SummaryGenerationState.Error -> {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.errorContainer
                                    ) {
                                        Text(
                                            text = summaryState.message,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                            }

                            Button(
                                onClick = { onGenerateAiSummary(stats) },
                                enabled = summaryState !is SummaryGenerationState.Loading &&
                                    summaryState !is SummaryGenerationState.Streaming,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("generate_summary_button")
                            ) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Generate Month-End Summary")
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val reportText = when (summaryState) {
                                    is SummaryGenerationState.Success -> summaryState.text
                                    else -> buildFallbackPlainReport(shop?.shopName ?: "My Shop", currency, stats)
                                }
                                OutlinedButton(
                                    onClick = {
                                        CurrencyFormatter.sharePlainText(
                                            context = context,
                                            title = "${stats.monthLabel} Summary",
                                            text = reportText
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("share_summary_button")
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("WhatsApp")
                                }

                                OutlinedButton(
                                    onClick = {
                                        CurrencyFormatter.exportEntriesCsvAndShare(
                                            context = context,
                                            entries = monthEntries,
                                            monthLabel = stats.monthKey
                                        )
                                    },
                                    enabled = monthEntries.isNotEmpty(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("export_month_csv_button")
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Export CSV")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryMetricRow(
    label: String,
    value: String,
    valueColor: Color,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = JetBrainsMono,
                fontWeight = FontWeight.Bold
            ),
            color = valueColor
        )
    }
}

@Composable
private fun CashflowBarChart(
    sales: Float,
    expenses: Float,
    mpesa: Float,
    cash: Float,
    credit: Float,
    salesColor: Color,
    expenseColor: Color,
    mpesaColor: Color,
    cashColor: Color,
    creditColor: Color
) {
    val maxVal = maxOf(sales, expenses, mpesa, cash, credit, 1f)
    val bars = listOf(
        Triple("Sales", sales, salesColor),
        Triple("Expenses", expenses, expenseColor),
        Triple("M-Pesa", mpesa, mpesaColor),
        Triple("Cash", cash, cashColor),
        Triple("Credit", credit, creditColor)
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
        ) {
            val count = bars.size
            val slotWidth = size.width / count
            val barWidth = (slotWidth * 0.56f).coerceAtMost(56.dp.toPx())
            val maxBarHeight = size.height - 8.dp.toPx()

            bars.forEachIndexed { idx, (_, value, color) ->
                val ratio = (value / maxVal).coerceIn(0f, 1f)
                val barHeight = (maxBarHeight * ratio).coerceAtLeast(if (value > 0f) 6.dp.toPx() else 2.dp.toPx())
                val left = idx * slotWidth + (slotWidth - barWidth) / 2f
                val top = size.height - barHeight
                drawRoundRect(
                    color = color,
                    topLeft = Offset(left, top),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            bars.forEach { (label, _, color) ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = color,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

private fun buildFallbackPlainReport(
    shopName: String,
    currency: String,
    stats: MonthlySummaryStats
): String = buildString {
    appendLine("*$shopName — ${stats.monthLabel} Summary*")
    appendLine("• Total Sales: ${CurrencyFormatter.formatAmount(stats.totalSalesMinor, currency)}")
    appendLine("• Total Expenses: ${CurrencyFormatter.formatAmount(stats.totalExpensesMinor, currency)}")
    appendLine("• Net Cashflow: ${CurrencyFormatter.formatAmount(stats.netCashflowMinor, currency)}")
    if (stats.debtors.isNotEmpty()) {
        appendLine("*Who Still Owes:*")
        stats.debtors.forEach { d ->
            appendLine("• ${d.customerName}: ${CurrencyFormatter.formatAmount(d.owedMinor, currency)}")
        }
    }
}
