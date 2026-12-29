package com.bankscope.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import com.bankscope.data.AccountMatcher
import com.bankscope.data.BalanceObservationEntity
import com.bankscope.data.BankAccountEntity
import com.bankscope.ui.BankBadge
import com.bankscope.ui.BankBrand
import com.bankscope.ui.Format
import com.bankscope.ui.Sparkline
import com.bankscope.ui.SyncStatus
import com.bankscope.ui.components.GroupedCard
import com.bankscope.ui.components.GroupedRow
import com.bankscope.ui.components.LargeTitleHeader
import com.bankscope.ui.components.appleCardShadow
import com.bankscope.ui.theme.AppleSemantics
import java.math.BigDecimal

private const val STALE_AFTER_MILLIS = 7L * 24 * 60 * 60 * 1000

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    accounts: List<BankAccountEntity>,
    loading: Boolean,
    totals: List<Pair<String, BigDecimal>>,
    /** Accounts behind the totals; may include ones hidden from the list. */
    totalAccounts: List<BankAccountEntity>,
    history: Map<String, List<BalanceObservationEntity>>,
    sync: SyncStatus,
    hideAmounts: Boolean,
    onRefresh: () -> Unit,
    onGrantSms: () -> Unit,
    onEnableNotifications: () -> Unit,
    onOpenAccount: (BankAccountEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    PullToRefreshBox(isRefreshing = sync.scanning, onRefresh = onRefresh, modifier = modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item { LargeTitleHeader("Balances", lastScanLine(sync)) }
            item { TotalsHero(totals, totalAccounts.size, totalAccounts.count { it.isHidden }, hideAmounts, sync.smsGranted, loading) }
            if (!sync.smsGranted || !sync.notificationsGranted || sync.error != null) {
                item { SyncCard(sync, onGrantSms, onEnableNotifications) }
            }
            item { Text("Accounts", style = MaterialTheme.typography.titleLarge) }
            if (loading) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            } else if (accounts.isEmpty()) {
                item {
                    Text(
                        "No accounts yet. They're added automatically from bank SMS, or tap + to add one by hand.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(accounts, key = { it.accountId }) { account ->
                    AccountBalanceCard(account, history[account.accountId].orEmpty(), hideAmounts) { onOpenAccount(account) }
                }
            }
            item {
                Text(
                    "Pull down to check for new bank SMS. Balances are the latest your bank reported, not live figures. Tap an account for history, nickname and alerts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun lastScanLine(sync: SyncStatus): String = when {
    sync.scanning -> "Checking your SMS…"
    sync.lastScan != null -> "Updated ${Format.time(sync.lastScan.completedAt)}"
    else -> "All your accounts, from your bank SMS"
}

@Composable
private fun TotalsHero(totals: List<Pair<String, BigDecimal>>, accountCount: Int, hiddenCount: Int, hidden: Boolean, smsGranted: Boolean, loading: Boolean) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .appleCardShadow()
            .background(Brush.linearGradient(listOf(Color(0xFF0062CC), Color(0xFF4B49C8))), shape)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("Total balance", color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium)
        if (loading) {
            Text("Opening…", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        } else if (totals.isEmpty()) {
            Text("No balances yet", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                if (smsGranted) "Accounts appear automatically once a bank SMS with a balance is found."
                else "Allow SMS access and your balances will be found automatically.",
                color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall
            )
        } else {
            totals.forEachIndexed { index, (code, total) ->
                Text(
                    Format.amount(code, total, hidden),
                    color = Color.White,
                    style = if (index == 0) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics {
                        contentDescription = if (hidden) "$code total hidden" else "$code total ${Format.money(total)}"
                    }
                )
            }
            Text(
                "$accountCount account(s)" + (if (hiddenCount > 0) ", $hiddenCount not shown below" else "") + " · totals kept separate per currency",
                color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun SyncCard(sync: SyncStatus, onGrantSms: () -> Unit, onEnableNotifications: () -> Unit) {
    GroupedCard(Modifier.appleCardShadow()) {
        if (!sync.smsGranted || sync.error != null) {
            GroupedRow(showDivider = !sync.notificationsGranted, verticalPadding = 14.dp) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(if (!sync.smsGranted) "SMS access needed" else "Last scan failed", style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (!sync.smsGranted) "BankBalance reads only bank alerts, on this phone. Nothing is uploaded." else sync.error.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (sync.smsGranted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!sync.smsGranted) Button(onClick = onGrantSms, shape = RoundedCornerShape(12.dp)) { Text("Allow") }
                }
            }
        }
        if (!sync.notificationsGranted) {
            GroupedRow(showDivider = false, verticalPadding = 12.dp) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Optional: also read alerts from banking apps (OPay, PalmPay, Moniepoint…)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onEnableNotifications) { Text("Enable") }
                }
            }
        }
    }
}

@Composable
private fun AccountBalanceCard(
    account: BankAccountEntity,
    history: List<BalanceObservationEntity>,
    hidden: Boolean,
    onClick: () -> Unit
) {
    val asAt = account.latestBalanceEventAt ?: account.lastReceivedAt
    val isStale = asAt != null && System.currentTimeMillis() - asAt > STALE_AFTER_MILLIS
    val manual = account.latestBalanceSource == "MANUAL" || (account.latestBalanceSource == null && account.latestBalanceType == "MANUAL")
    val low = account.lowBalanceAlert?.toBigDecimalOrNull()?.let { limit ->
        account.latestBalanceAmount?.toBigDecimalOrNull()?.let { it < limit }
    } == true
    GroupedCard(Modifier.appleCardShadow().clickable(onClickLabel = "Open account details", onClick = onClick)) {
        GroupedRow(showDivider = false, verticalPadding = 14.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BankBadge(account.institutionName)
                    Column(Modifier.weight(1f)) {
                        Text(account.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        val sub = listOfNotNull(
                            account.institutionName.takeIf { account.nickname != null },
                            AccountMatcher.displayMasked(account.accountIdentifier).takeIf { it.isNotEmpty() }
                        ).joinToString(" · ")
                        if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Sparkline(history, BankBrand.color(account.institutionName), Modifier.size(width = 56.dp, height = 24.dp))
                }
                Text(
                    account.latestBalanceAmount?.let { Format.amount(account.currencyCode, BigDecimal(it), hidden) } ?: "No balance yet",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (low) AppleSemantics.Negative else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { if (hidden) contentDescription = "Balance hidden" }
                )
                if (asAt != null) {
                    Text(
                        "As at ${Format.time(asAt)} · ${Format.sourceLabel(account.latestBalanceSource, account.latestBalanceType)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!account.isIncluded || manual || isStale || low) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (low) StatusPill("Below your alert", AppleSemantics.Negative)
                        if (!account.isIncluded) StatusPill("Excluded from totals", MaterialTheme.colorScheme.onSurfaceVariant)
                        if (manual) StatusPill("Manually set", AppleSemantics.Warning)
                        if (isStale) StatusPill("Not updated in 7+ days", AppleSemantics.Warning)
                    }
                }
            }
        }
    }
}

@Composable
fun StatusPill(text: String, tint: Color) {
    Surface(shape = RoundedCornerShape(8.dp), color = tint.copy(alpha = 0.14f)) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = tint, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}
