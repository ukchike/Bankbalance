package com.bankscope.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.bankscope.data.BankBalanceDatabase
import com.bankscope.data.MessageIngestor
import com.bankscope.parser.NigerianBankMessageParser
import com.bankscope.widget.BalanceWidgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Updates balances as soon as a bank SMS arrives, without waiting for the app to be opened. */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (parts.isEmpty()) return

        // A long SMS arrives as several parts; join them per sender. Stamp with the device's
        // receive time, which is what the inbox stores, so a later inbox scan sees the same time.
        val receivedAt = System.currentTimeMillis()
        val messages = parts.groupBy { it.displayOriginatingAddress.orEmpty() }.map { (address, pieces) ->
            Triple(address, pieces.joinToString("") { it.displayMessageBody.orEmpty() }, receivedAt)
        }

        val pending = goAsync()
        val appContext = context.applicationContext
        scope.launch {
            try {
                val dao = BankBalanceDatabase.getInstance(appContext).bankAccountDao()
                val parser = NigerianBankMessageParser()
                val ingestor = MessageIngestor(dao)
                val anyBankAlert = messages.map { (address, body, receivedAt) ->
                    SmsInboxImporter.ingestSms(parser, ingestor, address, body, receivedAt)
                }.any { it != null }
                if (anyBankAlert) BalanceWidgets.updateAll(appContext)
            } catch (error: Exception) {
                Log.e(TAG, "Failed to process incoming SMS", error)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "BankBalanceSms"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
