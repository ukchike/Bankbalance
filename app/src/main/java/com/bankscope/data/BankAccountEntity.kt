package com.bankscope.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bank_accounts")
data class BankAccountEntity(
    @PrimaryKey val accountId: String,
    val institutionName: String,
    val accountIdentifier: String,
    val currencyCode: String,
    val accountType: String?,
    val latestBalanceAmount: String?,
    val latestBalanceType: String = "UNKNOWN",
    val latestBalanceEventAt: Long? = null,
    val lastReceivedAt: Long? = null,
    val isIncluded: Boolean = true,
    val isHidden: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    /** Where the current balance came from: SMS, NOTIFICATION or MANUAL. */
    val latestBalanceSource: String? = null,
    /** User's own label, e.g. "Salary" or "Savings". Shown instead of the bank name when set. */
    val nickname: String? = null,
    /** Position chosen by the user on the dashboard; lower comes first. */
    val sortOrder: Int = 0,
    /** Notify when the balance falls below this amount (plain decimal string); null = off. */
    val lowBalanceAlert: String? = null
) {
    val displayName: String get() = nickname?.takeIf { it.isNotBlank() } ?: institutionName
}
