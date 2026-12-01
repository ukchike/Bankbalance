package com.bankscope.notifications

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.bankscope.data.BankAccountDao
import com.bankscope.data.MessageIngestor
import com.bankscope.data.MessageSource
import com.bankscope.parser.BankParseResult
import com.bankscope.parser.Institutions
import com.bankscope.parser.NigerianBankMessageParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class SmsScanResult(
    val scanned: Int,
    val bankMessages: Int,
    val balancesUpdated: Int,
    val accountsCreated: Int,
    val completedAt: Long
)

/**
 * Reads bank alerts from the SMS inbox. The first scan covers the last [FIRST_SCAN_DAYS] days;
 * later scans only read messages newer than the previous scan (with a small overlap, which
 * de-duplication absorbs). Messages are processed oldest-first so the newest balance is the one
 * left on the dashboard.
 */
class SmsInboxImporter(private val context: Context, private val dao: BankAccountDao) {

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    suspend fun scan(fullRescan: Boolean = false): SmsScanResult? = scanLock.withLock {
        if (!hasPermission()) return null
        withContext(Dispatchers.IO) {
            val state = SmsScanState(context)
            val now = System.currentTimeMillis()
            val since = state.lastScannedAt.takeIf { it > 0 && !fullRescan }?.minus(OVERLAP_MILLIS)
                ?: (now - FIRST_SCAN_DAYS * DAY_MILLIS)

            val parser = NigerianBankMessageParser()
            val ingestor = MessageIngestor(dao)
            var scanned = 0
            var bankMessages = 0
            var balancesUpdated = 0
            var accountsCreated = 0

            context.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                "${Telephony.Sms.DATE} >= ?",
                arrayOf(since.toString()),
                "${Telephony.Sms.DATE} ASC"
            )?.use { cursor ->
                val addressIndex = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIndex = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIndex = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)
                while (cursor.moveToNext()) {
                    scanned++
                    val address = cursor.getString(addressIndex).orEmpty()
                    val body = cursor.getString(bodyIndex).orEmpty()
                    val receivedAt = cursor.getLong(dateIndex)
                    val result = ingestSms(parser, ingestor, address, body, receivedAt) ?: continue
                    bankMessages++
                    if (result.balanceUpdated) balancesUpdated++
                    if (result.accountCreated) accountsCreated++
                }
            }
            state.lastScannedAt = now
            SmsScanResult(scanned, bankMessages, balancesUpdated, accountsCreated, now).also { state.lastResult = it }
        }
    }

    companion object {
        private const val DAY_MILLIS = 24 * 60 * 60 * 1000L
        private const val FIRST_SCAN_DAYS = 180L
        private const val OVERLAP_MILLIS = 60 * 60 * 1000L
        private val scanLock = Mutex()

        /** Shared by the inbox scan and the live SMS receiver. Returns null if it isn't a bank alert. */
        suspend fun ingestSms(
            parser: NigerianBankMessageParser,
            ingestor: MessageIngestor,
            address: String,
            body: String,
            receivedAt: Long
        ): com.bankscope.data.IngestResult? {
            val senderBank = Institutions.resolve(address)
            val bank = senderBank ?: Institutions.resolve(body) ?: return null
            val parsed = (parser.parse(bank, body, receivedAt) as? BankParseResult.Success)?.message ?: return null
            // When only the message text (not the sender) names a bank, it could be a promo or a
            // personal message mentioning one; only trust it if it also carries an account number.
            if (senderBank == null && parsed.accountHint == null) return null
            return ingestor.ingest(parsed, MessageSource.SMS, receivedAt)
        }
    }
}

/** Remembers when the inbox was last scanned and what that scan found. */
class SmsScanState(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("sms_scan", Context.MODE_PRIVATE)

    var lastScannedAt: Long
        get() = prefs.getLong("last_scanned_at", 0L)
        set(value) { prefs.edit().putLong("last_scanned_at", value).apply() }

    var lastResult: SmsScanResult?
        get() = if (!prefs.contains("result_at")) null else SmsScanResult(
            scanned = prefs.getInt("result_scanned", 0),
            bankMessages = prefs.getInt("result_bank", 0),
            balancesUpdated = prefs.getInt("result_updated", 0),
            accountsCreated = prefs.getInt("result_created", 0),
            completedAt = prefs.getLong("result_at", 0L)
        )
        set(value) {
            if (value == null) return
            prefs.edit()
                .putInt("result_scanned", value.scanned)
                .putInt("result_bank", value.bankMessages)
                .putInt("result_updated", value.balancesUpdated)
                .putInt("result_created", value.accountsCreated)
                .putLong("result_at", value.completedAt)
                .apply()
        }
}
