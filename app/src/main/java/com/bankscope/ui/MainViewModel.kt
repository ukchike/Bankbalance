package com.bankscope.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bankscope.backup.BackupCrypto
import com.bankscope.data.BalanceObservationEntity
import com.bankscope.data.BankAccountEntity
import com.bankscope.data.BankAccountRepository
import com.bankscope.data.BankBalanceDatabase
import com.bankscope.data.DataExporter
import com.bankscope.notifications.NotificationAccess
import com.bankscope.notifications.SmsInboxImporter
import com.bankscope.notifications.SmsScanResult
import com.bankscope.notifications.SmsScanState
import com.bankscope.settings.AppSettings
import com.bankscope.widget.BalanceWidgets
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SyncStatus(
    val smsGranted: Boolean = false,
    val notificationsGranted: Boolean = false,
    val scanning: Boolean = false,
    val lastScan: SmsScanResult? = null,
    val error: String? = null
)

/** All app state and actions; screens only render it. Survives rotation and theme changes. */
class MainViewModel(app: Application) : AndroidViewModel(app) {
    val dao = BankBalanceDatabase.getInstance(app).bankAccountDao()
    private val repository = BankAccountRepository(dao)
    private val importer = SmsInboxImporter(app, dao)
    val settings = AppSettings(app)
    private val appearance = app.getSharedPreferences("appearance", 0)

    /** Null until the encrypted database has opened, so screens can show "loading" instead of "empty". */
    val accountsOrNull: StateFlow<List<BankAccountEntity>?> =
        repository.observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val accountsNow: List<BankAccountEntity> get() = accountsOrNull.value.orEmpty()

    /** Balance history per account, oldest first, for sparklines and the detail sheet. */
    val history: StateFlow<Map<String, List<BalanceObservationEntity>>> =
        dao.observeAllObservations().map { all -> all.groupBy { it.accountId } }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _sync = MutableStateFlow(SyncStatus(lastScan = SmsScanState(app).lastResult))
    val sync: StateFlow<SyncStatus> = _sync.asStateFlow()

    private val _hideAmounts = MutableStateFlow(settings.hideAmounts)
    val hideAmounts: StateFlow<Boolean> = _hideAmounts.asStateFlow()

    private val _theme = MutableStateFlow(appearance.getString("theme", "SYSTEM") ?: "SYSTEM")
    val theme: StateFlow<String> = _theme.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    /** One-off result text (backup done, wrong password…), shown as a snackbar. */
    val message: StateFlow<String?> = _message.asStateFlow()
    fun showMessage(text: String) { _message.value = text }
    fun messageShown() { _message.value = null }

    init {
        viewModelScope.launch { accountsOrNull.collect { if (it != null) BalanceWidgets.updateAll(getApplication()) } }
    }

    fun unknownSenders(): Set<String> = SmsScanState(getApplication()).unknownSenders

    fun hasReceiveSms(): Boolean = ContextCompat.checkSelfPermission(
        getApplication(), Manifest.permission.RECEIVE_SMS
    ) == PackageManager.PERMISSION_GRANTED

    fun refreshPermissions() {
        _sync.value = _sync.value.copy(
            smsGranted = importer.hasPermission(),
            notificationsGranted = NotificationAccess.isGranted(getApplication())
        )
    }

    fun scan(full: Boolean) {
        refreshPermissions()
        val current = _sync.value
        if (current.scanning || !current.smsGranted) return
        _sync.value = current.copy(scanning = true, error = null)
        viewModelScope.launch {
            val result = runCatching { importer.scan(fullRescan = full) }
            _sync.value = _sync.value.copy(
                scanning = false,
                lastScan = result.getOrNull() ?: _sync.value.lastScan,
                error = result.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }
            )
        }
    }

    fun setHideAmounts(value: Boolean) {
        settings.hideAmounts = value
        _hideAmounts.value = value
        viewModelScope.launch { BalanceWidgets.updateAll(getApplication()) }
    }

    fun setTheme(choice: String) {
        appearance.edit().putString("theme", choice).apply()
        _theme.value = choice
    }

    fun addAccount(bank: String, identifier: String, currency: String, type: String?, balance: String?) =
        viewModelScope.launch {
            if (!repository.addAccount(bank, identifier, currency, type, balance)) _message.value = "That account is already in your list."
        }
    fun adjustBalance(account: BankAccountEntity, amount: String) =
        viewModelScope.launch { repository.adjustBalance(account.accountId, account.currencyCode, amount) }
    fun setIncluded(id: String, value: Boolean) = viewModelScope.launch { repository.setIncluded(id, value) }
    fun setHidden(id: String, value: Boolean) = viewModelScope.launch { repository.setHidden(id, value) }
    fun delete(id: String) = viewModelScope.launch { repository.deleteAccount(id) }
    fun setNickname(id: String, name: String) = viewModelScope.launch { repository.setNickname(id, name) }
    fun setLowBalanceAlert(id: String, threshold: String) = viewModelScope.launch { repository.setLowBalanceAlert(id, threshold) }

    /** Moves an account one place up (-1) or down (+1) in the user's order. */
    fun move(id: String, delta: Int) = viewModelScope.launch {
        val ids = accountsNow.map { it.accountId }.toMutableList()
        val from = ids.indexOf(id)
        val to = from + delta
        if (from < 0 || to !in ids.indices) return@launch
        ids.add(to, ids.removeAt(from))
        repository.saveOrder(ids)
    }

    fun totals(list: List<BankAccountEntity>): List<Pair<String, BigDecimal>> =
        list.filter { it.isIncluded && it.latestBalanceAmount != null }
            .groupBy { it.currencyCode.uppercase() }
            .mapValues { (_, rows) -> rows.fold(BigDecimal.ZERO) { sum, a -> sum + BigDecimal(a.latestBalanceAmount!!) } }
            .toList()
            .sortedWith(compareBy<Pair<String, BigDecimal>> { if (it.first == "NGN") 0 else 1 }.thenBy { it.first })

    private suspend fun exportJson(): String = DataExporter.toJson(
        accounts = dao.getAllAccountsOnce(),
        observations = dao.getAllObservationsOnce(),
        transactions = dao.getAllTransactionsOnce(),
        budgets = dao.getAllBudgetsOnce()
    )

    fun exportPlain(uri: Uri) = viewModelScope.launch {
        val result = runCatching {
            val json = exportJson()
            withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openOutputStream(uri)!!.bufferedWriter().use { it.write(json) }
            }
        }
        _message.value = if (result.isSuccess) "Data exported (not encrypted — keep it safe)." else "Export failed."
    }

    fun backup(uri: Uri, password: CharArray) = viewModelScope.launch {
        _message.value = "Saving your backup… wait for the confirmation."
        val result = runCatching {
            val json = exportJson()
            // Deriving the key is deliberately slow; doing it on the main thread froze the screen.
            val bytes = withContext(Dispatchers.Default) { BackupCrypto.encrypt(json.toByteArray(), password) }
            withContext(Dispatchers.IO) {
                val resolver = getApplication<Application>().contentResolver
                resolver.openOutputStream(uri)!!.use { it.write(bytes) }
                check(resolver.openInputStream(uri)!!.use { it.readBytes() }.contentEquals(bytes)) { "The saved file doesn't match" }
            }
        }
        password.fill(' ')
        _message.value = if (result.isSuccess) "Encrypted backup saved and checked." else "Backup failed. Don't rely on this file; try again."
    }

    fun restore(uri: Uri, password: CharArray) = viewModelScope.launch {
        val result = runCatching {
            val bytes = withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openInputStream(uri)!!.use { it.readBytes() }
            }
            val restored = withContext(Dispatchers.Default) {
                DataExporter.fromJson(String(BackupCrypto.decrypt(bytes, password)))
            }
            com.bankscope.data.BackupRestorer(dao).restore(restored)
        }
        password.fill(' ')
        _message.value = result.fold(
            onSuccess = { "Restored ${com.bankscope.ui.components.plural(it, "account")}." },
            onFailure = { it.message ?: "Restore failed." }
        )
    }
}
