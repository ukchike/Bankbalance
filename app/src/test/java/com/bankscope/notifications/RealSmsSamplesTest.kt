package com.bankscope.notifications

import com.bankscope.data.FakeBankAccountDao
import com.bankscope.data.MessageIngestor
import com.bankscope.parser.NigerianBankMessageParser
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * Real alerts from the owner's phone (Dec 2026), names and references replaced. They go through
 * the same entry point as the inbox scan and the live SMS receiver.
 */
class RealSmsSamplesTest {
    private val parser = NigerianBankMessageParser(ZoneId.of("Africa/Lagos"))
    private lateinit var dao: FakeBankAccountDao
    private lateinit var ingestor: MessageIngestor

    @Before fun setUp() {
        dao = FakeBankAccountDao()
        ingestor = MessageIngestor(dao)
    }

    private suspend fun sms(sender: String, body: String, at: Long) =
        SmsInboxImporter.ingestSms(parser, ingestor, sender, body, at)

    private val stanbic1 = """
        Acc: xx2953
        Debit: N100,000.00
        Desc: IFO bed frame  bed 0000122611
        Ref: PAYEE NAME!OWNER
        Date: 25/11/2026 02:00 PM
        Bal: NGN52,456.79
    """.trimIndent()

    private val stanbic2 = """
        Acc: xx2953
        Debit: N50,000.00
        Desc: IFO self self 00001226112514091
        Ref: OWNER NAME!OWNER
        Date: 25/11/2026 02:09 PM
        Bal: NGN2,429.91
    """.trimIndent()

    private val stanbic3 = """
        Acc: xx2953
        Debit: N500.00
        Desc: IFO e0f2273f-4cf0-44c1
        SOC-MTN-080606809
        Ref: 2611251310525108D8
        Date: 25/11/2026 02:10 PM
        Bal: NGN1,929.91
    """.trimIndent()

    private val stanbicOtp = "33754 is your Stanbic IBTC Bank OTP. Do not share. Queries? Call +2342014222222."

    private val stanchart = "Debit Alert! Acct:xxxxxx7139, Amt:NGN595.56, Desc:5004527139 OWNER NAME WRB SEG100 " +
        "ACCOUNT CLOSURE 2225, Date:2026-06-05, Bal:NGN0.00"

    private val t1 = 1_795_611_600_000L // 25 Nov 2026 14:00 Lagos
    private val t2 = 1_795_612_140_000L // 14:09
    private val t3 = 1_795_612_200_000L // 14:10

    @Test fun `stanbic alerts create one account and end on the latest balance`() = runTest {
        sms("StanbicIBTC", stanbic1, t1)
        sms("StanbicIBTC", stanbicOtp, t1 + 60_000)
        sms("StanbicIBTC", stanbic2, t2)
        sms("StanbicIBTC", stanbic3, t3)

        val account = dao.accounts.single()
        assertEquals("Stanbic IBTC", account.institutionName)
        assertEquals("2953", account.accountIdentifier.takeLast(4))
        assertEquals("NGN", account.currencyCode)
        assertEquals("1929.91", account.latestBalanceAmount)
        assertEquals(t3, account.latestBalanceEventAt) // the bank's stated 02:10 PM
        assertEquals("SMS", account.latestBalanceSource)
        assertEquals(3, dao.transactions.size)
        assertEquals(setOf("100000.00", "50000.00", "500.00"), dao.transactions.map { it.amount }.toSet())
        assertEquals(setOf("DEBIT"), dao.transactions.map { it.direction }.toSet())
    }

    @Test fun `stanbic scanned newest first still ends on the latest balance`() = runTest {
        sms("StanbicIBTC", stanbic3, t3)
        sms("StanbicIBTC", stanbic1, t1)
        sms("StanbicIBTC", stanbic2, t2)
        assertEquals("1929.91", dao.accounts.single().latestBalanceAmount)
    }

    @Test fun `stanbic OTP is ignored`() = runTest {
        assertNull(sms("StanbicIBTC", stanbicOtp, t1))
        assertEquals(0, dao.accounts.size)
    }

    @Test fun `standard chartered closure alert records a zero balance on account 7139`() = runTest {
        sms("StanChart", stanchart, 1_780_671_060_000L)
        val account = dao.accounts.single()
        assertEquals("Standard Chartered", account.institutionName)
        assertEquals("7139", account.accountIdentifier.takeLast(4))
        assertEquals("0.00", account.latestBalanceAmount)
        assertEquals("595.56", dao.transactions.single().amount)
    }

    @Test fun `standard chartered promo messages are ignored`() = runTest {
        assertNull(sms("StanChart", "Update your SC Mobile app today to enjoy exciting new features like real-time Transaction Limit Management and Transaction Receipts for your transfers.", 1_000L))
        assertNull(sms("StanChart", "Dear Client, in view of the Christmas holiday, our branches will be closed on 25th & 26th Dec to re-open 29th Dec, 2025.Our digital platforms are available 24/7", 1_000L))
        assertEquals(0, dao.accounts.size)
    }
}
