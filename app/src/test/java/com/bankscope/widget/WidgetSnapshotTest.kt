package com.bankscope.widget

import com.bankscope.data.BankAccountEntity
import java.math.BigDecimal
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetSnapshotTest {
    private fun account(
        id: String, bank: String, identifier: String, balance: String?, currency: String = "NGN",
        included: Boolean = true, hidden: Boolean = false, at: Long? = 1_000L, source: String? = "SMS"
    ) = BankAccountEntity(
        accountId = id, institutionName = bank, accountIdentifier = identifier, currencyCode = currency,
        accountType = null, latestBalanceAmount = balance, latestBalanceEventAt = at,
        isIncluded = included, isHidden = hidden, latestBalanceSource = source
    )

    @Test fun `totals match the dashboard rules`() {
        val s = WidgetSnapshot.from(
            listOf(
                account("1", "Zenith Bank", "219****043", "131555.00"),
                account("2", "Stanbic IBTC", "XXXXXX4821", "1429.91"),
                account("3", "Hidden", "0000001111", "100.00", hidden = true),          // still counted
                account("4", "Excluded", "0000002222", "999.00", included = false),     // not counted
                account("5", "Dom", "0000003333", "50.00", currency = "USD")
            )
        )
        assertEquals(listOf("NGN", "USD"), s.totals.map { it.first })
        assertEquals(BigDecimal("133084.91"), s.totals.first().second)
        assertEquals(BigDecimal("50.00"), s.totals[1].second)
    }

    @Test fun `hidden accounts are left off the list and the largest balance comes first`() {
        val s = WidgetSnapshot.from(
            listOf(
                account("2", "Stanbic IBTC", "XXXXXX4821", "1429.91"),
                account("9", "New", "", null, at = null, source = null),
                account("1", "Zenith Bank", "219****043", "131555.00"),
                account("3", "Hidden", "0000001111", "100.00", hidden = true)
            )
        )
        assertEquals(listOf("Zenith Bank", "Stanbic IBTC", "New"), s.accounts.map { it.bank })
        assertEquals("219••043", s.accounts.first().suffix)
        assertNull(s.accounts.last().balance)
    }

    @Test fun `manual balances are flagged`() {
        val s = WidgetSnapshot.from(listOf(account("1", "Zenith Bank", "071", "5.00", source = "MANUAL")))
        assertTrue(s.accounts.single().manual)
    }

    @Test fun `empty data gives an empty snapshot`() {
        val s = WidgetSnapshot.from(emptyList())
        assertNull(s.primaryTotal)
        assertNull(s.latestAt)
    }

    @Test fun `whole-unit format rounds half up for the strip widget`() {
        assertEquals("134,105", WidgetSnapshot.moneyWhole(BigDecimal("134104.60")))
        assertEquals("1,430", WidgetSnapshot.moneyWhole(BigDecimal("1429.50")))
        assertEquals("131,555", WidgetSnapshot.moneyWhole(BigDecimal("131555.00")))
    }

    @Test fun `total amount shrinks as it gets longer so it never truncates`() {
        assertEquals(24f, fittingSize("₦9,999.00").value, 0f)
        assertEquals(21f, fittingSize("₦134,104.60").value, 0f)
        assertEquals(18f, fittingSize("₦1,234,104.60").value, 0f)
        assertEquals(15f, fittingSize("₦12,341,104.60").value, 0f)
    }

    @Test fun `as-at labels are absolute so they never go stale`() {
        val tz = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Africa/Lagos"))
        try {
            val now = 1_796_212_800_000L // 2 Dec 2026, 13:00 Lagos
            assertEquals("Today, 9:30 AM", WidgetSnapshot.asAtLabel(now - (3 * 60 + 30) * 60_000L, now, Locale.US))
            assertEquals("Yesterday, 1:00 PM", WidgetSnapshot.asAtLabel(now - 24 * 3_600_000L, now, Locale.US))
            assertEquals("28 Nov, 1:00 PM", WidgetSnapshot.asAtLabel(now - 4 * 24 * 3_600_000L, now, Locale.US))
            // A balance from another year must say so.
            assertEquals("2 Dec 2025", WidgetSnapshot.asAtLabel(now - 365 * 24 * 3_600_000L, now, Locale.US))
        } finally {
            TimeZone.setDefault(tz)
        }
    }

    @Test fun `accounts widget only draws rows that fit`() {
        assertEquals(4, rowsThatFit(250f, 4))
        assertEquals(3, rowsThatFit(250f, 7)) // plus "+4 more"
        assertEquals(7, rowsThatFit(400f, 7))
        assertEquals(1, rowsThatFit(90f, 7))
        assertTrue(rowsThatFit(250f, 7, fontScale = 1.5f) < 3)
    }

    @Test fun `masked snapshot never shows amounts`() {
        val s = WidgetSnapshot.from(listOf(account("1", "Zenith Bank", "071", "131555.00")), masked = true)
        assertEquals("₦••••••", s.amount("NGN", BigDecimal("131555.00")))
        assertEquals("₦••••••", s.amountWhole("NGN", BigDecimal("131555.00")))
    }

    @Test fun `nickname replaces the bank name`() {
        val s = WidgetSnapshot.from(listOf(account("1", "Zenith Bank", "071", "5.00").copy(nickname = "Salary")))
        assertEquals("Salary", s.accounts.single().bank)
    }
}
