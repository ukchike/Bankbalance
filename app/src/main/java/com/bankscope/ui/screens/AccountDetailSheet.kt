package com.bankscope.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.bankscope.data.AccountMatcher
import com.bankscope.data.BalanceObservationEntity
import com.bankscope.data.BankAccountEntity
import com.bankscope.ui.BankBadge
import com.bankscope.ui.Format
import com.bankscope.ui.Sparkline
import com.bankscope.ui.components.FitText
import com.bankscope.ui.components.SheetSystemBars
import com.bankscope.ui.theme.ControlShape
import java.math.BigDecimal

private const val SHORT_HISTORY = 5
private const val LONG_HISTORY = 50

/** Everything about one account: balance and when it was reported, history, nickname and low-balance alert. */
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
    val savedAlert = account.lowBalanceAlert?.toBigDecimalOrNull()?.let(Format::money).orEmpty()
    var nickname by remember(account.accountId, account.nickname) { mutableStateOf(account.nickname.orEmpty()) }
    var alert by remember(account.accountId, savedAlert) { mutableStateOf(savedAlert) }
    var alertError by remember { mutableStateOf<String?>(null) }
    var showAll by remember { mutableStateOf(false) }
    val masked = AccountMatcher.displayMasked(account.accountIdentifier)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        SheetSystemBars()
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BankBadge(account.institutionName, 48.dp)
                Column {
                    Text(account.displayName, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                    Text(
                        listOfNotNull(account.institutionName.takeIf { account.nickname != null }, masked.takeIf { it.isNotEmpty() }, account.currencyCode).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Column {
                FitText(
                    account.latestBalanceAmount?.let { Format.amount(account.currencyCode, BigDecimal(it), hideAmounts) } ?: "No balance yet",
                    style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSurface
                )
                (account.latestBalanceEventAt ?: account.lastReceivedAt)?.let {
                    Text(
                        "As at ${Format.time(it)}, ${Format.sourceLabel(account.latestBalanceSource, account.latestBalanceType)}",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            FilledTonalButton(onClick = onAdjust, shape = ControlShape, modifier = Modifier.fillMaxWidth()) { Text("Balance looks wrong? Correct it") }

            SheetHeading("Balance history")
            if (history.size >= 3 && !hideAmounts) {
                Sparkline(history, MaterialTheme.colorScheme.primary, Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp, vertical = 4.dp))
            }
            if (history.isEmpty()) {
                Text("No history yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            history.asReversed().take(if (showAll) LONG_HISTORY else SHORT_HISTORY).forEach { obs ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
            if (history.size > SHORT_HISTORY) {
                TextButton(onClick = { showAll = !showAll }) { Text(if (showAll) "Show less" else "Show more") }
            }

            HorizontalDivider()
            SavableField(
                value = nickname, onValue = { nickname = it.take(30) }, changed = nickname.trim() != account.nickname.orEmpty(),
                label = "Nickname", placeholder = "e.g. Salary, Savings", onSave = { onSaveNickname(nickname) }
            )
            SavableField(
                value = alert, onValue = { alert = it; alertError = null }, changed = alert.trim() != savedAlert,
                label = "Low-balance alert", placeholder = "Off", prefix = Format.symbol(account.currencyCode), number = true, error = alertError,
                hint = "You get a notification when a new balance is lower. Leave empty for no alert.",
                onSave = {
                    val clean = alert.trim().replace(",", "")
                    if (clean.isNotEmpty() && clean.toBigDecimalOrNull() == null) alertError = "Enter an amount, for example 5,000" else onSaveAlert(alert)
                }
            )
        }
    }
}

@Composable
private fun SheetHeading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp).semantics { heading() })
}

/** A field with its own Save, which is only active while there is something to save. */
@Composable
private fun SavableField(
    value: String, onValue: (String) -> Unit, changed: Boolean, label: String, placeholder: String, onSave: () -> Unit,
    prefix: String? = null, number: Boolean = false, error: String? = null, hint: String? = null
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value, onValue,
            label = { Text(label) }, placeholder = { Text(placeholder) },
            prefix = prefix?.let { { Text(it) } },
            isError = error != null,
            keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
            singleLine = true, shape = ControlShape, modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onSave, enabled = changed) { Text(if (changed || value.isEmpty()) "Save" else "Saved") }
    }
    (error ?: hint)?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
