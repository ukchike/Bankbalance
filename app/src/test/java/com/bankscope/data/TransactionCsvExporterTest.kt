package com.bankscope.data

import org.junit.Assert.*
import org.junit.Test

class TransactionCsvExporterTest {
    @Test fun exportsHeaderAndEscapesDescription() {
        val csv = TransactionCsvExporter.toCsv(
            listOf(
                TransactionEntity(
                    transactionId = "t1",
                    accountId = null,
                    institutionName = "Access Bank",
                    accountHint = "XXXX1234",
                    direction = "DEBIT",
                    amount = "1250.00",
                    currencyCode = "NGN",
                    description = "Transfer, rent",
                    eventAt = 1_700_000_000_000,
                    receivedAt = 1_700_000_000_000,
                    sourceType = "GMAIL",
                    confidence = 0.9,
                    deduplicationFingerprint = "fp",
                    reviewStatus = "MATCHED"
                )
            )
        )
        assertTrue(csv.startsWith("\"Institution\","))
        assertTrue(csv.contains("\"Transfer, rent\""))
    }

    @Test fun narrationCannotRunAsASpreadsheetFormula() {
        val row = TransactionEntity(
            transactionId = "t", accountId = null, institutionName = "UBA", accountHint = null, direction = "CREDIT", amount = "1.00",
            currencyCode = "NGN", description = "=HYPERLINK(\"http://x\")", eventAt = null, receivedAt = 0L, sourceType = "SMS",
            confidence = 1.0, deduplicationFingerprint = "f", reviewStatus = "MATCHED"
        )
        assertTrue(TransactionCsvExporter.toCsv(listOf(row)).contains("\"'=HYPERLINK"))
    }
}
