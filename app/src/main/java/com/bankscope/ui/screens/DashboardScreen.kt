package com.bankscope.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bankscope.data.AccountMatcher
import com.bankscope.data.BankAccountEntity
import com.bankscope.ui.BankBadge
import com.bankscope.ui.Format
import com.bankscope.ui.SyncStatus
import com.bankscope.ui.components.*
import com.bankscope.ui.theme.AppleSemantics
import com.bankscope.ui.theme.ControlShape
import java.math.BigDecimal

private const val STALE_AFTER_MILLIS = 7L * 24 * 60 * 60 * 1000

/** The point of the app: the total and every account's latest balance, on one screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    accounts: List<BankAccountEntity>,
    loading: Boolean,
    totals: List<Pair<String, BigDecimal>>,
    /** Accounts behind the totals; may include ones hidden from the list. */
    totalAccounts: List<BankAccountEntity>,
    sync: SyncStatus,
    hideAmounts: Boolean,
    showNotificationTip: Boolean,
    onRefresh: () -> Unit,
    onGrantSms: () -> Unit,
    onEnableNotifications: () -> Unit,
    onDismissNotificationTip: () -> Unit,
    onAddAccount: () -> Unit,
    onOpenAccount: (BankAccountEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    PullToRefreshBox(isRefreshing = sync.scanning, onRefresh = onRefresh, modifier = modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { TotalsHero(totals, totalAccounts.size, totalAccounts.count { it.isHidden }, hideAmounts, sync, loading) }
            if (!sync.smsGranted) item { SmsAccessCard(onGrantSms) }
            else if (sync.error != null) item { ScanFailedCard(onRefresh) }

            if (!loading && accounts.isEmpty()) {
                item {
                    EmptyState(
                        Icons.Filled.AccountBalanceWallet, "No accounts yet",
                        if (sync.smsGranted) "They appear by themselves when a bank SMS with a balance arrives. You can also add one by hand."
                        else "Allow SMS access and your accounts are found for you, or add one by hand."
                    ) {
                        OutlinedButton(onClick = onAddAccount, shape = ControlShape) { Text("Add account") }
                    }
                }
            } else if (accounts.isNotEmpty()) {
                item {
                    GroupedCard {
                        accounts.forEachIndexed { index, account ->
                            AccountBalanceRow(account, hideAmounts, showDivider = index != accounts.lastIndex) { onOpenAccount(account) }
                        }
                    }
                }
                item {
                    Text(
                        "Balances are the latest each bank reported, not live figures. Pull down to check for new SMS.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
            if (!loading && sync.smsGranted && showNotificationTip) item { NotificationTip(onEnableNotifications, onDismissNotificationTip) }
        }
    }
}

private fun checkedLine(sync: SyncStatus): String? = when {
    sync.scanning -> "checking your SMS…"
    sync.lastScan != null -> "SMS checked " + Format.shortTime(sync.lastScan.completedAt).replaceFirstChar { it.lowercase() }
    else -> null
}

@Composable
private fun TotalsHero(totals: List<Pair<String, BigDecimal>>, accountCount: Int, hiddenCount: Int, hidden: Boolean, sync: SyncStatus, loading: Boolean) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Brush.linearGradient(listOf(Color(0xFF0062CC), Color(0xFF4B49C8))), RoundedCornerShape(24.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val soft = Color.White.copy(alpha = 0.9f)
        Text("Total balance", color = soft, style = MaterialTheme.typography.bodyMedium)
        if (loading) {
            Text("Opening…", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        } else if (totals.isEmpty()) {
            Text("No balances yet", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        } else {
            totals.forEachIndexed { index, (code, total) ->
                FitText(
                    Format.amount(code, total, hidden),
                    style = if (index == 0) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    modifier = Modifier.semantics {
                        contentDescription = if (hidden) "$code total hidden" else "$code total ${Format.money(total)}"
                    }
                )
            }
            Text(
                listOfNotNull(
                    plural(accountCount, "account") + if (hiddenCount > 0) " ($hiddenCount not shown below)" else "",
                    checkedLine(sync)
                ).joinToString(" · "),
                color = soft, style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun SmsAccessCard(onGrantSms: () -> Unit) {
    GroupedCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("SMS access needed", style = MaterialTheme.typography.titleMedium)
            Text(
                "Your balances come from your bank's SMS alerts. Only bank alerts are kept, on this phone. Nothing is uploaded.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onGrantSms, shape = ControlShape, modifier = Modifier.fillMaxWidth()) { Text("Allow SMS access") }
        }
    }
}

@Composable
private fun ScanFailedCard(onRetry: () -> Unit) {
    GroupedCard {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Couldn't read your SMS", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
                Text("Balances below may be out of date.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onRetry) { Text("Try again") }
        }
    }
}

@Composable
private fun NotificationTip(onEnable: () -> Unit, onDismiss: () -> Unit) {
    GroupedCard {
        Row(Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Use OPay, PalmPay or Moniepoint? Their app alerts can update balances too.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onEnable) { Text("Turn on") }
            IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Dismiss this tip", modifier = Modifier.size(18.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountBalanceRow(account: BankAccountEntity, hidden: Boolean, showDivider: Boolean, onClick: () -> Unit) {
    val asAt = account.latestBalanceEventAt ?: account.lastReceivedAt
    val stale = asAt != null && System.currentTimeMillis() - asAt > STALE_AFTER_MILLIS
    val manual = account.latestBalanceSource == "MANUAL" || (account.latestBalanceSource == null && account.latestBalanceType == "MANUAL")
    val low = account.lowBalanceAlert?.toBigDecimalOrNull()?.let { limit ->
        account.latestBalanceAmount?.toBigDecimalOrNull()?.let { it < limit }
    } == true
    val stacked = largeText()

    val amount: @Composable (Modifier) -> Unit = { m ->
        Text(
            account.latestBalanceAmount?.let { Format.amount(account.currencyCode, BigDecimal(it), hidden) } ?: "No balance yet",
            style = if (account.latestBalanceAmount == null) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
            color = when {
                account.latestBalanceAmount == null -> MaterialTheme.colorScheme.onSurfaceVariant
                low && !hidden -> AppleSemantics.Negative
                else -> MaterialTheme.colorScheme.onSurface
            },
            textAlign = if (stacked) TextAlign.Start else TextAlign.End,
            maxLines = 1,
            modifier = m.semantics { if (hidden) contentDescription = "Balance hidden" }
        )
    }

    Box(Modifier.clickable(onClickLabel = "Open account details", onClick = onClick)) {
        GroupedRow(showDivider = showDivider, verticalPadding = 12.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BankBadge(account.institutionName, 40.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(account.displayName, style = MaterialTheme.typography.titleMedium, maxLines = if (stacked) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (!stacked) amount(Modifier)
                    }
                    if (stacked) amount(Modifier)
                    val details = listOfNotNull(
                        account.institutionName.takeIf { account.nickname != null },
                        AccountMatcher.displayMasked(account.accountIdentifier).takeIf { it.isNotEmpty() },
                        asAt?.let { (if (manual) "you set it " else "as at ") + Format.shortTime(it).replaceFirstChar { c -> c.lowercase() } }
                    )
                    if (details.isNotEmpty()) {
                        Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!account.isIncluded || stale || low) {
                        FlowRow(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (low) StatusPill("Below your alert", AppleSemantics.Negative)
                            if (!account.isIncluded) StatusPill("Not in total", MaterialTheme.colorScheme.onSurfaceVariant)
                            if (stale) StatusPill("No update in 7+ days", AppleSemantics.Warning)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StatusPill(text: String, tint: Color) {
    Surface(shape = RoundedCornerShape(8.dp), color = tint.copy(alpha = 0.12f)) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = tint, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
    }
}
