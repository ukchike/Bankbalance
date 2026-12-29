package com.bankscope.data

/**
 * Writes a decrypted backup into the database without creating duplicates.
 *
 * After a phone change the app usually re-discovers accounts from the SMS inbox before the user
 * restores, so the same real account can exist twice: once from the backup (with its nickname,
 * alert and manual corrections) and once freshly created. Such pairs are merged into the backup's
 * account: the fresh one's history moves across, and whichever latest balance is newer wins.
 */
class BackupRestorer(private val dao: BankAccountDao) {

    suspend fun restore(backup: DataExporter.Restored): Int {
        val existing = dao.getAllAccountsOnce()
        backup.accounts.forEach { restored ->
            val twin = existing.firstOrNull { it.accountId != restored.accountId && isSameAccount(it, restored) }
            val sameId = existing.firstOrNull { it.accountId == restored.accountId }
            var merged = restored
            if (twin != null) {
                dao.moveObservations(twin.accountId, restored.accountId)
                dao.moveTransactions(twin.accountId, restored.accountId)
                dao.deleteAccountRow(twin.accountId)
            }
            // Never let an old backup roll a newer balance back, including on the same phone.
            listOfNotNull(sameId, twin).forEach { current ->
                if ((current.latestBalanceEventAt ?: 0L) > (merged.latestBalanceEventAt ?: 0L)) {
                    merged = merged.copy(
                        latestBalanceAmount = current.latestBalanceAmount,
                        latestBalanceType = current.latestBalanceType,
                        latestBalanceEventAt = current.latestBalanceEventAt,
                        lastReceivedAt = current.lastReceivedAt,
                        latestBalanceSource = current.latestBalanceSource
                    )
                }
            }
            dao.upsertAccount(merged)
        }
        backup.observations.forEach { dao.insertObservation(it) }
        backup.transactions.forEach { dao.insertTransaction(it) }
        backup.budgets.forEach { dao.upsertBudget(it) }
        return backup.accounts.size
    }

    private fun isSameAccount(a: BankAccountEntity, b: BankAccountEntity): Boolean =
        AccountMatcher.sameInstitution(a.institutionName, b.institutionName) &&
            a.currencyCode.equals(b.currencyCode, ignoreCase = true) &&
            AccountMatcher.identifiersMatch(a.accountIdentifier, b.accountIdentifier)
}
