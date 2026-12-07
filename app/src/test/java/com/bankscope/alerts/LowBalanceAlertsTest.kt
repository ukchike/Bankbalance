package com.bankscope.alerts

import com.bankscope.data.BankAccountEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LowBalanceAlertsTest {
    private fun account(balance: String?, alert: String?, at: Long? = 100L) = BankAccountEntity(
        accountId = "a", institutionName = "Zenith Bank", accountIdentifier = "071", currencyCode = "NGN",
        accountType = null, latestBalanceAmount = balance, latestBalanceEventAt = at, lowBalanceAlert = alert
    )

    @Test fun `alerts when below threshold`() = assertTrue(LowBalanceAlerts.shouldAlert(account("4999.99", "5000"), null))
    @Test fun `no alert at or above threshold`() = assertFalse(LowBalanceAlerts.shouldAlert(account("5000", "5000"), null))
    @Test fun `no alert when off`() = assertFalse(LowBalanceAlerts.shouldAlert(account("1", null), null))
    @Test fun `same low balance is announced once`() = assertFalse(LowBalanceAlerts.shouldAlert(account("10", "5000", at = 100L), 100L))
    @Test fun `a newer low balance is announced again`() = assertTrue(LowBalanceAlerts.shouldAlert(account("10", "5000", at = 200L), 100L))
}
