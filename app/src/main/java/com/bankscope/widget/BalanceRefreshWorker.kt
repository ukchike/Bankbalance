package com.bankscope.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.bankscope.data.BankBalanceDatabase
import com.bankscope.notifications.SmsInboxImporter
import java.util.concurrent.TimeUnit

/**
 * Safety net behind the live SMS receiver: every couple of hours, read any bank SMS that slipped
 * through (e.g. the phone was off or the receiver was killed) and redraw the widgets.
 */
class BalanceRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val dao = BankBalanceDatabase.getInstance(applicationContext).bankAccountDao()
        runCatching { SmsInboxImporter(applicationContext, dao).scan() }
        BalanceWidgets.updateAll(applicationContext)
        return Result.success()
    }

    companion object {
        private const val NAME = "balance-refresh"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<BalanceRefreshWorker>(2, TimeUnit.HOURS).build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
