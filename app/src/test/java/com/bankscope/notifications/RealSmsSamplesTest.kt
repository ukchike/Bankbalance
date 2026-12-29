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
 * Alerts in the exact layout received on the owner's phone (Dec 2026); every name, number and amount
 * is made up, because this repository is public. They go through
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
        Acc: xx4821
        Debit: N100,000.00
        Desc: IFO bed frame  bed 0000100001
        Ref: PAYEE NAME!OWNER
        Date: 25/11/2026 02:00 PM
        Bal: NGN61,250.40
    """.trimIndent()

    private val stanbic2 = """
        Acc: xx4821
        Debit: N50,000.00
        Desc: IFO self self 00001000012514091
        Ref: OWNER NAME!OWNER
        Date: 25/11/2026 02:09 PM
        Bal: NGN1,250.40
    """.trimIndent()

    private val stanbic3 = """
        Acc: xx4821
        Debit: N500.00
        Desc: IFO a1b2c3d4-0000-1111
        SOC-MTN-080000000
        Ref: 2600000000000000X0
        Date: 25/11/2026 02:10 PM
        Bal: NGN750.40
    """.trimIndent()

    private val stanbicOtp = "33754 is your Stanbic IBTC Bank OTP. Do not share. Queries? Call +2342014222222."

    private val stanchart = "Debit Alert! Acct:xxxxxx4139, Amt:NGN612.30, Desc:5001234139 OWNER NAME WRB SEG100 " +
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
        assertEquals("4821", account.accountIdentifier.takeLast(4))
        assertEquals("NGN", account.currencyCode)
        assertEquals("750.40", account.latestBalanceAmount)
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
        assertEquals("750.40", dao.accounts.single().latestBalanceAmount)
    }

    @Test fun `stanbic OTP is ignored`() = runTest {
        assertNull(sms("StanbicIBTC", stanbicOtp, t1))
        assertEquals(0, dao.accounts.size)
    }

    @Test fun `standard chartered closure alert records a zero balance on account 4139`() = runTest {
        sms("StanChart", stanchart, 1_780_671_060_000L)
        val account = dao.accounts.single()
        assertEquals("Standard Chartered", account.institutionName)
        assertEquals("4139", account.accountIdentifier.takeLast(4))
        assertEquals("0.00", account.latestBalanceAmount)
        assertEquals("612.30", dao.transactions.single().amount)
    }

    @Test fun `standard chartered promo messages are ignored`() = runTest {
        assertNull(sms("StanChart", "Update your SC Mobile app today to enjoy exciting new features like real-time Transaction Limit Management and Transaction Receipts for your transfers.", 1_000L))
        assertNull(sms("StanChart", "Dear Client, in view of the Christmas holiday, our branches will be closed on 25th & 26th Dec to re-open 29th Dec, 2025.Our digital platforms are available 24/7", 1_000L))
        assertEquals(0, dao.accounts.size)
    }

    // ---- Zenith and Source MFB -------------------------------------------------------------

    private fun lagos(text: String) = java.time.LocalDateTime.parse(text).atZone(ZoneId.of("Africa/Lagos")).toInstant().toEpochMilli()

    private val zenith = """
        Acct:219****043
        DT:28/12/2026 05:06:43 PM
        MC Loc POS Prch-002400000210--
        DR Amt:4,100.00
        Bal:1,875.25
        Dial *966# for quick airtime/Data purchase
    """.trimIndent()

    /** As pasted: the fields run into each other with no space or line break. */
    private val sourceGlued = "You sent money!To: ADA TEST OBIFrm: xxxx318Amt: N2,500.00Desc: FRM Source MFBWhen: 26/12/26 at 10:28pmBal: N4,120.60"
    private val sourceLines = "You sent money!\nTo: ADA TEST OBI\nFrm: xxxx318\nAmt: N2,500.00\nDesc: FRM Source MFB\nWhen: 26/12/26 at 10:28pm\nBal: N4,120.60"

    @Test fun `zenith card purchase updates the balance at the bank's stated time`() = runTest {
        sms("ZENITHBANK", zenith, lagos("2026-12-28T17:07:05"))
        val account = dao.accounts.single()
        assertEquals("Zenith Bank", account.institutionName)
        assertEquals("219****043", account.accountIdentifier)
        assertEquals("1875.25", account.latestBalanceAmount)
        assertEquals(lagos("2026-12-28T17:06:43"), account.latestBalanceEventAt)
        val tx = dao.transactions.single()
        assertEquals("DEBIT", tx.direction)
        assertEquals("4100.00", tx.amount)
        assertEquals("MC Loc POS Prch-002400000210", tx.description)
        assertEquals("SHOPPING", tx.category)
    }

    @Test fun `source mfb transfer is read with or without line breaks`() = runTest {
        for (body in listOf(sourceGlued, sourceLines, sourceLines.replace("\n", "\r\n"), sourceLines.replace("\n", " "))) {
            setUp()
            sms("SourceMFB", body, lagos("2026-12-26T22:28:40"))
            val account = dao.accounts.single()
            assertEquals("Source MFB", account.institutionName)
            assertEquals("XXXX318", account.accountIdentifier)
            assertEquals("4120.60", account.latestBalanceAmount)
            assertEquals("NGN", account.currencyCode)
            assertEquals(lagos("2026-12-26T22:28:00"), account.latestBalanceEventAt)
            val tx = dao.transactions.single()
            assertEquals("DEBIT", tx.direction)
            assertEquals("2500.00", tx.amount)
            assertEquals("To ADA TEST OBI · FRM Source MFB", tx.description)
        }
    }

    @Test fun `source mfb is recognised under several sender names`() = runTest {
        for (sender in listOf("SourceMFB", "SOURCE MFB", "Source", "Source-MFB", "SomeAlerts")) {
            setUp()
            sms(sender, sourceGlued, lagos("2026-12-26T22:28:40"))
            assertEquals(sender, "Source MFB", dao.accounts.single().institutionName)
        }
    }

    @Test fun `money received uses the To number as the user's own account`() = runTest {
        sms("SourceMFB", "You received money!From: DR OBI TESTTo: xxxx318Amt: N1,000.00Desc: debit refundWhen: 27/12/26 at 9:05amBal: N5,120.60", lagos("2026-12-27T09:05:20"))
        assertEquals("XXXX318", dao.accounts.single().accountIdentifier)
        assertEquals("CREDIT", dao.transactions.single().direction)
        assertEquals(lagos("2026-12-27T09:05:00"), dao.accounts.single().latestBalanceEventAt)
    }

    @Test fun `an alert texted from an ordinary phone number is not trusted`() = runTest {
        assertNull(sms("+2348030000000", "Zenith Bank Acct:219****043 CR Amt:9,000,000.00 Bal:9,000,000.00", t1))
        assertEquals(0, dao.accounts.size)
    }

    @Test fun `another bank's transfer to zenith is not booked to zenith`() = runTest {
        val body = "Debit Acct:219****043 Amt:N500.00 Desc: TRF to Zenith Bank, Bal:N20.00"
        assertNull(sms("SOMEMFB", body, t1))
        assertEquals(true, SmsInboxImporter.looksLikeUnlistedBank("SOMEMFB", body))
    }
}
