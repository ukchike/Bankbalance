package com.bankscope

import android.os.Bundle
import android.Manifest
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.List as ListIcon
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.bankscope.notifications.NotificationAccess
import com.bankscope.notifications.SmsInboxImporter
import com.bankscope.notifications.SmsScanResult
import com.bankscope.notifications.SmsScanState
import com.bankscope.notifications.NotificationDiagnostics
import com.bankscope.data.AccountMatcher
import com.bankscope.data.BankAccountEntity
import com.bankscope.data.BankAccountRepository
import com.bankscope.data.BankBalanceDatabase
import com.bankscope.data.DataExporter
import com.bankscope.ui.components.GroupedCard
import com.bankscope.ui.components.GroupedRow
import com.bankscope.ui.components.InitialsAvatar
import com.bankscope.ui.components.LargeTitleHeader
import com.bankscope.ui.components.appleCardShadow
import com.bankscope.ui.theme.AppleSemantics
import com.bankscope.ui.theme.BankBalanceTheme
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** Bumped every time the app comes to the foreground, which triggers an SMS scan. */
    private val resumeCount = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dao = BankBalanceDatabase.getInstance(this).bankAccountDao()
        val repository = BankAccountRepository(dao)
        com.bankscope.widget.BalanceRefreshWorker.schedule(this)
        setContent { BankBalanceApp(repository, dao, resumeCount.intValue) }
    }

    override fun onResume() {
        super.onResume()
        resumeCount.intValue++
    }
}

private enum class AppTab(val label: String) { DASHBOARD("Dashboard"), ACCOUNTS("Accounts"), TRANSACTIONS("Transactions") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BankBalanceApp(repository: BankAccountRepository, dao: com.bankscope.data.BankAccountDao, resumeCount: Int) {
    var selectedTab by remember { mutableStateOf(AppTab.DASHBOARD) }
    var showAddDialog by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }
    var diagnosticSnapshot by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var exportMessage by remember { mutableStateOf<String?>(null) }
    var adjustingAccount by remember { mutableStateOf<BankAccountEntity?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exportDataLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                val json = DataExporter.toJson(
                    accounts = dao.getAllAccountsOnce(),
                    observations = dao.getAllObservationsOnce(),
                    transactions = dao.getAllTransactionsOnce(),
                    budgets = dao.getAllBudgetsOnce()
                )
                val result = runCatching {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(json) }
                }
                exportMessage = if (result.isSuccess) "Data exported." else "Export failed: ${result.exceptionOrNull()?.message ?: "Unknown error"}"
            }
        }
    }
    val importer = remember { SmsInboxImporter(context, dao) }
    var smsGranted by remember { mutableStateOf(importer.hasPermission()) }
    var lastScan by remember { mutableStateOf(SmsScanState(context).lastResult) }
    var scanError by remember { mutableStateOf<String?>(null) }

    fun runScan(full: Boolean) {
        if (scanning || !importer.hasPermission()) return
        scanning = true
        scanError = null
        scope.launch {
            runCatching { importer.scan(fullRescan = full) }
                .onSuccess { result -> if (result != null) lastScan = result }
                .onFailure { scanError = it.message ?: it.javaClass.simpleName }
            scanning = false
        }
    }

    val smsPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        smsGranted = results[Manifest.permission.READ_SMS] == true || importer.hasPermission()
        if (smsGranted) runScan(full = true)
    }
    val onboarding = remember { context.getSharedPreferences("onboarding", 0) }
    LaunchedEffect(Unit) {
        val receiveGranted = androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        // "v2": users upgrading from the old manual-import build may have READ_SMS but not the
        // RECEIVE_SMS needed for live updates, so they're asked once more.
        if ((!importer.hasPermission() || !receiveGranted) && !onboarding.getBoolean("asked_sms_v2", false)) {
            onboarding.edit().putBoolean("asked_sms_v2", true).apply()
            smsPermissionLauncher.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS))
        }
    }
    LaunchedEffect(resumeCount) {
        smsGranted = importer.hasPermission()
        if (smsGranted) runScan(full = false)
    }
    val requestSms = { smsPermissionLauncher.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)) }
    val appearance = remember { context.getSharedPreferences("appearance", 0) }
    var themeChoice by remember { mutableStateOf(appearance.getString("theme", "SYSTEM") ?: "SYSTEM") }
    var showThemeMenu by remember { mutableStateOf(false) }
    val useDarkTheme = when (themeChoice) {
        "DARK" -> true
        "LIGHT" -> false
        else -> androidx.compose.foundation.isSystemInDarkTheme()
    }
    val accounts by repository.observeAll().collectAsState(initial = emptyList())
    // Any change made in the app (scan, manual adjust, add/delete/hide) is reflected on the widgets.
    LaunchedEffect(accounts) { com.bankscope.widget.BalanceWidgets.updateAll(context) }
    val visibleAccounts = accounts.filter { !it.isHidden }
    val totals = accounts.filter { it.isIncluded && it.latestBalanceAmount != null }
        .groupBy { it.currencyCode }
        .mapValues { (_, rows) ->
            rows.fold(BigDecimal.ZERO) { total, account ->
                total + BigDecimal(account.latestBalanceAmount!!)
            }
        }

    BankBalanceTheme(useDarkTheme = useDarkTheme) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.92f)
                    ),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            androidx.compose.foundation.Image(
                                painter = androidx.compose.ui.res.painterResource(R.drawable.ic_logo),
                                contentDescription = null,
                                modifier = Modifier.size(30.dp)
                            )
                            Text("BankBalance", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge)
                        }
                    },
                    actions = {
                        IconButton(onClick = { showAddDialog = true }) {
                            Icon(Icons.Filled.Add, contentDescription = "Add account")
                        }
                        Box {
                            IconButton(onClick = { showOverflowMenu = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "More")
                            }
                            DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                                DropdownMenuItem(text = { Text("Theme: " + themeChoice.lowercase().replaceFirstChar { it.uppercase() }) }, onClick = { showOverflowMenu = false; showThemeMenu = true })
                                DropdownMenuItem(text = { Text("Diagnostics") }, leadingIcon = { Icon(Icons.Filled.Sms, null) }, onClick = {
                                    diagnosticSnapshot = NotificationDiagnostics(context).snapshot(); showDiagnostics = true; showOverflowMenu = false
                                })
                                DropdownMenuItem(text = { Text("Notification access") }, leadingIcon = { Icon(Icons.Filled.Notifications, null) }, onClick = {
                                    NotificationAccess.openSettings(context); showOverflowMenu = false
                                })
                                DropdownMenuItem(
                                    text = { Text(if (scanning) "Scanning…" else "Rescan all SMS (last 180 days)") },
                                    enabled = !scanning,
                                    onClick = {
                                        showOverflowMenu = false
                                        if (importer.hasPermission()) runScan(full = true) else requestSms()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Export all data") },
                                    onClick = { exportDataLauncher.launch("bankbalance-export.json"); showOverflowMenu = false }
                                )
                            }
                            DropdownMenu(expanded = showThemeMenu, onDismissRequest = { showThemeMenu = false }) {
                                listOf("SYSTEM", "LIGHT", "DARK").forEach { choice ->
                                    DropdownMenuItem(text = { Text(choice.lowercase().replaceFirstChar { it.uppercase() }) }, onClick = {
                                        themeChoice = choice
                                        appearance.edit().putString("theme", choice).apply()
                                        showThemeMenu = false
                                    })
                                }
                            }
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    NavigationBarItem(
                        selected = selectedTab == AppTab.DASHBOARD,
                        onClick = { selectedTab = AppTab.DASHBOARD },
                        icon = { Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null) },
                        label = { Text("Dashboard") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == AppTab.ACCOUNTS,
                        onClick = { selectedTab = AppTab.ACCOUNTS },
                        icon = { Icon(Icons.AutoMirrored.Filled.ListIcon, contentDescription = null) },
                        label = { Text("Accounts") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == AppTab.TRANSACTIONS,
                        onClick = { selectedTab = AppTab.TRANSACTIONS },
                        icon = { Icon(Icons.Filled.Sms, contentDescription = null) },
                        label = { Text("Transactions") }
                    )
                }
            }
        ) { padding ->
            AnimatedContent(
                targetState = selectedTab,
                modifier = Modifier.padding(padding),
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 16 })
                        .togetherWith(fadeOut(tween(150)) + slideOutVertically(tween(150)) { -it / 16 })
                },
                label = "tab-content"
            ) { tab ->
                when (tab) {
                    AppTab.DASHBOARD -> DashboardScreen(
                        accounts = visibleAccounts,
                        totals = totals,
                        sync = SyncStatus(
                            smsGranted = smsGranted,
                            notificationsGranted = NotificationAccess.isGranted(context),
                            scanning = scanning,
                            lastScan = lastScan,
                            error = scanError
                        ),
                        onScanNow = { if (smsGranted) runScan(full = false) else requestSms() },
                        onGrantSms = requestSms,
                        onEnableNotifications = { NotificationAccess.openSettings(context) },
                        onAdjustBalance = { adjustingAccount = it }
                    )
                    AppTab.ACCOUNTS -> AccountsScreen(
                        accounts,
                        onIncludeChange = { id, value -> scope.launch { repository.setIncluded(id, value) } },
                        onHiddenChange = { id, value -> scope.launch { repository.setHidden(id, value) } },
                        onDeleteAccount = { id -> scope.launch { repository.deleteAccount(id) } }
                    )
                    AppTab.TRANSACTIONS -> TransactionHistoryScreen(dao, accounts)
                }
            }
        }

        if (showDiagnostics) AlertDialog(onDismissRequest = { showDiagnostics = false }, title = { Text("Capture diagnostics") }, text = { Column { Text("Notification access: " + if (NotificationAccess.isGranted(context)) "Granted" else "Not granted"); diagnosticSnapshot.forEach { (key, value) -> Text(key.replace("_", " ").replaceFirstChar { it.uppercase() } + ": " + value) } } }, confirmButton = { TextButton(onClick = { diagnosticSnapshot = NotificationDiagnostics(context).snapshot() }) { Text("Refresh") } }, dismissButton = { TextButton(onClick = { showDiagnostics = false }) { Text("Close") } })

        exportMessage?.let { message -> AlertDialog(onDismissRequest = { exportMessage = null }, title = { Text("Export data") }, text = { Text(message) }, confirmButton = { TextButton(onClick = { exportMessage = null }) { Text("Close") } }) }

        if (showAddDialog) {
            AddAccountDialog(
                onDismiss = { showAddDialog = false },
                onSave = { bank, identifier, currency, type, balance ->
                    scope.launch {
                        repository.addAccount(bank, identifier, currency, type, balance)
                        showAddDialog = false
                    }
                }
            )
        }

        adjustingAccount?.let { account ->
            AdjustBalanceDialog(
                account = account,
                onDismiss = { adjustingAccount = null },
                onSave = { newAmount ->
                    scope.launch {
                        repository.adjustBalance(account.accountId, account.currencyCode, newAmount)
                        adjustingAccount = null
                    }
                }
            )
        }
    }
}

private data class SyncStatus(
    val smsGranted: Boolean,
    val notificationsGranted: Boolean,
    val scanning: Boolean,
    val lastScan: SmsScanResult?,
    val error: String?
)

@Composable
private fun DashboardScreen(
    accounts: List<BankAccountEntity>,
    totals: Map<String, BigDecimal>,
    sync: SyncStatus,
    onScanNow: () -> Unit,
    onGrantSms: () -> Unit,
    onEnableNotifications: () -> Unit,
    onAdjustBalance: (BankAccountEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val sortedAccounts = accounts.sortedWith(
        compareByDescending<BankAccountEntity> { it.latestBalanceAmount != null }
            .thenByDescending { it.latestBalanceEventAt ?: 0L }
    )
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item { LargeTitleHeader("Balances", "All your accounts, from your bank SMS") }
        item {
            if (totals.isEmpty()) {
                GroupedCard(Modifier.appleCardShadow()) {
                    GroupedRow(showDivider = false, verticalPadding = 20.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("No balances yet", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (sync.smsGranted) "Your accounts appear here automatically once a bank SMS with a balance is found."
                                else "Allow SMS access and your accounts and balances will be found automatically.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                GroupedCard(Modifier.appleCardShadow()) {
                    val sorted = totals.toSortedMap().toList()
                    sorted.forEachIndexed { index, (currency, total) ->
                        GroupedRow(showDivider = index != sorted.lastIndex, verticalPadding = 16.dp) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column {
                                    Text("Total balance", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(currency, style = MaterialTheme.typography.titleSmall)
                                }
                                Text(formatMoney(total), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
        item { SyncCard(sync, onScanNow, onGrantSms, onEnableNotifications) }
        item { Text("Accounts", style = MaterialTheme.typography.titleLarge) }
        if (sortedAccounts.isEmpty()) {
            item {
                Text(
                    "No accounts yet. They're added automatically from bank SMS, or tap + to add one by hand.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(sortedAccounts, key = { it.accountId }) { account -> AccountBalanceCard(account, onAdjustBalance = { onAdjustBalance(account) }) }
        }
        item {
            Text(
                "Balances are the latest ones your bank reported by SMS or notification, not live figures. Totals are separated by currency.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SyncCard(sync: SyncStatus, onScanNow: () -> Unit, onGrantSms: () -> Unit, onEnableNotifications: () -> Unit) {
    GroupedCard(Modifier.appleCardShadow()) {
        GroupedRow(showDivider = !sync.notificationsGranted, verticalPadding = 14.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        when {
                            !sync.smsGranted -> "SMS access needed"
                            sync.scanning -> "Scanning your SMS…"
                            else -> "Reading bank SMS automatically"
                        },
                        style = MaterialTheme.typography.titleSmall
                    )
                    val detail = when {
                        !sync.smsGranted -> "BankBalance reads only bank alerts, on this phone. Nothing is uploaded."
                        sync.error != null -> "Last scan failed: ${sync.error}"
                        sync.lastScan != null -> {
                            val s = sync.lastScan
                            "Last scan ${formatTime(s.completedAt)} · ${s.bankMessages} bank alert(s), ${s.balancesUpdated} balance update(s)" +
                                if (s.accountsCreated > 0) ", ${s.accountsCreated} new account(s)" else ""
                        }
                        else -> "Not scanned yet"
                    }
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = if (sync.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (sync.scanning) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                } else if (sync.smsGranted) {
                    TextButton(onClick = onScanNow) { Text("Scan now") }
                } else {
                    Button(onClick = onGrantSms, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)) { Text("Allow") }
                }
            }
        }
        if (!sync.notificationsGranted) {
            GroupedRow(showDivider = false, verticalPadding = 12.dp) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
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
private fun AccountBalanceCard(account: BankAccountEntity, onAdjustBalance: () -> Unit) {
    val suffix = AccountMatcher.displaySuffix(account.accountIdentifier)
    val asAt = account.latestBalanceEventAt ?: account.lastReceivedAt
    val isStale = asAt != null && System.currentTimeMillis() - asAt > STALE_AFTER_MILLIS
    GroupedCard(Modifier.appleCardShadow()) {
        GroupedRow(showDivider = false, verticalPadding = 14.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        InitialsAvatar(account.institutionName.filter(Char::isLetter).take(2).uppercase())
                        Column {
                            Text(account.institutionName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                (if (suffix.isNotEmpty()) "••$suffix · " else "") + account.currencyCode,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        account.latestBalanceAmount?.let { "${account.currencyCode} ${formatMoney(BigDecimal(it))}" } ?: "No balance yet",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                if (asAt != null) {
                    Text(
                        "As at ${formatTime(asAt)} · ${sourceLabel(account.latestBalanceSource, account.latestBalanceType)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!account.isIncluded) StatusPill(text = "Excluded from totals", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (account.latestBalanceSource == "MANUAL" || (account.latestBalanceSource == null && account.latestBalanceType == "MANUAL")) {
                        StatusPill(text = "Manually set", tint = AppleSemantics.Warning)
                    }
                    if (isStale) StatusPill(text = "Not updated in 7+ days", tint = AppleSemantics.Warning)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onAdjustBalance, contentPadding = PaddingValues(0.dp)) { Text("Adjust") }
                }
            }
        }
    }
}

private const val STALE_AFTER_MILLIS = 7L * 24 * 60 * 60 * 1000

private fun sourceLabel(source: String?, balanceType: String): String = when (source) {
    "SMS" -> "from SMS"
    "NOTIFICATION" -> "from app notification"
    "MANUAL" -> "entered by you"
    else -> if (balanceType == "MANUAL") "entered by you" else "reported"
}

private fun formatTime(millis: Long): String =
    java.text.SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault()).format(java.util.Date(millis))

@Composable
private fun StatusPill(text: String, tint: androidx.compose.ui.graphics.Color) {
    Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp), color = tint.copy(alpha = 0.14f)) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = tint, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

@Composable
private fun AccountsScreen(
    accounts: List<BankAccountEntity>,
    onIncludeChange: (String, Boolean) -> Unit,
    onHiddenChange: (String, Boolean) -> Unit,
    onDeleteAccount: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingDelete by remember { mutableStateOf<BankAccountEntity?>(null) }
    if (accounts.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No accounts added yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item { LargeTitleHeader("Accounts", "Manage visibility and totals") }
        items(accounts, key = { it.accountId }) { account ->
            GroupedCard(Modifier.appleCardShadow()) {
                GroupedRow(showDivider = true, verticalPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        InitialsAvatar(account.institutionName.filter(Char::isLetter).take(2).uppercase())
                        Column {
                            Text(account.institutionName, style = MaterialTheme.typography.titleMedium)
                            Text("••${AccountMatcher.displaySuffix(account.accountIdentifier)} · ${account.currencyCode}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                GroupedRow(showDivider = true, verticalPadding = 12.dp) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Include in totals", style = MaterialTheme.typography.bodyLarge)
                            Text("Exclude without deleting account history.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = account.isIncluded, onCheckedChange = { onIncludeChange(account.accountId, it) })
                    }
                }
                GroupedRow(showDivider = true, verticalPadding = 12.dp) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Show on dashboard", style = MaterialTheme.typography.bodyLarge)
                            Text("Hiding does not stop notification collection.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = !account.isHidden, onCheckedChange = { onHiddenChange(account.accountId, !it) })
                    }
                }
                GroupedRow(showDivider = false, verticalPadding = 12.dp) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Delete account", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                            Text("Permanently removes this account and its history.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { pendingDelete = account }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }

    pendingDelete?.let { account ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
            title = { Text("Delete ${account.institutionName} ••${AccountMatcher.displaySuffix(account.accountIdentifier)}?") },
            text = { Text("This permanently deletes the account and all of its balance and transaction history. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = { onDeleteAccount(account.accountId); pendingDelete = null }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun AddAccountDialog(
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
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        title = { Text("Add bank account", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(bank, { bank = it; error = null }, label = { Text("Bank / institution") }, singleLine = true, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                OutlinedTextField(identifier, { identifier = it }, label = { Text("Account number or identifier") }, singleLine = true, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                OutlinedTextField(currency, { currency = it.uppercase() }, label = { Text("Currency (e.g. NGN, USD)") }, singleLine = true, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                OutlinedTextField(type, { type = it }, label = { Text("Account type (optional)") }, singleLine = true, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                OutlinedTextField(
                    balance, { balance = it; error = null },
                    label = { Text("Latest balance (optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                onClick = {
                    val validAmount = balance.isBlank() || runCatching {
                        BigDecimal(balance.replace(",", ""))
                    }.isSuccess
                    when {
                        bank.isBlank() || identifier.isBlank() || currency.trim().length != 3 ->
                            error = "Enter a bank, account identifier and 3-letter currency code."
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
private fun AdjustBalanceDialog(
    account: BankAccountEntity,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var amount by remember { mutableStateOf(account.latestBalanceAmount.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        title = { Text("Adjust balance", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "${account.institutionName} ••${AccountMatcher.displaySuffix(account.accountIdentifier)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    amount, { amount = it; error = null },
                    label = { Text("Correct balance (${account.currencyCode})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
                )
                Text(
                    "This replaces the current balance immediately and is recorded as a manual correction.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                onClick = {
                    val valid = runCatching { BigDecimal(amount.trim().replace(",", "")) }.isSuccess
                    if (!valid) error = "Enter a valid balance amount." else onSave(amount)
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun formatMoney(amount: BigDecimal): String =
    NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }.format(amount)
