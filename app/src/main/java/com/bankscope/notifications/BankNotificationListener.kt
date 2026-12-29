package com.bankscope.notifications

import android.Manifest
import android.app.Notification
import android.content.pm.PackageManager
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.bankscope.data.BankBalanceDatabase
import com.bankscope.data.MessageIngestor
import com.bankscope.data.MessageSource
import com.bankscope.parser.BankParseResult
import com.bankscope.parser.NigerianBankMessageParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class BankNotificationListener : NotificationListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val parser = NigerianBankMessageParser()

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val store = NotificationCaptureStore(this)
        if (!store.isEnabled()) return

        val packageName = sbn.packageName ?: return
        if (packageName == this.packageName) return // our own low-balance alerts
        val isSmsApp = packageName in SMS_APPS || packageName == Telephony.Sms.getDefaultSmsPackage(this)
        // The SMS itself is read directly; its notification can be cut short ("Bal:2,33…") or bundle several alerts.
        if (isSmsApp && canReadSms()) return
        val extras = sbn.notification.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val lines = extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.takeIf(String::isNotBlank) }.orEmpty()
        val ticker = sbn.notification.tickerText?.toString().orEmpty()
        val body = (listOf(title, bigText, text, ticker) + lines)
            .filter { it.isNotBlank() }.distinct().joinToString("\n")
        if (body.isBlank()) return

        val appLabel = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
        }.getOrDefault(packageName)

        val diagnostics = NotificationDiagnostics(this)
        diagnostics.recordReceived(appLabel)
        val sourceName = NotificationSources.resolve(packageName, title, appLabel)
        if (sourceName == null) {
            diagnostics.recordIgnored("Not from a known bank or wallet app")
            return
        }
        if (!store.isSourceEnabled(packageName)) {
            diagnostics.recordIgnored("Source disabled: $appLabel")
            return
        }

        val receivedAt = sbn.postTime
        serviceScope.launch {
            try {
                when (val result = parser.parse(sourceName, body, receivedAt)) {
                    is BankParseResult.Success -> {
                        val parsed = result.message
                        val source = if (isSmsApp) MessageSource.SMS else MessageSource.NOTIFICATION
                        val dao = BankBalanceDatabase.getInstance(applicationContext).bankAccountDao()
                        val outcome = MessageIngestor(dao).ingest(parsed, source, receivedAt)
                        diagnostics.recordParsed(parsed.institution, outcome.balanceUpdated || outcome.transactionRecorded)
                        if (outcome.balanceUpdated) com.bankscope.widget.BalanceWidgets.updateAll(applicationContext)
                    }
                    is BankParseResult.Rejected -> {
                        diagnostics.recordIgnored(result.reason)
                    }
                }
            } catch (error: Exception) {
                diagnostics.recordIgnored("Processing error: ${error.javaClass.simpleName}")
                if (com.bankscope.BuildConfig.DEBUG) Log.e(TAG, "Notification processing failed", error)
            }
        }
    }

    private fun canReadSms(): Boolean =
        checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "BankBalanceListener"
        private val SMS_APPS = setOf(
            "com.google.android.apps.messaging",
            "com.android.mms",
            "com.samsung.android.messaging",
            "com.android.messaging"
        )
    }
}
