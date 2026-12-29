package com.bankscope.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import com.bankscope.ui.components.SectionTitle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bankscope.BuildConfig
import com.bankscope.ui.components.GroupedCard
import com.bankscope.ui.components.GroupedRow
import com.bankscope.ui.components.PillSegmentedControl

data class SettingsState(
    val appLock: Boolean,
    val appLockAvailable: Boolean,
    val secureScreen: Boolean,
    val hideAmounts: Boolean,
    val theme: String,
    val scanning: Boolean,
    val notificationsGranted: Boolean,
    val autoBackup: com.bankscope.backup.AutoBackup.Status
)

class SettingsActions(
    val onAppLock: (Boolean) -> Unit,
    val onSecureScreen: (Boolean) -> Unit,
    val onHideAmounts: (Boolean) -> Unit,
    val onTheme: (String) -> Unit,
    val onRescan: () -> Unit,
    val onNotificationAccess: () -> Unit,
    val onDiagnostics: () -> Unit,
    val onBackup: () -> Unit,
    val onRestore: () -> Unit,
    val onExportPlain: () -> Unit,
    val onAutoBackupOn: () -> Unit,
    val onAutoBackupOff: () -> Unit,
    val onAutoBackupNow: () -> Unit
)

private val THEMES = listOf("SYSTEM", "LIGHT", "DARK")

@Composable
fun SettingsScreen(state: SettingsState, actions: SettingsActions, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { SectionTitle("Privacy & security") }
        item {
            GroupedCard {
                ToggleRow(
                    "App lock",
                    if (state.appLockAvailable) "Ask for fingerprint, face or phone PIN when BankBalance opens."
                    else "Set a screen lock on your phone first (Settings › Security).",
                    state.appLock, enabled = state.appLockAvailable, onChange = actions.onAppLock
                )
                ToggleRow("Block screenshots", "Also blanks the app in the recent-apps view.", state.secureScreen, onChange = actions.onSecureScreen)
                ToggleRow("Hide balances", "Shows •••••• in the app, on widgets and in alerts. Same as the eye button.", state.hideAmounts, showDivider = false, onChange = actions.onHideAmounts)
            }
        }

        item { SectionTitle("Appearance") }
        item {
            GroupedCard {
                GroupedRow(showDivider = false, verticalPadding = 12.dp) {
                    PillSegmentedControl(
                        options = listOf("System", "Light", "Dark"),
                        selectedIndex = THEMES.indexOf(state.theme).coerceAtLeast(0),
                        onSelect = { actions.onTheme(THEMES[it]) }
                    )
                }
            }
        }

        item { SectionTitle("Reading bank alerts") }
        item {
            GroupedCard {
                ActionRow("Rescan all SMS", "Reads the last 180 days again. Try this if a balance looks wrong.", if (state.scanning) "Scanning…" else "Rescan", !state.scanning, actions.onRescan)
                ActionRow("Banking-app notifications", if (state.notificationsGranted) "On. Alerts from OPay, PalmPay, Moniepoint and others are read too." else "Off. Only SMS are read.", "Open", true, actions.onNotificationAccess)
                ActionRow("Diagnostics", "Which alerts were read or ignored, and why.", "View", true, actions.onDiagnostics, showDivider = false)
            }
        }

        item { SectionTitle("Backup") }
        item {
            GroupedCard {
                val auto = state.autoBackup
                if (auto.enabled) {
                    val detail = buildString {
                        append("Every week to “${auto.folderName ?: "your folder"}”. Keeps the last ${com.bankscope.backup.AutoBackup.KEEP}. ")
                        append(auto.lastAt?.let { "Last: " + com.bankscope.ui.Format.time(it) + "." } ?: "First backup running…")
                    }
                    ActionRow("Automatic weekly backup", detail, "Back up now", true, actions.onAutoBackupNow)
                    auto.lastError?.let { err ->
                        GroupedRow(verticalPadding = 8.dp) {
                            Text("Last automatic backup failed: $err", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    ActionRow("Turn off automatic backup", "Existing backup files are kept.", "Turn off", true, actions.onAutoBackupOff)
                } else {
                    ActionRow("Automatic weekly backup", "Off. Saves an encrypted file to a folder you choose.", "Turn on", true, actions.onAutoBackupOn)
                }
                ActionRow("Back up once", "One encrypted file with everything. Use it when changing phones.", "Back up", true, actions.onBackup)
                ActionRow("Restore from backup", "Adds a backup's accounts and history to this phone.", "Restore", true, actions.onRestore)
                ActionRow("Export as plain file", "JSON, not encrypted. Anyone with the file can read it.", "Export", true, actions.onExportPlain, showDivider = false)
            }
        }

        item {
            Text(
                "BankBalance ${BuildConfig.VERSION_NAME}. Your data stays on this phone in an encrypted database; nothing is uploaded and there is no account or login.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp)
            )
        }
    }
}

/** The whole row is the button; the coloured word at the end says what it does. */
@Composable
private fun ActionRow(title: String, detail: String, button: String, enabled: Boolean, onClick: () -> Unit, showDivider: Boolean = true) {
    Box(Modifier.clickable(enabled = enabled, role = Role.Button, onClickLabel = button, onClick = onClick)) {
        GroupedRow(showDivider = showDivider, verticalPadding = 12.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge)
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(button, style = MaterialTheme.typography.labelLarge, color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
