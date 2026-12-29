package com.bankscope.data

import com.bankscope.parser.BankParseResult
import com.bankscope.parser.NigerianBankMessageParser
import com.bankscope.parser.ParsedBankMessage
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * End-to-end: raw SMS text -> parser -> ingestor -> account state. Several cases reproduce
 * the real-world failures seen on the user's phone (Stanbic never recognised, Zenith "043"
 * never matched, a manually set balance blocking every later SMS).
 */
class MessageIngestorTest {
    private val parser = NigerianBankMessageParser(ZoneId.of("Africa/Lagos"))
    private lateinit var dao: FakeBankAccountDao
    private lateinit var ingestor: MessageIngestor
    private lateinit var repository: BankAccountRepository

    private val base = 1_795_863_600_000L // 28 Nov 2026, 12:00 Lagos
    private val hour = 60 * 60 * 1000L

    @Before
    fun setUp() {
        dao = FakeBankAccountDao()
        ingestor = MessageIngestor(dao)
        repository = BankAccountRepository(dao)
    }

    private fun parse(sender: String, body: String, receivedAt: Long): ParsedBankMessage =
        (parser.parse(sender, body, receivedAt) as BankParseResult.Success).message

    private suspend fun sms(sender: String, body: String, receivedAt: Long) =
        ingestor.ingest(parse(sender, body, receivedAt), MessageSource.SMS, receivedAt)

    @Test
    fun `an SMS for an unknown account creates the account with its balance`() = runTest {
        val result = sms("StanbicIBTC", "Acct:XXXXXX4821 Amt:NGN5,000.00 DR Desc:POS Avail Bal:NGN750.40 Date:26-11-2026 06:54", base)

        assertTrue(result.accountCreated)
        val account = dao.accounts.single()
        assertEquals("Stanbic IBTC", account.institutionName)
        assertEquals("750.40", account.latestBalanceAmount)
        assertEquals("SMS", account.latestBalanceSource)
        assertEquals("4821", AccountMatcher.displaySuffix(account.accountIdentifier))
    }

    @Test
    fun `masked Zenith number matches the user's 3-digit identifier instead of being dropped`() = runTest {
        // Mirrors the user's phone: balance entered by hand on 26 Nov, bank SMS arrives later.
        repository.addAccount("Zenith Bank", "043", "NGN", null, null)
        dao.setManualBalance(dao.accounts.single().accountId, "90000.00", base - 2 * 24 * hour)

        val result = sms("ZENITHBANK", "Acct:219****043 DT:28-11-2026 10:15:00 DR Amt:5,000.00 Bal:85,000.00", base + 50 * hour)

        assertFalse("must reuse the existing account, not create a duplicate", result.accountCreated)
        val account = dao.accounts.single()
        assertEquals("85000.00", account.latestBalanceAmount)
        assertEquals("SMS", account.latestBalanceSource)
    }

    @Test
    fun `a manual balance no longer blocks an SMS whose date can't be read`() = runTest {
        repository.addAccount("Stanbic IBTC", "4821", "NGN", null, null)
        val id = dao.accounts.single().accountId
        repository.adjustBalance(id, "NGN", "750.40")

        // No date in the text at all: the SMS arrival time must be used.
        val later = System.currentTimeMillis() + hour
        sms("Stanbic", "Acct:XXXXXX4821 has been debited NGN500.00. Avail Bal:NGN1,429.91", later)

        val account = dao.accounts.single()
        assertEquals("1429.91", account.latestBalanceAmount)
        assertEquals(later, account.latestBalanceEventAt)
    }

    @Test
    fun `an older SMS read during a full rescan does not overwrite a newer balance`() = runTest {
        sms("GTBank", "Acct: 0488758461 Amt: NGN500.00 DR Avail Bal: NGN9,000.00 Date: 28-Nov-2026 10:00", base + 51 * hour)
        sms("GTBank", "Acct: 0488758461 Amt: NGN500.00 DR Avail Bal: NGN1,000.00 Date: 20-Nov-2026 10:00", base + 52 * hour)

        assertEquals("9000.00", dao.accounts.single().latestBalanceAmount)
    }

    @Test
    fun `the same alert seen as SMS and as a notification is stored once`() = runTest {
        val body = "Acct: 0488758461 Amt: NGN500.00 DR Avail Bal: NGN9,000.00 Date: 28-Nov-2026 10:00"
        sms("GTBank", body, base)
        ingestor.ingest(parse("GTBank", body, base + 2000), MessageSource.NOTIFICATION, base + 2000)

        assertEquals(1, dao.accounts.size)
        assertEquals(1, dao.transactions.size)
    }

    @Test
    fun `two accounts at the same bank stay separate`() = runTest {
        sms("GTBank", "Acct: 0488758461 Amt: NGN500.00 DR Avail Bal: NGN9,000.00 Date: 28-Nov-2026 10:00", base)
        sms("GTBank", "Acct: 0122334455 Amt: NGN100.00 CR Avail Bal: NGN300.00 Date: 28-Nov-2026 11:00", base)

        assertEquals(2, dao.accounts.size)
        assertEquals(setOf("9000.00", "300.00"), dao.accounts.map { it.latestBalanceAmount }.toSet())
    }

    @Test
    fun `ambiguous match is not guessed and does not create a duplicate`() = runTest {
        repository.addAccount("Access Bank", "0001110765", "NGN", null, null)
        repository.addAccount("Access Bank", "0002220765", "NGN", null, null)

        val result = sms("AccessBank", "Debit Amt:NGN40,000.00 Acc:000******765 Date:28/11/2026 Avail Bal:NGN970,947.50", base)

        assertNull(result.accountId)
        assertEquals(2, dao.accounts.size)
        assertEquals("NEEDS_ACCOUNT_REVIEW", dao.transactions.single().reviewStatus)
    }

    @Test
    fun `an account created without a number adopts the number from a later alert`() = runTest {
        sms("Providus", "Debit Alert: NGN20,400.00 POS on 28/11/2026 @ 07:59:02 Bal: NGN41,959.76", base)
        sms("Providus", "Acct: 1234567890 Credit Alert: NGN1,000.00 on 28/11/2026 @ 09:00:00 Bal: NGN42,959.76", base + hour)

        val account = dao.accounts.single()
        assertEquals("1234567890", account.accountIdentifier)
        assertEquals("42959.76", account.latestBalanceAmount)
    }

    @Test
    fun `a promotional message is ignored and creates nothing`() = runTest {
        val result = parser.parse("Stanbic", "Enjoy zero fees this December! Dial *909# to check your balance.", base)
        assertTrue(result is BankParseResult.Rejected)
        assertTrue(dao.accounts.isEmpty())
    }

    private fun gtb(amount: String, direction: String, balance: String) =
        "Acct: 0488758461 Amt: NGN$amount $direction Avail Bal: NGN$balance"

    @Test
    fun `a deleted account is not brought back by old SMS but a new one adds it again`() = runTest {
        sms("GTBank", gtb("500.00", "DR", "9,000.00"), base)
        dao.deleteAccountAndHistory(dao.accounts.single().accountId, deletedAt = base + hour)

        val old = sms("GTBank", gtb("500.00", "DR", "9,000.00"), base)
        assertFalse(old.accountCreated)
        assertTrue(dao.accounts.isEmpty())
        assertTrue(dao.transactions.isEmpty())

        assertTrue(sms("GTBank", gtb("100.00", "DR", "8,900.00"), base + 2 * hour).accountCreated)
    }

    @Test
    fun `a genuine repeat days later is kept, the same alert read twice is not`() = runTest {
        val body = gtb("500.00", "DR", "0.00")
        sms("GTBank", body, base)
        sms("GTBank", body, base + 1000)
        assertEquals(1, dao.transactions.size)
        val later = base + 72 * hour
        sms("GTBank", body, later)
        sms("GTBank", body, base) // full rescan
        sms("GTBank", body, later)
        assertEquals(2, dao.transactions.size)
        assertEquals(2, dao.observations.size)
    }

    @Test
    fun `adding an account that already exists is refused`() = runTest {
        sms("GTBank", gtb("500.00", "DR", "9,000.00"), base)
        assertFalse(repository.addAccount("gtb", "8461", "ngn", null, null))
        assertTrue(repository.addAccount("GTBank", "7777", "NGN", null, null))
        assertEquals(2, dao.accounts.size)
    }
}
