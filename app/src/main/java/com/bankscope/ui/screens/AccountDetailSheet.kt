package com.bankscope.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.bankscope.data.AccountMatcher
import com.bankscope.data.BalanceObservationEntity
import com.bankscope.data.BankAccountEntity
import com.bankscope.ui.BankBadge
import com.bankscope.ui.BankBrand
import com.bankscope.ui.Format
import com.bankscope.ui.Sparkline
import java.math.BigDecimal

/** Everything about one account: history, nickname, low-balance alert and manual correction. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountDetailSheet(
    account: BankAccountEntity,
    history: List<BalanceObservationEntity>,
    hideAmounts: Boolean,
    onDismiss: () -> Unit,
    onSaveNickname: (String) -> Unit,
    onSaveAlert: (String) -> Unit,
    onAdjust: () -> Unit
) {
    var nickname by remember(account.accountId) { mutableStateOf(account.nickname.orEmpty()) }
    var alert by remember(account.accountId) {
        mutableStateOf(account.lowBalanceAlert?.toBigDecimalOrNull()?.let(Format::money).orEmpty())
    }
    var alertError by remember { mutableStateOf<String?>(null) }
    val masked = AccountMatcher.displayMasked(account.accountIdentifier)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BankBadge(account.institutionName, 52.dp)
                Column {
                    Text(account.displayName, style = MaterialTheme.typography.titleLarge)
                    Text(
                        listOfNotNull(account.institutionName, masked.takeIf { it.isNotEmpty() }, account.currencyCode).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                account.latestBalanceAmount?.let { Format.amount(account.currencyCode, BigDecimal(it), hideAmounts) } ?: "No balance yet",
                style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold
            )
            if (history.size >= 2 && !hideAmounts) {
                Sparkline(history, BankBrand.color(account.institutionName), Modifier.fillMaxWidth().height(64.dp))
            }
            Button(onClick = onAdjust, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) { Text("Adjust balance") }

            HorizontalDivider()
            Text("Nickname", style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    nickname, { nickname = it.take(30) },
                    placeholder = { Text("e.g. Salary, Savings") },
                    singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { onSaveNickname(nickname) }) { Text("Save") }
            }

            Text("Low-balance alert", style = MaterialTheme.typography.titleSmall)
            Text(
                "Get a notification when a new balance is below this amount. Leave empty to turn off.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    alert, { alert = it; alertError = null },
                    prefix = { Text(Format.symbol(account.currencyCode)) },
                    placeholder = { Text("Off") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = alertError != null,
                    supportingText = alertError?.let { { Text(it) } },
                    singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)
                )
                TextButton(onClick = {
                    val clean = alert.trim().replace(",", "")
                    if (clean.isNotEmpty() && clean.toBigDecimalOrNull() == null) alertError = "Enter an amount" else onSaveAlert(alert)
                }) { Text("Save") }
            }

            HorizontalDivider()
            Text("Balance history", style = MaterialTheme.typography.titleSmall)
            if (history.isEmpty()) {
                Text("No history yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            history.asReversed().take(15).forEach { obs ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(Format.time(obs.eventAt ?: obs.receivedAt), style = MaterialTheme.typography.bodyMedium)
                        Text(Format.sourceLabel(obs.sourceType, obs.balanceType), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        obs.amount.toBigDecimalOrNull()?.let { Format.amount(obs.currencyCode, it, hideAmounts) } ?: obs.amount,
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}
