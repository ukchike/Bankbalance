package com.bankscope.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.bankscope.data.AccountMatcher
import com.bankscope.data.BankAccountEntity
import com.bankscope.ui.BankBadge
import com.bankscope.ui.components.EmptyState
import com.bankscope.ui.components.GroupedCard
import com.bankscope.ui.components.GroupedRow
import com.bankscope.ui.theme.ControlShape
import com.bankscope.ui.theme.DialogShape

/** Order, visibility, totals and deletion. One row per account; tapping it shows its options. */
@Composable
fun AccountsScreen(
    accounts: List<BankAccountEntity>,
    loading: Boolean,
    onIncludeChange: (String, Boolean) -> Unit,
    onHiddenChange: (String, Boolean) -> Unit,
    onMove: (String, Int) -> Unit,
    onDelete: (String) -> Unit,
    onAddAccount: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingDelete by remember { mutableStateOf<BankAccountEntity?>(null) }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (accounts.isEmpty()) {
            if (!loading) item {
                EmptyState(Icons.Filled.AccountBalanceWallet, "No accounts yet", "Accounts found in your bank SMS can be reordered, hidden or deleted here.") {
                    OutlinedButton(onClick = onAddAccount, shape = ControlShape) { Text("Add account") }
                }
            }
        } else {
            item {
                Text(
                    "Tap an account to move it, hide it or leave it out of your total.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        itemsIndexed(accounts, key = { _, a -> a.accountId }) { index, account ->
            val masked = AccountMatcher.displayMasked(account.accountIdentifier)
            val label = "${account.displayName} $masked"
            val open = openId == account.accountId
            GroupedCard(Modifier.animateItem()) {
                Box(
                    Modifier.clickable(onClickLabel = if (open) "Close options" else "Show options") { openId = if (open) null else account.accountId }
                        .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
                ) {
                    GroupedRow(showDivider = open, verticalPadding = 12.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            BankBadge(account.institutionName, 40.dp)
                            Column(Modifier.weight(1f)) {
                                Text(account.displayName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    listOfNotNull(
                                        account.institutionName.takeIf { account.nickname != null }, masked.takeIf { it.isNotEmpty() }, account.currencyCode,
                                        "hidden".takeIf { account.isHidden }, "not in total".takeIf { !account.isIncluded }
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                AnimatedVisibility(open) {
                    Column {
                        ToggleRow("Include in total", null, account.isIncluded) { onIncludeChange(account.accountId, it) }
                        ToggleRow("Show on Balances", "A hidden account still updates.", !account.isHidden) { onHiddenChange(account.accountId, !it) }
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
                            TextButton(onClick = { onMove(account.accountId, -1) }, enabled = index > 0, modifier = Modifier.semantics { contentDescription = "Move $label up" }) { Text("Move up") }
                            TextButton(onClick = { onMove(account.accountId, 1) }, enabled = index < accounts.lastIndex, modifier = Modifier.semantics { contentDescription = "Move $label down" }) { Text("Move down") }
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { pendingDelete = account }, modifier = Modifier.semantics { contentDescription = "Delete $label" }) {
                                Text("Delete…", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
    pendingDelete?.let { account ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            shape = DialogShape,
            title = { Text("Delete ${account.displayName} ${AccountMatcher.displayMasked(account.accountIdentifier)}?") },
            text = { Text("Its balance and transaction history will be deleted from this phone. If the bank sends a new SMS, the account is added again. To keep it out of sight, turn off “Show on Balances” instead.") },
            confirmButton = { TextButton(onClick = { onDelete(account.accountId); pendingDelete = null }) { Text("Delete account", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }
}

/** The whole row switches, not just the small control at the end. */
@Composable
fun ToggleRow(title: String, detail: String?, checked: Boolean, enabled: Boolean = true, showDivider: Boolean = true, onChange: (Boolean) -> Unit) {
    Box(Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)) {
        GroupedRow(showDivider = showDivider, verticalPadding = 8.dp) {
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge)
                    detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                Switch(checked = checked, onCheckedChange = null, enabled = enabled)
            }
        }
    }
}
