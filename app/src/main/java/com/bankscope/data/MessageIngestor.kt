package com.bankscope.data

import com.bankscope.parser.Institutions
import com.bankscope.parser.ParsedBankMessage
import java.math.BigDecimal
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Where a message came from; also stored as the account's balance source. */
enum class MessageSource { SMS, NOTIFICATION }

data class IngestResult(
    val accountId: String?,
    val accountCreated: Boolean,
    val balanceUpdated: Boolean,
    val transactionRecorded: Boolean
)

/**
 * The single path every parsed bank alert goes through, whichever channel it arrived on.
 *
 * 1. Find the account it belongs to (same bank + currency + compatible masked number), or, if the
 *    alert reports a balance for an account the app hasn't seen, create that account. The user
 *    never has to pre-register accounts.
 * 2. Record the balance and refresh the dashboard if it is the most recent one seen. "Most
 *    recent" uses the bank's stated time when readable, otherwise the time the SMS arrived.
 * 3. Record the debit/credit, if any, against the same account.
 *
 * Fingerprints come from message content, not channel, so the same alert seen as both an SMS and
 * a notification is stored once.
 */
class MessageIngestor(private val dao: BankAccountDao) {

    suspend fun ingest(parsed: ParsedBankMessage, source: MessageSource, receivedAt: Long): IngestResult =
        lock.withLock {
            val institution = Institutions.canonical(parsed.institution)
            if (belongsToDeletedAccount(parsed, institution, receivedAt)) return@withLock IngestResult(null, false, false, false)
            val (account, created) = when (val match = findAccount(parsed, institution)) {
                is Match.Found -> match.account to false
                Match.Ambiguous -> null to false
                Match.None -> if (parsed.reportedBalance != null) createAccount(parsed, institution) to true else null to false
            }
            val balanceUpdated = account?.let { recordBalance(it, parsed, source, receivedAt) } ?: false
            val transactionRecorded = recordTransaction(account, institution, parsed, source, receivedAt)
            IngestResult(account?.accountId, created, balanceUpdated, transactionRecorded)
        }

    private sealed interface Match {
        data class Found(val account: BankAccountEntity) : Match
        data object Ambiguous : Match
        data object None : Match
    }

    private suspend fun findAccount(parsed: ParsedBankMessage, institution: String, adopt: Boolean = true): Match {
        val candidates = dao.getAllAccountsOnce().filter {
            AccountMatcher.sameInstitution(it.institutionName, institution) &&
                it.currencyCode.equals(parsed.currencyCode, ignoreCase = true)
        }
        val hint = parsed.accountHint
        if (hint.isNullOrBlank()) {
            return when (candidates.size) {
                0 -> Match.None
                1 -> Match.Found(candidates.single())
                else -> Match.Ambiguous
            }
        }
        val hits = candidates.filter { AccountMatcher.identifiersMatch(it.accountIdentifier, hint) }
        return when {
            hits.size == 1 -> Match.Found(hits.single())
            hits.size > 1 -> Match.Ambiguous
            else -> {
                // An account created earlier from an alert that carried no number can adopt this one.
                val unnumbered = candidates.filter { it.accountIdentifier.isBlank() }
                if (adopt && unnumbered.size == 1) {
                    dao.updateAccountIdentifier(unnumbered.single().accountId, hint)
                    Match.Found(unnumbered.single().copy(accountIdentifier = hint))
                } else {
                    Match.None
                }
            }
        }
    }

    /** True for an alert that arrived before the user deleted its account; a full rescan must not undo that. */
    private suspend fun belongsToDeletedAccount(parsed: ParsedBankMessage, institution: String, receivedAt: Long): Boolean {
        val deleted = dao.getDeletedAccounts().filter {
            receivedAt <= it.deletedAt && it.currencyCode.equals(parsed.currencyCode, ignoreCase = true) &&
                AccountMatcher.sameInstitution(it.institutionName, institution)
        }
        if (deleted.isEmpty() || findAccount(parsed, institution, adopt = false) != Match.None) return false
        val hint = parsed.accountHint.orEmpty()
        return deleted.any { if (hint.isBlank()) true else AccountMatcher.identifiersMatch(it.accountIdentifier, hint) }
    }

    private suspend fun createAccount(parsed: ParsedBankMessage, institution: String): BankAccountEntity {
        val account = BankAccountEntity(
            accountId = UUID.randomUUID().toString(),
            institutionName = institution,
            accountIdentifier = parsed.accountHint.orEmpty(),
            currencyCode = parsed.currencyCode.uppercase(),
            accountType = null,
            latestBalanceAmount = null
        )
        dao.insertAccount(account)
        return account
    }

    private suspend fun recordBalance(
        account: BankAccountEntity,
        parsed: ParsedBankMessage,
        source: MessageSource,
        receivedAt: Long
    ): Boolean {
        val balance = parsed.reportedBalance ?: return false
        val amount = runCatching { BigDecimal(balance).toPlainString() }.getOrNull() ?: return false
        val effectiveAt = effectiveTime(parsed, receivedAt)

        // The same alert can be read again (live SMS, then inbox scan, then a rescan by a newer
        // version that reads its date better); keep one history entry for it.
        val alreadyRecorded = dao.countObservations(account.accountId, amount, receivedAt - FIVE_MINUTES, receivedAt + FIVE_MINUTES) > 0
        if (!alreadyRecorded) dao.insertObservation(
            BalanceObservationEntity(
                observationId = UUID.randomUUID().toString(),
                accountId = account.accountId,
                amount = amount,
                currencyCode = parsed.currencyCode,
                balanceType = parsed.balanceType,
                eventAt = effectiveAt,
                receivedAt = receivedAt,
                sourceType = source.name,
                parserVersion = parsed.parserVersion,
                confidence = parsed.confidence,
                deduplicationFingerprint = observationFingerprint(account.accountId, parsed, amount, receivedAt)
            )
        )
        return dao.updateLatestBalanceIfNewer(
            accountId = account.accountId,
            amount = amount,
            balanceType = parsed.balanceType,
            eventAt = effectiveAt,
            receivedAt = receivedAt,
            source = source.name
        ) > 0
    }

    private suspend fun recordTransaction(
        account: BankAccountEntity?,
        institution: String,
        parsed: ParsedBankMessage,
        source: MessageSource,
        receivedAt: Long
    ): Boolean {
        val amount = parsed.transactionAmount?.let { runCatching { BigDecimal(it).toPlainString() }.getOrNull() }
        if (amount == null || parsed.transactionDirection !in setOf("DEBIT", "CREDIT")) return false
        val category = TransactionCategoriser.suggest(parsed.descriptionHint, parsed.transactionDirection)
        val row = TransactionEntity(
            transactionId = UUID.randomUUID().toString(),
            accountId = account?.accountId,
            institutionName = institution,
            accountHint = parsed.accountHint,
            direction = parsed.transactionDirection,
            amount = amount,
            currencyCode = parsed.currencyCode,
            description = parsed.descriptionHint,
            eventAt = effectiveTime(parsed, receivedAt),
            receivedAt = receivedAt,
            sourceType = source.name,
            confidence = parsed.confidence,
            deduplicationFingerprint = transactionFingerprint(institution, parsed, amount, receivedAt),
            category = category.name,
            isInternalTransfer = category == TransactionCategory.TRANSFER,
            reviewStatus = when {
                account == null -> "NEEDS_ACCOUNT_REVIEW"
                parsed.confidence < 0.85 -> "NEEDS_CONFIRMATION"
                else -> "MATCHED"
            }
        )
        if (dao.insertTransaction(row) != -1L) return true
        // Same amount and same balance afterwards as an earlier transaction. Within a few hours it
        // is one alert seen twice; much later it is a genuine repeat (salary in, all out, again).
        val earlier = dao.findTransaction(row.deduplicationFingerprint) ?: return false
        if (kotlin.math.abs(earlier.receivedAt - receivedAt) <= REPEAT_AFTER) return false
        val repeat = row.copy(deduplicationFingerprint = sha256(row.deduplicationFingerprint + "|" + timeKey(parsed, receivedAt)))
        return dao.insertTransaction(repeat) != -1L
    }

    companion object {
        /** Shared across the activity, SMS receiver and notification listener so two
         *  near-simultaneous alerts for a new account don't create it twice. */
        private val lock = Mutex()

        private const val FIVE_MINUTES = 5 * 60 * 1000L
        private const val REPEAT_AFTER = 6 * 60 * 60 * 1000L

        /** The bank's stated time when it includes a time of day, otherwise when the SMS arrived. */
        fun effectiveTime(parsed: ParsedBankMessage, receivedAt: Long): Long =
            parsed.eventAtEpochMillis?.takeIf { !parsed.eventDateOnly } ?: receivedAt

        private fun timeKey(parsed: ParsedBankMessage, receivedAt: Long): String =
            parsed.eventAtEpochMillis?.takeIf { !parsed.eventDateOnly }?.toString()
                ?: "~" + (receivedAt / FIVE_MINUTES)

        private fun observationFingerprint(accountId: String, parsed: ParsedBankMessage, amount: String, receivedAt: Long) =
            sha256(listOf(accountId, parsed.currencyCode, parsed.balanceType, amount, timeKey(parsed, receivedAt)).joinToString("|"))

        private fun transactionFingerprint(institution: String, parsed: ParsedBankMessage, amount: String, receivedAt: Long) =
            sha256(
                listOf(
                    institution.lowercase(),
                    parsed.accountHint?.takeLastWhile(Char::isDigit).orEmpty(),
                    parsed.currencyCode,
                    parsed.transactionDirection.orEmpty(),
                    amount,
                    // The balance after a transaction identifies it on its own; only fall back to
                    // time when the alert didn't include one.
                    parsed.reportedBalance ?: timeKey(parsed, receivedAt)
                ).joinToString("|")
            )

        private fun sha256(value: String): String =
            MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
