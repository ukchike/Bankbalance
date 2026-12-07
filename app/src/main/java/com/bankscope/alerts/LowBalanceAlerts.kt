package com.bankscope.alerts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.bankscope.MainActivity
import com.bankscope.R
import com.bankscope.data.AccountMatcher
import com.bankscope.data.BankAccountEntity
import com.bankscope.data.BankBalanceDatabase
import com.bankscope.settings.AppSettings
import com.bankscope.widget.WidgetSnapshot
import java.math.BigDecimal

/**
 * Notifies once when an account's balance drops below the user's threshold. "Once" means once per
 * balance: the alert remembers which balance time it fired for, so the same low balance isn't
 * announced again on every scan, but a new, still-low balance is.
 */
object LowBalanceAlerts {
    private const val CHANNEL_ID = "low_balance"

    /** Pure decision, kept separate so it can be unit-tested. */
    fun shouldAlert(account: BankAccountEntity, lastAlertedAt: Long?): Boolean {
        val threshold = account.lowBalanceAlert?.toBigDecimalOrNull() ?: return false
        val balance = account.latestBalanceAmount?.toBigDecimalOrNull() ?: return false
        val at = account.latestBalanceEventAt ?: return false
        return balance < threshold && at != lastAlertedAt
    }

    suspend fun check(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences("low_balance_alerts", Context.MODE_PRIVATE)
        val accounts = BankBalanceDatabase.getInstance(app).bankAccountDao().getAllAccountsOnce()
        accounts.forEach { account ->
            val key = "alerted_" + account.accountId
            val last = prefs.getLong(key, -1L).takeIf { it >= 0 }
            if (shouldAlert(account, last)) {
                if (notify(app, account)) prefs.edit().putLong(key, account.latestBalanceEventAt!!).apply()
            }
        }
    }

    private fun notify(context: Context, account: BankAccountEntity): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Low balance alerts", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val hide = AppSettings(context).hideAmounts
        val symbol = WidgetSnapshot.currencySymbol(account.currencyCode)
        val amount = if (hide) AppSettings.MASK else symbol + WidgetSnapshot.money(BigDecimal(account.latestBalanceAmount))
        val limit = if (hide) AppSettings.MASK else symbol + WidgetSnapshot.money(BigDecimal(account.lowBalanceAlert))
        val suffix = AccountMatcher.displayMasked(account.accountIdentifier).let { if (it.isEmpty()) "" else " $it" }
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("Low balance: ${account.displayName}$suffix")
            .setContentText("$amount is below your $limit alert")
            .setContentIntent(open)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        NotificationManagerCompat.from(context).notify(account.accountId.hashCode(), notification)
        return true
    }
}
