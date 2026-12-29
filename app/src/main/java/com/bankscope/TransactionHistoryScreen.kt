package com.bankscope

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bankscope.data.*
import com.bankscope.ui.BankBadge
import com.bankscope.ui.Format
import com.bankscope.ui.components.*
import com.bankscope.ui.screens.StatusPill
import com.bankscope.ui.theme.AppleSemantics
import com.bankscope.ui.theme.ControlShape
import com.bankscope.ui.theme.DialogShape
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val TransactionEntity.at: Long get() = eventAt ?: receivedAt
private val TransactionEntity.needsReview: Boolean get() = reviewStatus != "MATCHED"
private val TransactionEntity.title: String
    get() = description?.trim()?.takeIf { it.isNotEmpty() } ?: when (direction) {
        "CREDIT" -> "Money in"
        "DEBIT" -> "Money out"
        else -> "Transaction"
    }

private fun TransactionEntity.signedAmount(hide: Boolean): String {
    val sign = when (direction) { "CREDIT" -> "+"; "DEBIT" -> "−"; else -> "" }
    return sign + (amount?.toBigDecimalOrNull()?.let { Format.amount(currencyCode, it, hide) } ?: "—")
}

@Composable
fun TransactionHistoryScreen(dao: BankAccountDao, accounts: List<BankAccountEntity>, hideAmounts: Boolean, onLaunch: (() -> Unit) -> Unit, modifier: Modifier = Modifier) {
    val loaded by dao.observeTransactions().collectAsState(initial = null)
    val transactions = loaded.orEmpty()
    val monthKey = remember { SimpleDateFormat("yyyy-MM", Locale.US).format(Date()) }
    val budgets by dao.observeBudgets(monthKey).collectAsState(initial = emptyList())
    var section by rememberSaveable { mutableIntStateOf(0) }
    var search by rememberSaveable { mutableStateOf("") }
    var reviewOnly by rememberSaveable { mutableStateOf(false) }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingBudgets by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            val saved = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)!!.bufferedWriter().use { it.write(TransactionCsvExporter.toCsv(transactions)) }
                }
            }.isSuccess
            Toast.makeText(context, if (saved) "Transactions exported" else "Export failed. Try another folder.", Toast.LENGTH_LONG).show()
        }
    }
    val reviewCount = transactions.count { it.needsReview }
    val filtered = remember(transactions, search, reviewOnly) {
        val query = search.trim()
        transactions.filter { row ->
            (!reviewOnly || row.needsReview) && (query.isEmpty() || listOf(
                row.institutionName, row.accountHint.orEmpty(), row.description.orEmpty(), row.amount.orEmpty(), TransactionCategory.from(row.category).label
            ).any { it.contains(query, ignoreCase = true) })
        }.sortedByDescending { it.at }
    }
    val spending = remember(transactions, monthKey) {
        val monthFormat = SimpleDateFormat("yyyy-MM", Locale.US)
        transactions
            .filter { it.eventAt != null && !it.needsReview && monthFormat.format(Date(it.eventAt)) == monthKey }
            .filter { it.direction == "DEBIT" && !it.isInternalTransfer && it.amount != null }
            .groupBy { it.category to it.currencyCode }
            .mapValues { (_, rows) -> rows.fold(BigDecimal.ZERO) { sum, row -> sum + BigDecimal(row.amount!!) } }
    }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp)
    ) {
        item { PillSegmentedControl(listOf("Transactions", "Spending"), section, { section = it }, Modifier.padding(bottom = 12.dp)) }
        if (section == 0) {
            activity(
                loading = loaded == null, total = transactions.size, rows = filtered, search = search, onSearch = { search = it },
                reviewCount = reviewCount, reviewOnly = reviewOnly, onReviewOnly = { reviewOnly = it }, hideAmounts = hideAmounts,
                onExport = { onLaunch { exportLauncher.launch("bankbalance-transactions.csv") } }, onOpen = { openId = it.transactionId }
            )
        } else {
            item { SpendingSection(monthKey, budgets, spending, hideAmounts) { editingBudgets = true } }
        }
    }

    transactions.firstOrNull { it.transactionId == openId }?.let { row ->
        TransactionSheet(
            row, accounts, hideAmounts, onDismiss = { openId = null },
            onCategory = { category, internal -> scope.launch { dao.updateTransactionCategory(row.transactionId, category.name, internal) } },
            onAssign = { accountId -> scope.launch { dao.assignTransaction(row.transactionId, accountId) } }
        )
    }
    if (editingBudgets) {
        BudgetEditorDialog(
            monthName(monthKey), budgets, onDismiss = { editingBudgets = false },
            onSave = { id, category, currency, amount ->
                scope.launch { dao.upsertBudget(BudgetEntity(id ?: UUID.randomUUID().toString(), category.name, currency, monthKey, amount, System.currentTimeMillis())) }
                editingBudgets = false
            },
            onDelete = { budget -> scope.launch { dao.deleteBudget(budget.budgetId) } }
        )
    }
}

private fun LazyListScope.activity(
    loading: Boolean, total: Int, rows: List<TransactionEntity>, search: String, onSearch: (String) -> Unit,
    reviewCount: Int, reviewOnly: Boolean, onReviewOnly: (Boolean) -> Unit, hideAmounts: Boolean, onExport: () -> Unit, onOpen: (TransactionEntity) -> Unit
) {
    if (loading) {
        item { LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = "Loading transactions" }) }
        return
    }
    if (total == 0) {
        item { EmptyState(Icons.AutoMirrored.Filled.ReceiptLong, "No transactions yet", "Debits and credits from your bank SMS are listed here by day.") }
        return
    }
    item {
        OutlinedTextField(
            value = search, onValueChange = onSearch, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search bank, payee or category") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = if (search.isEmpty()) null else { { IconButton(onClick = { onSearch("") }) { Icon(Icons.Filled.Close, contentDescription = "Clear search") } } },
            singleLine = true, shape = ControlShape,
            colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surface, unfocusedContainerColor = MaterialTheme.colorScheme.surface)
        )
    }
    item {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (reviewCount > 0 || reviewOnly) {
                FilterChip(selected = reviewOnly, onClick = { onReviewOnly(!reviewOnly) }, label = { Text("$reviewCount without an account") })
            } else {
                Text(plural(rows.size, "transaction"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onExport) { Text("Export CSV") }
        }
    }
    if (rows.isEmpty()) {
        item { EmptyState(Icons.Filled.Search, "Nothing found", if (search.isBlank()) "Every transaction has an account." else "No transaction matches “$search”.") }
        return
    }
    val days = rows.map { Format.day(it.at) }
    itemsIndexed(rows, key = { _, row -> row.transactionId }) { index, row ->
        val first = index == 0 || days[index - 1] != days[index]
        val last = index == rows.lastIndex || days[index + 1] != days[index]
        Column {
            if (first) {
                Text(
                    days[index], style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, top = if (index == 0) 4.dp else 18.dp, bottom = 6.dp).semantics { heading() }
                )
            }
            val top = if (first) 18.dp else 0.dp
            val bottom = if (last) 18.dp else 0.dp
            Surface(onClick = { onOpen(row) }, color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(top, top, bottom, bottom), modifier = Modifier.fillMaxWidth()) {
                GroupedRow(showDivider = !last, verticalPadding = 10.dp) { TransactionRow(row, hideAmounts) }
            }
        }
    }
}

@Composable
private fun TransactionRow(row: TransactionEntity, hideAmounts: Boolean) {
    val stacked = largeText()
    val amount: @Composable () -> Unit = {
        Text(
            row.signedAmount(hideAmounts), style = MaterialTheme.typography.titleMedium, maxLines = 1,
            color = if (row.direction == "CREDIT") AppleSemantics.Positive else MaterialTheme.colorScheme.onSurface
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BankBadge(row.institutionName, 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(row.title, style = MaterialTheme.typography.bodyLarge, maxLines = if (stacked) 2 else 1, overflow = TextOverflow.Ellipsis)
            if (stacked) amount()
            Text(
                "${TransactionCategory.from(row.category).label} · ${row.institutionName} · ${Format.clock(row.at)}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (row.needsReview) StatusPill("No account", AppleSemantics.Warning)
        }
        if (!stacked) amount()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TransactionSheet(
    row: TransactionEntity, accounts: List<BankAccountEntity>, hideAmounts: Boolean, onDismiss: () -> Unit,
    onCategory: (TransactionCategory, Boolean) -> Unit, onAssign: (String) -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        SheetSystemBars()
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FitText(
                row.signedAmount(hideAmounts), style = MaterialTheme.typography.displaySmall,
                color = if (row.direction == "CREDIT") AppleSemantics.Positive else MaterialTheme.colorScheme.onSurface
            )
            Text(row.title, style = MaterialTheme.typography.titleMedium)
            val account = accounts.firstOrNull { it.accountId == row.accountId }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DetailLine("Account", listOfNotNull(account?.displayName ?: row.institutionName, row.accountHint?.let(AccountMatcher::displayMasked)?.ifEmpty { null }).joinToString(" · "))
                DetailLine(if (row.eventAt != null) "Date" else "Received", Format.time(row.at))
                DetailLine("Read from", if (row.sourceType == "SMS") "SMS" else "App notification")
            }

            if (row.needsReview) {
                HorizontalDivider()
                Text("Which account is this?", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                val matches = accounts.filter { AccountMatcher.sameInstitution(it.institutionName, row.institutionName) && it.currencyCode.equals(row.currencyCode, true) }
                if (matches.isEmpty()) {
                    Text("You have no ${row.institutionName} account in ${row.currencyCode} yet. Add it with + on Balances first.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                matches.forEach { match ->
                    OutlinedButton(onClick = { onAssign(match.accountId) }, shape = ControlShape, modifier = Modifier.fillMaxWidth()) {
                        Text("${match.displayName} ${AccountMatcher.displayMasked(match.accountIdentifier)}")
                    }
                }
            }

            HorizontalDivider()
            Text("Category", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            CategoryChips(TransactionCategory.entries, TransactionCategory.from(row.category)) { onCategory(it, row.isInternalTransfer || it == TransactionCategory.TRANSFER) }
            Row(
                Modifier.fillMaxWidth().toggleable(row.isInternalTransfer, role = Role.Switch) { onCategory(TransactionCategory.from(row.category), it) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Between my own accounts", style = MaterialTheme.typography.bodyLarge)
                    Text("Left out of spending.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(row.isInternalTransfer, onCheckedChange = null)
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.35f))
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.65f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryChips(options: List<TransactionCategory>, selected: TransactionCategory, onSelect: (TransactionCategory) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { FilterChip(selected = it == selected, onClick = { onSelect(it) }, label = { Text(it.label) }) }
    }
}

@Composable
private fun SpendingSection(monthKey: String, budgets: List<BudgetEntity>, spending: Map<Pair<String, String>, BigDecimal>, hideAmounts: Boolean, onManage: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(monthName(monthKey), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        SectionTitle("By category")
        GroupedCard {
            if (spending.isEmpty()) {
                GroupedRow(showDivider = false) {
                    Text("No spending recorded this month. Transfers between your own accounts are left out.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val ranked = spending.toList().sortedByDescending { it.second }
            ranked.forEachIndexed { index, (key, amount) ->
                GroupedRow(showDivider = index != ranked.lastIndex, verticalPadding = 12.dp) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(TransactionCategory.from(key.first).label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Text(Format.amount(key.second, amount, hideAmounts), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Budgets", Modifier.weight(1f))
            if (budgets.isNotEmpty()) TextButton(onClick = onManage) { Text("Edit") }
        }
        GroupedCard {
            if (budgets.isEmpty()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Set a monthly limit for a category and see how much is left.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = onManage, shape = ControlShape) { Text("Add budget") }
                }
            }
            budgets.forEachIndexed { index, budget ->
                val spent = spending[budget.category to budget.currencyCode] ?: BigDecimal.ZERO
                val limit = budget.limitAmount.toBigDecimalOrNull() ?: BigDecimal.ZERO
                val ratio = if (limit > BigDecimal.ZERO) (spent.toDouble() / limit.toDouble()).toFloat().coerceIn(0f, 1f) else 0f
                val over = spent > limit
                fun shown(value: BigDecimal) = Format.amount(budget.currencyCode, value, hideAmounts)
                GroupedRow(showDivider = index != budgets.lastIndex, verticalPadding = 12.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(TransactionCategory.from(budget.category).label, style = MaterialTheme.typography.bodyLarge)
                        LinearProgressIndicator(
                            progress = { if (hideAmounts) 0f else ratio },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = if (over) AppleSemantics.Negative else MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant, drawStopIndicator = {}
                        )
                        Text(
                            if (over) "${shown(spent - limit)} over your ${shown(limit)} limit" else "${shown(limit - spent)} left of ${shown(limit)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (over) AppleSemantics.Negative else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BudgetEditorDialog(month: String, budgets: List<BudgetEntity>, onDismiss: () -> Unit, onSave: (String?, TransactionCategory, String, String) -> Unit, onDelete: (BudgetEntity) -> Unit) {
    val categories = TransactionCategory.entries.filter { it != TransactionCategory.TRANSFER && it != TransactionCategory.INCOME }
    var editingId by remember { mutableStateOf<String?>(null) }
    var category by remember { mutableStateOf(TransactionCategory.FOOD_DINING) }
    var currency by remember { mutableStateOf("NGN") }
    var amount by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss, shape = DialogShape,
        title = { Text("Budgets for $month") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                budgets.forEach { budget ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            Modifier.weight(1f).clickable(onClickLabel = "Edit this budget") {
                                editingId = budget.budgetId; category = TransactionCategory.from(budget.category)
                                currency = budget.currencyCode; amount = budget.limitAmount; error = null
                            }.padding(vertical = 6.dp)
                        ) {
                            Text(TransactionCategory.from(budget.category).label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                            Text(Format.amount(budget.currencyCode, budget.limitAmount.toBigDecimalOrNull() ?: BigDecimal.ZERO, false) + " · tap to change", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { onDelete(budget); if (editingId == budget.budgetId) { editingId = null; amount = "" } }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    }
                }
                if (budgets.isNotEmpty()) HorizontalDivider()
                Text(if (editingId == null) "New budget" else "Change budget", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                OutlinedTextField(amount, { amount = it; error = null }, label = { Text("Monthly limit") }, isError = error != null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, shape = ControlShape, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(currency, { currency = it.uppercase().take(3); error = null }, label = { Text("Currency") }, singleLine = true, shape = ControlShape, modifier = Modifier.fillMaxWidth())
                CategoryChips(categories, category) { category = it }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(shape = ControlShape, onClick = {
                val parsed = amount.replace(",", "").trim().toBigDecimalOrNull()
                when {
                    currency.length != 3 -> error = "Enter a 3-letter currency, such as NGN."
                    parsed == null || parsed <= BigDecimal.ZERO -> error = "Enter a limit above zero."
                    else -> onSave(editingId, category, currency, parsed.toPlainString())
                }
            }) { Text("Save budget") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

private fun monthName(key: String): String =
    SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(SimpleDateFormat("yyyy-MM", Locale.US).parse(key)!!)
