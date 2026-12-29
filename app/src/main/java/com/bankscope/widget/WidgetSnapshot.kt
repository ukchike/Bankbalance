package com.bankscope.widget

import com.bankscope.data.AccountMatcher
import com.bankscope.data.BankAccountEntity
import java.math.BigDecimal
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class WidgetAccount(
    val accountId: String,
    val bank: String,
    val suffix: String,
    val currency: String,
    val balance: BigDecimal?,
    val asAt: Long?,
    val manual: Boolean
)

/** Everything a widget shows, computed with the same rules as the dashboard. */
data class WidgetSnapshot(
    /** Totals per currency for accounts included in totals; NGN first, then alphabetical. */
    val totals: List<Pair<String, BigDecimal>>,
    /** Visible accounts, largest balance first; accounts without a balance last. */
    val accounts: List<WidgetAccount>,
    /** Most recent balance time across all accounts. */
    val latestAt: Long?,
    /** User chose "Hide balances": show a mask instead of any amount. */
    val masked: Boolean = false
) {
    val primaryTotal: Pair<String, BigDecimal>? get() = totals.firstOrNull()

    fun amount(code: String, value: BigDecimal): String =
        currencySymbol(code) + if (masked) com.bankscope.settings.AppSettings.MASK else money(value)

    fun amountWhole(code: String, value: BigDecimal): String =
        currencySymbol(code) + if (masked) com.bankscope.settings.AppSettings.MASK else moneyWhole(value)

    companion object {
        fun from(accounts: List<BankAccountEntity>, masked: Boolean = false): WidgetSnapshot {
            val totals = accounts
                .filter { it.isIncluded && it.latestBalanceAmount != null }
                .groupBy { it.currencyCode.uppercase() }
                .mapValues { (_, rows) -> rows.fold(BigDecimal.ZERO) { sum, a -> sum + BigDecimal(a.latestBalanceAmount!!) } }
                .toList()
                .sortedWith(compareBy<Pair<String, BigDecimal>> { if (it.first == "NGN") 0 else 1 }.thenBy { it.first })

            val visible = accounts.filter { !it.isHidden }.map {
                WidgetAccount(
                    accountId = it.accountId,
                    bank = it.displayName,
                    suffix = AccountMatcher.displayMasked(it.accountIdentifier),
                    currency = it.currencyCode.uppercase(),
                    balance = it.latestBalanceAmount?.let(::BigDecimal),
                    asAt = it.latestBalanceEventAt ?: it.lastReceivedAt,
                    manual = it.latestBalanceSource == "MANUAL" ||
                        (it.latestBalanceSource == null && it.latestBalanceType == "MANUAL")
                )
            }.sortedWith(compareBy<WidgetAccount> { it.balance == null }.thenByDescending { it.balance ?: BigDecimal.ZERO })

            return WidgetSnapshot(
                totals = totals,
                accounts = visible,
                latestAt = accounts.mapNotNull { it.latestBalanceEventAt ?: it.lastReceivedAt }.maxOrNull(),
                masked = masked
            )
        }

        fun money(amount: BigDecimal): String =
            NumberFormat.getNumberInstance(Locale.US).apply {
                minimumFractionDigits = 2
                maximumFractionDigits = 2
            }.format(amount)

        /** Nearest whole unit, for tight layouts: 134104.60 -> "134,105". */
        fun moneyWhole(amount: BigDecimal): String =
            NumberFormat.getNumberInstance(Locale.US).apply {
                maximumFractionDigits = 0
                roundingMode = java.math.RoundingMode.HALF_UP
            }.format(amount)

        fun currencySymbol(code: String): String = when (code.uppercase()) {
            "NGN" -> "₦"
            "USD" -> "$"
            "GBP" -> "£"
            "EUR" -> "€"
            else -> "$code "
        }

        /**
         * Absolute, not relative ("2h ago" would go stale on a widget that refreshes every couple
         * of hours): "Today, 3:12 PM", "Yesterday, 9:00 AM" or "1 Dec, 3:12 PM".
         */
        fun asAtLabel(millis: Long, now: Long = System.currentTimeMillis(), locale: Locale = Locale.getDefault()): String {
            val time = SimpleDateFormat("h:mm a", locale).format(Date(millis))
            val then = Calendar.getInstance().apply { timeInMillis = millis }
            val today = Calendar.getInstance().apply { timeInMillis = now }
            fun sameDay(a: Calendar, b: Calendar) =
                a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
            val yesterday = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
            return when {
                sameDay(then, today) -> "Today, $time"
                sameDay(then, yesterday) -> "Yesterday, $time"
                // Without the year, last December's balance would look like this December's.
                then.get(Calendar.YEAR) != today.get(Calendar.YEAR) -> SimpleDateFormat("d MMM yyyy", locale).format(Date(millis))
                else -> SimpleDateFormat("d MMM", locale).format(Date(millis)) + ", " + time
            }
        }
    }
}
