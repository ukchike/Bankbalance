package com.bankscope

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List as ListIcon
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.bankscope.data.BankAccountEntity
import com.bankscope.notifications.NotificationAccess
import com.bankscope.notifications.NotificationDiagnostics
import com.bankscope.security.AppLock
import com.bankscope.settings.AppSettings
import com.bankscope.ui.MainViewModel
import com.bankscope.ui.screens.*
import com.bankscope.ui.theme.BankBalanceTheme
import com.bankscope.ui.theme.DialogShape
import com.bankscope.widget.BalanceRefreshWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** FragmentActivity (not plain ComponentActivity) because the biometric prompt needs fragments. */
class MainActivity : FragmentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private lateinit var settings: AppSettings

    /** Bumped every time the app comes to the foreground, which triggers an SMS scan. */
    private val resumeCount = mutableIntStateOf(0)
    private val locked = mutableStateOf(false)
    /** What is really saved, so the switch never shows "on" after a cancelled confirmation. */
    private val appLockOn = mutableStateOf(false)
    private val lockError = mutableStateOf<String?>(null)
    private var backgroundedAt = 0L
    private var authenticating = false
    /** The prompt opens by itself once per lock; after Cancel the user taps "Unlock" (no prompt loop). */
    private var autoPrompted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = AppSettings(this)
        applySecureScreen()
        appLockOn.value = settings.appLock
        locked.value = settings.appLock && AppLock.isAvailable(this)
        BalanceRefreshWorker.schedule(this)
        setContent {
            AppRoot(
                viewModel = viewModel,
                resumeCount = resumeCount.intValue,
                locked = locked.value,
                appLock = appLockOn.value,
                lockError = lockError.value,
                onUnlock = ::unlock,
                onAppLockChange = ::setAppLock,
                onSecureScreenChange = { settings.secureScreen = it; applySecureScreen() }
            )
        }
    }

    override fun onStart() {
        super.onStart()
        val away = SystemClock.elapsedRealtime() - backgroundedAt
        if (backgroundedAt > 0 && !authenticating && settings.appLock && AppLock.isAvailable(this) &&
            away > AppSettings.RELOCK_AFTER_MILLIS
        ) {
            locked.value = true
            autoPrompted = false
        }
    }

    override fun onResume() {
        super.onResume()
        resumeCount.intValue++
        if (locked.value && !authenticating && !autoPrompted) {
            autoPrompted = true
            unlock()
        }
    }

    override fun onStop() {
        super.onStop()
        if (!authenticating) backgroundedAt = SystemClock.elapsedRealtime()
    }

    private fun applySecureScreen() {
        if (settings.secureScreen) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun unlock() {
        if (authenticating) return
        authenticating = true
        lockError.value = null
        AppLock.authenticate(
            this,
            onSuccess = { authenticating = false; locked.value = false; backgroundedAt = 0L },
            onError = { authenticating = false; lockError.value = it.ifEmpty { null } }
        )
    }

    /** Turning the lock on is confirmed with one successful unlock, so nobody is locked out by a broken setup. */
    private fun setAppLock(enable: Boolean) {
        if (!enable) { settings.appLock = false; appLockOn.value = false; return }
        if (!AppLock.isAvailable(this)) return
        authenticating = true
        AppLock.authenticate(
            this,
            onSuccess = { authenticating = false; settings.appLock = true; appLockOn.value = true; viewModel.refreshPermissions() },
            onError = { authenticating = false }
        )
    }
}

private enum class AppTab(val label: String) { DASHBOARD("Balances"), ACCOUNTS("Accounts"), TRANSACTIONS("Activity"), SETTINGS("Settings") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppRoot(
    viewModel: MainViewModel,
    resumeCount: Int,
    locked: Boolean,
    appLock: Boolean,
    lockError: String?,
    onUnlock: () -> Unit,
    onAppLockChange: (Boolean) -> Unit,
    onSecureScreenChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accountsOrNull by viewModel.accountsOrNull.collectAsState()
    val accounts = accountsOrNull.orEmpty()
    val history by viewModel.history.collectAsState()
    val sync by viewModel.sync.collectAsState()
    val hideAmounts by viewModel.hideAmounts.collectAsState()
    val theme by viewModel.theme.collectAsState()
    val message by viewModel.message.collectAsState()

    var tab by rememberSaveable { mutableStateOf(AppTab.DASHBOARD) }
    var onboardingDone by remember { mutableStateOf(viewModel.settings.onboardingDone) }
    var secureScreen by remember { mutableStateOf(viewModel.settings.secureScreen) }
    var showAdd by remember { mutableStateOf(false) }
    var openAccountId by rememberSaveable { mutableStateOf<String?>(null) }
    var adjusting by remember { mutableStateOf<BankAccountEntity?>(null) }
    var showDiagnostics by remember { mutableStateOf(false) }
    var passwordFor by remember { mutableStateOf<String?>(null) } // "backup" | "restore" | "auto"
    var autoStatus by remember { mutableStateOf(com.bankscope.backup.AutoBackup.Status(false, null, null, null)) }
    var autoTick by remember { mutableIntStateOf(0) }
    var pendingPassword by remember { mutableStateOf<CharArray?>(null) }
    val snackbar = remember { SnackbarHostState() }
    var showTip by remember { mutableStateOf(!viewModel.settings.notificationTipDismissed) }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    val smsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.refreshPermissions()
        viewModel.scan(full = true)
    }
    val requestSms = { smsPermission.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)) }
    val backupFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val pw = pendingPassword
        if (uri != null && pw != null) viewModel.backup(uri, pw)
        pendingPassword = null
    }
    val restoreFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val pw = pendingPassword
        if (uri != null && pw != null) viewModel.restore(uri, pw)
        pendingPassword = null
    }
    val autoFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val pw = pendingPassword
        if (uri != null && pw != null) {
            com.bankscope.backup.AutoBackup.enable(context, uri, pw)
            autoTick++
        }
        pendingPassword = null
    }
    // Re-read the backup status for a while after starting a backup, until the job has finished.
    LaunchedEffect(autoTick, resumeCount) {
        repeat(12) {
            // Off the main thread: it opens encrypted settings and asks the folder's app for its name.
            autoStatus = withContext(Dispatchers.IO) { com.bankscope.backup.AutoBackup.status(context) }
            kotlinx.coroutines.delay(5_000)
        }
    }
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) viewModel.exportPlain(uri)
    }

    /** Some phones (and stripped-down Android builds) have no file picker; never crash on that. */
    fun safely(launch: () -> Unit) {
        try { launch() } catch (e: android.content.ActivityNotFoundException) {
            scope.launch { snackbar.showSnackbar("This phone has no file picker app, so a folder or file can't be chosen.") }
        }
    }
    LaunchedEffect(resumeCount) {
        viewModel.refreshPermissions()
        viewModel.scan(full = false)
    }
    LaunchedEffect(message) {
        message?.let { scope.launch { snackbar.showSnackbar(it) }; viewModel.messageShown() }
    }

    val dark = when (theme) {
        "DARK" -> true
        "LIGHT" -> false
        else -> isSystemInDarkTheme()
    }
    // Status and navigation bar icons follow the theme chosen in the app, not only the phone's.
    LaunchedEffect(dark) {
        val clear = android.graphics.Color.TRANSPARENT
        val style = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, 0x66000000)
        (context as? ComponentActivity)?.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
    BankBalanceTheme(useDarkTheme = dark) {
        when {
            locked -> {
                LockScreen(onUnlock = onUnlock, error = lockError)
                return@BankBalanceTheme
            }
            !onboardingDone -> {
                OnboardingScreen(
                    appLockAvailable = AppLock.isAvailable(context),
                    onAllowSms = { enableLock ->
                        viewModel.settings.onboardingDone = true
                        onboardingDone = true
                        if (enableLock) onAppLockChange(true)
                        requestSms()
                    },
                    onSkip = { viewModel.settings.onboardingDone = true; onboardingDone = true }
                )
                return@BankBalanceTheme
            }
        }

        val visible = accounts.filter { !it.isHidden }
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = { Text(tab.label, style = MaterialTheme.typography.headlineLarge, maxLines = 1, modifier = Modifier.semantics { heading() }) },
                    actions = {
                        if (tab == AppTab.DASHBOARD || tab == AppTab.TRANSACTIONS) IconButton(onClick = { viewModel.setHideAmounts(!hideAmounts) }) {
                            Icon(
                                if (hideAmounts) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (hideAmounts) "Show balances" else "Hide balances"
                            )
                        }
                        if (tab == AppTab.DASHBOARD || tab == AppTab.ACCOUNTS) IconButton(onClick = { showAdd = true }) { Icon(Icons.Filled.Add, contentDescription = "Add account") }
                    }
                )
            },
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    AppTab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = {
                                Icon(
                                    when (t) {
                                        AppTab.DASHBOARD -> Icons.Filled.AccountBalanceWallet
                                        AppTab.ACCOUNTS -> Icons.AutoMirrored.Filled.ListIcon
                                        AppTab.TRANSACTIONS -> Icons.AutoMirrored.Filled.ReceiptLong
                                        AppTab.SETTINGS -> Icons.Filled.Settings
                                    },
                                    contentDescription = null // the label below already names the tab
                                )
                            },
                            label = { Text(t.label, maxLines = 1) }
                        )
                    }
                }
            }
        ) { padding ->
            AnimatedContent(
                targetState = tab,
                modifier = Modifier.padding(padding),
                transitionSpec = { fadeIn(tween(200)).togetherWith(fadeOut(tween(120))) },
                label = "tab"
            ) { current ->
                // On tablets and in landscape, keep lines a readable length instead of stretching.
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { Box(Modifier.widthIn(max = 640.dp)) { when (current) {
                    AppTab.DASHBOARD -> DashboardScreen(
                        accounts = visible,
                        loading = accountsOrNull == null,
                        totals = viewModel.totals(accounts),
                        totalAccounts = accounts.filter { it.isIncluded && it.latestBalanceAmount != null },
                        sync = sync,
                        hideAmounts = hideAmounts,
                        onRefresh = { if (sync.smsGranted) viewModel.scan(full = false) else requestSms() },
                        onGrantSms = requestSms,
                        onEnableNotifications = { NotificationAccess.openSettings(context) },
                        showNotificationTip = showTip && !sync.notificationsGranted,
                        onDismissNotificationTip = { viewModel.settings.notificationTipDismissed = true; showTip = false },
                        onAddAccount = { showAdd = true },
                        onOpenAccount = { openAccountId = it.accountId }
                    )
                    AppTab.ACCOUNTS -> AccountsScreen(
                        accounts,
                        loading = accountsOrNull == null,
                        onAddAccount = { showAdd = true },
                        onIncludeChange = { id, v -> viewModel.setIncluded(id, v) },
                        onHiddenChange = { id, v -> viewModel.setHidden(id, v) },
                        onMove = { id, d -> viewModel.move(id, d) },
                        onDelete = { viewModel.delete(it) }
                    )
                    AppTab.TRANSACTIONS -> TransactionHistoryScreen(viewModel.dao, accounts, hideAmounts, onLaunch = { safely(it) })
                    AppTab.SETTINGS -> SettingsScreen(
                        SettingsState(
                            appLock = appLock,
                            appLockAvailable = AppLock.isAvailable(context),
                            secureScreen = secureScreen,
                            hideAmounts = hideAmounts,
                            theme = theme,
                            scanning = sync.scanning,
                            notificationsGranted = sync.notificationsGranted,
                            autoBackup = autoStatus
                        ),
                        SettingsActions(
                            onAppLock = onAppLockChange,
                            onSecureScreen = { onSecureScreenChange(it); secureScreen = it },
                            onHideAmounts = viewModel::setHideAmounts,
                            onTheme = viewModel::setTheme,
                            onRescan = { if (sync.smsGranted) viewModel.scan(full = true) else requestSms() },
                            onNotificationAccess = { NotificationAccess.openSettings(context) },
                            onDiagnostics = { showDiagnostics = true },
                            onBackup = { passwordFor = "backup" },
                            onRestore = { passwordFor = "restore" },
                            onExportPlain = { safely { exportFile.launch("bankbalance-export.json") } },
                            onAutoBackupOn = { passwordFor = "auto" },
                            onAutoBackupOff = { com.bankscope.backup.AutoBackup.disable(context); autoTick++ },
                            onAutoBackupNow = { com.bankscope.backup.AutoBackup.runNow(context); autoTick++ }
                        )
                    )
                } } }
            }
        }

        accounts.firstOrNull { it.accountId == openAccountId }?.let { account ->
            AccountDetailSheet(
                account = account,
                history = history[account.accountId].orEmpty(),
                hideAmounts = hideAmounts,
                onDismiss = { openAccountId = null },
                onSaveNickname = { viewModel.setNickname(account.accountId, it) },
                onSaveAlert = {
                    viewModel.setLowBalanceAlert(account.accountId, it)
                    if (it.isNotBlank()) askNotificationPermission()
                },
                onAdjust = { adjusting = account }
            )
        }
        adjusting?.let { account ->
            AdjustBalanceDialog(account = account, onDismiss = { adjusting = null }, onSave = { viewModel.adjustBalance(account, it); adjusting = null })
        }
        if (showAdd) {
            AddAccountDialog(
                onDismiss = { showAdd = false },
                onSave = { bank, id, currency, type, balance -> viewModel.addAccount(bank, id, currency, type, balance); showAdd = false }
            )
        }
        passwordFor?.let { mode ->
            BackupPasswordDialog(
                title = when (mode) { "backup" -> "Encrypted backup"; "auto" -> "Automatic weekly backup"; else -> "Restore backup" },
                explanation = when (mode) {
                    "backup" -> "Choose a password. You'll need it to restore — it can't be recovered if forgotten."
                    "auto" -> "Choose a password for the weekly backups, then pick the folder to save them in. Write the password down: without it the backups can't be opened."
                    else -> "Enter the password used when the backup was made."
                },
                confirm = mode != "restore",
                onDismiss = { passwordFor = null },
                onSubmit = { pw ->
                    pendingPassword = pw
                    passwordFor = null
                    when (mode) {
                        "backup" -> safely { backupFile.launch("bankbalance-backup.bbk") }
                        "auto" -> safely { autoFolder.launch(null) }
                        else -> safely { restoreFile.launch(arrayOf("*/*")) }
                    }
                }
            )
        }
        if (showDiagnostics) {
            val snapshot = remember { NotificationDiagnostics(context).snapshot() }
            AlertDialog(
                onDismissRequest = { showDiagnostics = false },
                shape = DialogShape,
                title = { Text("Diagnostics") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val unknown = remember { viewModel.unknownSenders() }
                        if (unknown.isNotEmpty()) DiagnosticLine("Senders that look like banks but aren't recognised", unknown.joinToString(", "), alert = true)
                        DiagnosticLine("SMS access", if (sync.smsGranted) "On" else "Off", alert = !sync.smsGranted)
                        DiagnosticLine("New SMS as they arrive", if (viewModel.hasReceiveSms()) "On" else "Off", alert = !viewModel.hasReceiveSms())
                        DiagnosticLine("Banking-app notifications", if (sync.notificationsGranted) "On" else "Off")
                        snapshot.forEach { (k, v) -> DiagnosticLine(DIAGNOSTIC_LABELS[k] ?: k, v) }
                    }
                },
                confirmButton = { TextButton(onClick = { showDiagnostics = false }) { Text("Close") } }
            )
        }
    }
}

private val DIAGNOSTIC_LABELS = mapOf(
    "received" to "Alerts received", "parsed" to "Alerts read", "ignored" to "Messages ignored",
    "last_source" to "Last sender", "last_result" to "Last result"
)

@Composable
private fun DiagnosticLine(label: String, value: String, alert: Boolean = false) {
    Column {
        Text(label, style = MaterialTheme.typography.bodySmall)
        Text(value, style = MaterialTheme.typography.bodyLarge, color = if (alert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    }
}
