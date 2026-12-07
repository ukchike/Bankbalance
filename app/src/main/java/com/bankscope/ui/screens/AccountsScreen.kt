package com.bankscope.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bankscope.data.AccountMatcher
import com.bankscope.data.BankAccountEntity
import com.bankscope.ui.BankBadge
import com.bankscope.ui.components.GroupedCard
import com.bankscope.ui.components.GroupedRow
import com.bankscope.ui.components.LargeTitleHeader
import com.bankscope.ui.components.appleCardShadow

@Composable
fun AccountsScreen(
    accounts: List<BankAccountEntity>,
    onIncludeChange: (String, Boolean) -> Unit,
    onHiddenChange: (String, Boolean) -> Unit,
    onMove: (String, Int) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingDelete by remember { mutableStateOf<BankAccountEntity?>(null) }
    if (accounts.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No accounts yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { LargeTitleHeader("Accounts", "Order, visibility and totals") }
        itemsIndexed(accounts, key = { _, a -> a.accountId }) { index, account ->
            val label = "${account.displayName} ${AccountMatcher.displayMasked(account.accountIdentifier)}"
            GroupedCard(Modifier.appleCardShadow()) {
                GroupedRow(showDivider = true, verticalPadding = 10.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        BankBadge(account.institutionName, 40.dp)
                        Column(Modifier.weight(1f)) {
                            Text(account.displayName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                listOf(account.institutionName, AccountMatcher.displayMasked(account.accountIdentifier), account.currencyCode).filter { it.isNotEmpty() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onMove(account.accountId, -1) }, enabled = index > 0) {
                            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move $label up")
                        }
                        IconButton(onClick = { onMove(account.accountId, 1) }, enabled = index < accounts.lastIndex) {
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move $label down")
                        }
                    }
                }
                ToggleRow("Include in totals", "Exclude without deleting history.", account.isIncluded) { onIncludeChange(account.accountId, it) }
                ToggleRow("Show on dashboard", "Hidden accounts still update in the background.", !account.isHidden) { onHiddenChange(account.accountId, !it) }
                GroupedRow(showDivider = false, verticalPadding = 8.dp) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Delete account", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { pendingDelete = account }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
    pendingDelete?.let { account ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            shape = RoundedCornerShape(20.dp),
            title = { Text("Delete ${account.displayName} ${AccountMatcher.displayMasked(account.accountIdentifier)}?") },
            text = { Text("This permanently deletes the account and all of its balance and transaction history. A later bank SMS may add it again.") },
            confirmButton = { TextButton(onClick = { onDelete(account.accountId); pendingDelete = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
fun ToggleRow(title: String, detail: String?, checked: Boolean, enabled: Boolean = true, showDivider: Boolean = true, onChange: (Boolean) -> Unit) {
    GroupedRow(showDivider = showDivider, verticalPadding = 12.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
        }
    }
}
