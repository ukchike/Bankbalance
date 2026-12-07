package com.bankscope.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupRestorerTest {
    private fun account(id: String, nickname: String? = null, balance: String, at: Long) = BankAccountEntity(
        accountId = id, institutionName = "Zenith Bank", accountIdentifier = "226****071", currencyCode = "NGN",
        accountType = null, latestBalanceAmount = balance, latestBalanceEventAt = at, nickname = nickname,
        lowBalanceAlert = if (nickname != null) "200000" else null
    )

    private fun obs(id: String, account: String, at: Long) = BalanceObservationEntity(
        observationId = id, accountId = account, amount = "1", currencyCode = "NGN", balanceType = "AVAILABLE",
        eventAt = at, receivedAt = at, sourceType = "SMS", parserVersion = null, confidence = 1.0,
        deduplicationFingerprint = "fp-$id"
    )

    @Test fun `account re-found from SMS is merged into the restored one, not duplicated`() = runBlocking {
        val dao = FakeBankAccountDao()
        dao.insertAccount(account("fresh", balance = "120000.00", at = 2_000L))
        dao.insertObservation(obs("o-fresh", "fresh", 2_000L))

        val backup = DataExporter.Restored(
            accounts = listOf(account("old", nickname = "Salary", balance = "131555.00", at = 1_000L)),
            observations = listOf(obs("o-old", "old", 1_000L)),
            transactions = emptyList(),
            budgets = emptyList()
        )
        BackupRestorer(dao).restore(backup)

        val only = dao.accounts.single()
        assertEquals("old", only.accountId)
        assertEquals("Salary", only.nickname)
        assertEquals("200000", only.lowBalanceAlert)
        assertEquals("120000.00", only.latestBalanceAmount) // the newer SMS balance wins
        assertEquals(setOf("old"), dao.observations.map { it.accountId }.toSet())
        assertEquals(2, dao.observations.size)
    }

    @Test fun `restoring twice changes nothing`() = runBlocking {
        val dao = FakeBankAccountDao()
        val backup = DataExporter.Restored(
            accounts = listOf(account("old", nickname = "Salary", balance = "131555.00", at = 1_000L)),
            observations = listOf(obs("o-old", "old", 1_000L)), transactions = emptyList(), budgets = emptyList()
        )
        BackupRestorer(dao).restore(backup)
        BackupRestorer(dao).restore(backup)
        assertEquals(1, dao.accounts.size)
    }
}
