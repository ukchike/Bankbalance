package com.bankscope.ui.screens

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.ui.text.input.VisualTransformation
import com.bankscope.parser.Institutions
import com.bankscope.ui.theme.ControlShape
import com.bankscope.ui.theme.DialogShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.bankscope.backup.BackupCrypto
import com.bankscope.data.AccountMatcher
import com.bankscope.data.BankAccountEntity
import java.math.BigDecimal

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddAccountDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, String?, String?) -> Unit
) {
    var bank by remember { mutableStateOf("") }
    var identifier by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf("NGN") }
    var type by remember { mutableStateOf("") }
    var balance by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DialogShape,
        title = { Text("Add bank account", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(bank, { bank = it; error = null }, label = { Text("Bank") }, singleLine = true, shape = ControlShape, modifier = Modifier.fillMaxWidth())
                val suggestions = Institutions.names.filter { bank.isNotBlank() && it.contains(bank.trim(), ignoreCase = true) && !it.equals(bank.trim(), ignoreCase = true) }.take(3)
                if (suggestions.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        suggestions.forEach { SuggestionChip(onClick = { bank = it; error = null }, label = { Text(it) }) }
                    }
                }
                OutlinedTextField(identifier, { identifier = it }, label = { Text("Account number") }, supportingText = { Text("The last 3 or 4 digits are enough") }, singleLine = true, shape = ControlShape, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(currency, { currency = it.uppercase().take(3) }, label = { Text("Currency, e.g. NGN or USD") }, singleLine = true, shape = ControlShape, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(type, { type = it }, label = { Text("Account type (optional)") }, singleLine = true, shape = ControlShape, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    balance, { balance = it; error = null },
                    label = { Text("Latest balance (optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = ControlShape,
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(
                shape = ControlShape,
                onClick = {
                    val validAmount = balance.isBlank() || runCatching {
                        BigDecimal(balance.replace(",", ""))
                    }.isSuccess
                    when {
                        bank.isBlank() || identifier.isBlank() || currency.trim().length != 3 ->
                            error = "Enter the bank, account number and a 3-letter currency."
                        !validAmount -> error = "Enter a valid balance amount."
                        else -> onSave(bank, identifier, currency, type, balance.replace(",", "").takeIf { it.isNotBlank() })
                    }
                }
            ) { Text("Save account") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun AdjustBalanceDialog(
    account: BankAccountEntity,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var amount by remember { mutableStateOf(account.latestBalanceAmount.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DialogShape,
        title = { Text("Adjust balance", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "${account.displayName} ${AccountMatcher.displayMasked(account.accountIdentifier)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    amount, { amount = it; error = null },
                    label = { Text("Correct balance") },
                    prefix = { Text(com.bankscope.ui.Format.symbol(account.currencyCode)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = ControlShape,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "The next bank SMS with a balance will replace it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(
                shape = ControlShape,
                onClick = {
                    val valid = runCatching { BigDecimal(amount.trim().replace(",", "")) }.isSuccess
                    if (!valid) error = "Enter a valid balance amount." else onSave(amount)
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Password entry for encrypted backups. When [confirm] is true the password must be typed twice. */
@Composable
fun BackupPasswordDialog(title: String, explanation: String, confirm: Boolean, onDismiss: () -> Unit, onSubmit: (CharArray) -> Unit) {
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var again by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DialogShape,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    password, { password = it; error = null }, label = { Text("Password") }, singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = if (visible) "Hide password" else "Show password")
                        }
                    },
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    shape = ControlShape, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                if (confirm) OutlinedTextField(
                    again, { again = it; error = null }, label = { Text("Repeat password") }, singleLine = true,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    shape = ControlShape, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(shape = ControlShape, onClick = {
                when {
                    confirm && password.length < BackupCrypto.MIN_PASSWORD_LENGTH -> error = "Use at least ${BackupCrypto.MIN_PASSWORD_LENGTH} characters."
                    confirm && password != again -> error = "The passwords don't match."
                    password.isEmpty() -> error = "Enter the password."
                    else -> onSubmit(password.toCharArray())
                }
            }) { Text("Continue") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
