package com.bankscope.parser

import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId

class NigerianBankMessageParserTest {
    private val parser = NigerianBankMessageParser(ZoneId.of("Africa/Lagos"))
    private val receivedAt = 1_795_000_000_000L

    private fun success(sender: String, body: String) =
        (parser.parse(sender, body, receivedAt) as BankParseResult.Success).message

    @Test fun parsesEcobankInterestCredit() {
        val result = success("ECOBANK", "Credit:NGN.84 A/C:345******372 SAVINGS ACCOUNT CREDIT INTEREST on 01-MAR-26 Bal:NGN950.23")
        assertEquals("Ecobank", result.institution)
        assertEquals("345******372", result.accountHint)
        assertEquals("950.23", result.reportedBalance)
        assertEquals("NGN", result.currencyCode)
        assertEquals("CREDIT", result.transactionDirection)
        assertTrue(result.eventDateOnly)
    }

    @Test fun parsesFirstBankDebitAndBalance() {
        val result = success("FirstBank", "Debit: 312XXXX901 Amt: NGN20,000.00 Date: 30-JUN-2026 19:57:34 Desc: FIP transfer Bal: NGN1,119.69CR")
        assertEquals("312XXXX901", result.accountHint)
        assertEquals("20000.00", result.transactionAmount)
        assertEquals("1119.69", result.reportedBalance)
        assertEquals("DEBIT", result.transactionDirection)
        assertNotNull(result.eventAtEpochMillis)
    }

    @Test fun parsesGtbankAvailableBalance() {
        val result = success("GTBank", "Acct: 0488758461 Amt: NGN500.00 DR Desc: transfer Avail Bal: NGN1,461.73 Date: 02-Aug-2024 17:47")
        assertEquals("AVAILABLE", result.balanceType)
        assertEquals("1461.73", result.reportedBalance)
        assertEquals("0488758461", result.accountHint)
    }

    @Test fun parsesAccessAndDoesNotConfuseTotalWithAvailable() {
        val result = success("AccessBank", "Debit Amt:NGN40,000.00 Acc:000******765 Date:07/11/2026 Avail Bal:NGN970,947.50 Total:NGN970,997.50")
        assertEquals("970947.50", result.reportedBalance)
        assertEquals("AVAILABLE", result.balanceType)
        assertEquals("000******765", result.accountHint)
    }

    @Test fun parsesAlatByWema() {
        val result = success("ALATbyWEMA", "DR:NGN 19,923.00 Acct No:0236****66 Desc:ALAT NIP TRANSFER Bal:NGN 197,257.10 15-11-2026 11:26:10")
        assertEquals("Wema Bank", result.institution)
        assertEquals("0236****66", result.accountHint)
        assertEquals("197257.10", result.reportedBalance)
        assertEquals("DEBIT", result.transactionDirection)
    }

    @Test fun parsesProvidusBalanceWithoutAssumingCardIsAccountNumber() {
        val result = success("PROVIDUS", "Debit Alert: NGN20,400.00 POS <CHRIST 71******69 on 14/11/2026 @ 07:59:02 Bal: NGN41,959.76")
        assertNull(result.accountHint)
        assertEquals("41959.76", result.reportedBalance)
        assertTrue(result.warnings.any { it.contains("account identifier") })
    }

    @Test fun parsesKeystoneCredit() {
        val result = success("KEYSTONE", "Credit! Acct:601****241 Amt:NGN175.31 Desc: NIDF PAYMENT Date:29-10-2026 00:00 Bal:NGN4,885.91")
        assertEquals("601****241", result.accountHint)
        assertEquals("4885.91", result.reportedBalance)
        assertEquals("CREDIT", result.transactionDirection)
    }

    @Test fun ignoresPromotionalMessages() {
        val result = parser.parse("FirstBank", "FirstOnline is ready when you are! Log in to firstbanknigeria.com", receivedAt)
        assertTrue(result is BankParseResult.Rejected)
    }

    @Test fun rejectsUnknownSender() {
        val result = parser.parse("Unknown Sender", "Bal:NGN100.00", receivedAt)
        assertTrue(result is BankParseResult.Rejected)
    }

    @Test fun recognisesStanbicWhichWasPreviouslyRejected() {
        val result = success("StanbicIBTC", "Acct:XXXXXX4821 Amt:NGN5,000.00 DR Desc:POS PURCHASE Avail Bal:NGN750.40 Date:15-11-2026 06:54")
        assertEquals("Stanbic IBTC", result.institution)
        assertEquals("XXXXXX4821", result.accountHint)
        assertEquals("750.40", result.reportedBalance)
        assertEquals("AVAILABLE", result.balanceType)
        assertEquals("DEBIT", result.transactionDirection)
        assertNotNull(result.eventAtEpochMillis)
    }

    @Test fun parsesDebitedWordingAndNairaShortPrefix() {
        val result = success("UBA", "Your A/C 20XXXX5678 has been debited with N2,500.00 on 16-Nov-2026 14:05. Avl Bal: N48,120.50")
        assertEquals("UBA", result.institution)
        assertEquals("20XXXX5678", result.accountHint)
        assertEquals("2500.00", result.transactionAmount)
        assertEquals("48120.50", result.reportedBalance)
        assertEquals("NGN", result.currencyCode)
        assertEquals("DEBIT", result.transactionDirection)
    }

    @Test fun prefersAvailableBalanceOverLedgerWhicheverComesFirst() {
        val result = success("Fidelity", "Acct:12****89 CR Amt:NGN1,000.00 Ledger Bal:NGN5,000.00 Avail Bal:NGN4,500.00")
        assertEquals("4500.00", result.reportedBalance)
        assertEquals("AVAILABLE", result.balanceType)
    }

    @Test fun parsesGtbankDateTimeWithoutSeconds() {
        val result = success("GTBank", "Acct: 0488758461 Amt: NGN500.00 DR Desc: transfer Avail Bal: NGN1,461.73 Date: 17-Nov-2026 17:47")
        assertNotNull(result.eventAtEpochMillis)
        assertFalse(result.eventDateOnly)
    }

    @Test fun discardsImplausibleEventDateInsteadOfTrustingIt() {
        val result = success("GTBank", "Acct: 0488758461 Amt: NGN500.00 DR Avail Bal: NGN1,461.73 Date: 02-Aug-2019 17:47")
        assertNull(result.eventAtEpochMillis)
    }

    @Test fun discardsStatedTimeLaterThanArrivalSoArrivalTimeIsUsed() {
        // receivedAt is 18 Nov 2026 ~12:07 Lagos; an alert can't describe an event ten hours later.
        val result = success("GTBank", "Acct: 0488758461 Amt: NGN500.00 DR Avail Bal: NGN1,461.73 Date: 18-Nov-2026 22:30")
        assertNull(result.eventAtEpochMillis)
    }

    @Test fun shortAliasesOnlyMatchWholeWords() {
        assertEquals("UBA", parser.identifyInstitution("UBA"))
        assertNull(parser.identifyInstitution("Cuban Restaurant"))
        assertEquals("GTBank", parser.identifyInstitution("GTB"))
    }

    @Test fun doesNotTreatBankNameAsAnAccountIdentifier() {
        val result = success("ZenithBank", "Acct:219****043 DT:15-11-2026 04:53:28 CR Amt:9,000.00 Bal:15,135.75")
        assertEquals("219****043", result.accountHint)
        assertEquals("15135.75", result.reportedBalance)
        assertEquals("NGN", result.currencyCode)
    }

    @Test fun narrationDoesNotDecideDebitOrCredit() {
        val result = success("Fidelity", "Acct:12****89 CR Amt:NGN1,000.00 Desc: DR OBI debit refund, Bal:NGN5,000.00")
        assertEquals("CREDIT", result.transactionDirection)
        assertEquals("DR OBI debit refund", result.descriptionHint)
        assertEquals("CREDIT", success("UBA", "Credit Alert NGN50.00 from DR OBI A/C 20XXXX5678 Bal: N500.00").transactionDirection)
    }

    @Test fun overdrawnBalanceIsNegative() {
        assertEquals("-1119.69", success("FirstBank", "Debit: 312XXXX901 Amt: NGN20,000.00 Bal: NGN1,119.69DR").reportedBalance)
        // Here DR starts the next field.
        assertEquals("1119.69", success("FirstBank", "Acct:312XXXX901 Bal: NGN1,119.69 DR Amt: NGN20.00").reportedBalance)
    }

    @Test fun readsAmountsBelowOneNaira() {
        val result = success("ECOBANK", "Credit:NGN.84 A/C:345******372 INTEREST Bal:NGN.95")
        assertEquals("0.84", result.transactionAmount)
        assertEquals("0.95", result.reportedBalance)
    }

    @Test fun failedTransactionIsNotRecordedButItsBalanceIs() {
        val result = success("GTBank", "Your debit of NGN5,000.00 on Acct: 0488758461 was declined. Avail Bal: NGN61.73")
        assertNull(result.transactionDirection)
        assertEquals("61.73", result.reportedBalance)
    }

    @Test fun oneTimeCodeWithAnAmountIsNotATransaction() {
        assertTrue(parser.parse("GTBank", "Use OTP 482910 to approve debit of NGN5,000.00 on Acct 0488758461", receivedAt) is BankParseResult.Rejected)
    }

    @Test fun readsTwelveHourTimesHoweverTheyAreWritten() {
        fun at(text: String) = success("GTBank", "Acct: 0488758461 Amt: NGN5.00 DR Bal: NGN61.73 Date: $text").eventAtEpochMillis
        val expected = java.time.LocalDateTime.parse("2026-11-17T21:05:00").atZone(ZoneId.of("Africa/Lagos")).toInstant().toEpochMilli()
        for (text in listOf("17/11/2026 9:05 PM", "17/11/26 09:05pm", "17-Nov-2026 21:05", "17-NOV-26 @ 21:05:00", "2026-11-17 21:05", "2026-11-17T21:05:00", "17 November 2026 at 9:05 p.m.", "17/11/2026 Time: 21:05")) {
            assertEquals(text, expected, at(text))
        }
        assertNull(at("31/02/2026 10:00"))
    }
}
