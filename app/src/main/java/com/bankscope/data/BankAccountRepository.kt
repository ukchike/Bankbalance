package com.bankscope.data

import java.math.BigDecimal
import java.util.UUID
import kotlinx.coroutines.flow.Flow

class BankAccountRepository(private val dao: BankAccountDao) {
    fun observeAll(): Flow<List<BankAccountEntity>> = dao.observeAllAccounts()

    suspend fun addAccount(
        institution: String,
        identifier: String,
        currency: String,
        accountType: String?,
        openingBalance: String?
    ): Boolean {
        // A second entry for the same account would make every later alert ambiguous, so neither
        // copy would update any more.
        val duplicate = dao.getAllAccountsOnce().any {
            AccountMatcher.sameInstitution(it.institutionName, institution) &&
                it.currencyCode.equals(currency.trim(), ignoreCase = true) &&
                AccountMatcher.identifiersMatch(it.accountIdentifier, identifier)
        }
        if (duplicate) return false
        val now = System.currentTimeMillis()
        val normalizedCurrency = currency.trim().uppercase()
        val amount = openingBalance?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { BigDecimal(it).toPlainString() }
        val id = UUID.randomUUID().toString()
        dao.insertAccount(
            BankAccountEntity(
                accountId = id,
                institutionName = com.bankscope.parser.Institutions.canonical(institution),
                accountIdentifier = identifier.trim(),
                currencyCode = normalizedCurrency,
                accountType = accountType?.trim()?.takeIf { it.isNotEmpty() },
                latestBalanceAmount = amount,
                latestBalanceType = if (amount == null) "UNKNOWN" else "MANUAL",
                latestBalanceEventAt = if (amount == null) null else now,
                lastReceivedAt = if (amount == null) null else now,
                latestBalanceSource = if (amount == null) null else "MANUAL"
            )
        )
        if (amount != null) {
            dao.insertObservation(
                BalanceObservationEntity(
                    observationId = UUID.randomUUID().toString(),
                    accountId = id,
                    amount = amount,
                    currencyCode = normalizedCurrency,
                    balanceType = "MANUAL",
                    eventAt = now,
                    receivedAt = now,
                    sourceType = "MANUAL",
                    parserVersion = null,
                    confidence = 1.0,
                    deduplicationFingerprint = "manual:$id:$now"
                )
            )
        }
        return true
    }

    suspend fun setIncluded(id: String, included: Boolean) = dao.setIncluded(id, included)
    suspend fun setHidden(id: String, hidden: Boolean) = dao.setHidden(id, hidden)

    /**
     * Manually corrects an account's balance, e.g. when the user notices the last
     * SMS/notification-reported figure is wrong. Always takes effect immediately, and is
     * recorded as a MANUAL balance observation alongside the automatically-collected history.
     */
    suspend fun adjustBalance(accountId: String, currencyCode: String, newAmount: String) {
        val now = System.currentTimeMillis()
        val amount = BigDecimal(newAmount.trim().replace(",", "")).toPlainString()
        dao.insertObservation(
            BalanceObservationEntity(
                observationId = UUID.randomUUID().toString(),
                accountId = accountId,
                amount = amount,
                currencyCode = currencyCode,
                balanceType = "MANUAL",
                eventAt = now,
                receivedAt = now,
                sourceType = "MANUAL_ADJUSTMENT",
                parserVersion = null,
                confidence = 1.0,
                deduplicationFingerprint = "manual-adjust:$accountId:$now"
            )
        )
        dao.setManualBalance(accountId, amount, now)
    }

    /** Permanently deletes an account and its balance/transaction history. Not reversible. */
    suspend fun deleteAccount(id: String) = dao.deleteAccountAndHistory(id)

    suspend fun setNickname(id: String, nickname: String) = dao.setNickname(id, nickname.trim().takeIf { it.isNotEmpty() })

    /** Threshold as typed by the user ("50,000" is fine); blank turns the alert off. */
    suspend fun setLowBalanceAlert(id: String, threshold: String) {
        val clean = threshold.trim().replace(",", "")
        dao.setLowBalanceAlert(id, clean.takeIf { it.isNotEmpty() }?.let { BigDecimal(it).toPlainString() })
    }

    /** Saves the user's chosen order: the account at index 0 is shown first. */
    suspend fun saveOrder(orderedIds: List<String>) = orderedIds.forEachIndexed { index, id -> dao.setSortOrder(id, index) }
}
