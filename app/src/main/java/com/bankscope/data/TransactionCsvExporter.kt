package com.bankscope.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object TransactionCsvExporter {
    fun toCsv(rows: List<TransactionEntity>): String {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val header = listOf(
            "Institution", "Account suffix", "Direction", "Amount", "Currency",
            "Description", "Category", "Internal transfer", "Event date", "Received date", "Source", "Confidence", "Review status"
        )
        val lines = mutableListOf(header.joinToString(",") { csvEscape(it) })
        rows.forEach { row ->
            val values = listOf(
                text(row.institutionName),
                row.accountHint?.filter(Char::isDigit)?.takeLast(4).orEmpty(),
                row.direction.orEmpty(),
                row.amount.orEmpty(),
                row.currencyCode,
                text(row.description.orEmpty()),
                row.category,
                row.isInternalTransfer.toString(),
                row.eventAt?.let { dateFormat.format(Date(it)) }.orEmpty(),
                dateFormat.format(Date(row.receivedAt)),
                row.sourceType,
                row.confidence.toString(),
                row.reviewStatus
            )
            lines += values.joinToString(",") { csvEscape(it) }
        }
        return lines.joinToString("\r\n")
    }

    /**
     * Narrations are written by whoever sent the money. A leading =, +, - or @ would run as a
     * formula when the file is opened in Excel, so such text is marked as plain text.
     */
    private fun text(value: String): String =
        if (value.firstOrNull()?.let { it in "=+-@\t\r" } == true) "'$value" else value

    private fun csvEscape(value: String): String =
        "\"" + value.replace("\"", "\"\"") + "\""
}
