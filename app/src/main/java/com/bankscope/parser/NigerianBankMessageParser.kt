package com.bankscope.parser

import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.DateTimeParseException
import java.util.Locale

/**
 * Deterministic parser for Nigerian bank SMS and app-notification alerts. The sender (SMS
 * address, notification title or app label) is supplied by the ingestion layer. It never guesses
 * missing account digits; masked identifiers such as `226****071` are returned as-is.
 */
class NigerianBankMessageParser(
    private val zoneId: ZoneId = ZoneId.systemDefault()
) {
    companion object {
        const val VERSION = "ng-bank-parser-0.2.0"

        private const val CURRENCY = """(NGN|N(?=\s?[\d])|₦|USD|US\$|\$|GBP|£|EUR|€)"""
        private const val NUMBER = """(-?[\d,]+(?:\.\d{1,2})?)"""

        private val balanceRegex = Regex(
            """(?i)\b(avail(?:able)?\.?\s*bal(?:ance)?|avl\.?\s*bal(?:ance)?|cle?a?re?d\.?\s*bal(?:ance)?|clr\.?\s*bal|ledger\s*bal(?:ance)?|ledg\.?\s*bal|book\s*bal(?:ance)?|curr(?:ent)?\.?\s*bal(?:ance)?|c\.\s*bal|new\s*bal(?:ance)?|a/?c\s*bal(?:ance)?|acct?\s*bal(?:ance)?|bal(?:ance)?)\s*(?:is|:|=|-)?\s*$CURRENCY?\s*$NUMBER\s*(CR|DR)?"""
        )
        private val amountRegexes = listOf(
            Regex("""(?i)\b(?:amt|amount|cr\s*amt|dr\s*amt|txn\s*amt)\s*[:=]?\s*$CURRENCY?\s*$NUMBER"""),
            Regex("""(?i)\b(?:debit|credit)\s*alert\s*[:=]?\s*$CURRENCY?\s*$NUMBER"""),
            Regex("""(?i)\b(?:debit(?:ed)?|credit(?:ed)?|withdrawal|deposit|transfer)\s*(?:of|with|by|:)?\s*$CURRENCY\s*$NUMBER"""),
            Regex("""(?i)\b(?:DR|CR)\s*:\s*$CURRENCY?\s*$NUMBER""")
        )
        private val accountRegexes = listOf(
            "ACCOUNT" to Regex("""(?i)\bDebit\s*:\s*([0-9Xx*#]{4,})\s+Amt\b"""),
            "ACCOUNT" to Regex("""(?i)(?:\bA\s*/\s*C|\bacct|\baccount|\bacc|\bac)\.?(?:\s*(?:no|number|num)\.?)?\s*[:#\-]?\s*([0-9Xx*#]{2,}[0-9]{2,}|[0-9]{4,})""")
        )
        private val dateTimePatterns = listOf(
            "dd-MMM-yyyy HH:mm:ss", "dd-MMM-yyyy HH:mm", "dd-MMM-yy HH:mm:ss", "dd-MMM-yy HH:mm",
            "dd MMM yyyy HH:mm:ss", "dd MMM yyyy HH:mm", "dd/MMM/yyyy HH:mm:ss", "dd/MMM/yyyy HH:mm",
            "dd-MM-yyyy HH:mm:ss", "dd-MM-yyyy HH:mm", "dd/MM/yyyy HH:mm:ss", "dd/MM/yyyy HH:mm",
            "dd-MM-yy HH:mm:ss", "dd-MM-yy HH:mm", "dd/MM/yy HH:mm:ss", "dd/MM/yy HH:mm",
            "dd/MM/yyyy hh:mm:ss a", "dd/MM/yyyy hh:mm a", "dd-MM-yyyy hh:mm a", "dd-MMM-yyyy hh:mm a",
            "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm"
        ).map { DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.ENGLISH) }
        private val datePatterns = listOf(
            "dd-MMM-yyyy", "dd-MMM-yy", "dd MMM yyyy", "dd/MMM/yyyy", "dd-MM-yyyy", "dd/MM/yyyy", "dd-MM-yy", "dd/MM/yy", "yyyy-MM-dd"
        ).map { DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.ENGLISH) }

        private const val DATE = """\d{1,2}[-/ ](?:[A-Za-z]{3,9}|\d{1,2})[-/ ]\d{2,4}|\d{4}-\d{2}-\d{2}"""
        private const val TIME = """\d{1,2}:\d{2}(?::\d{2})?(?:\s*[AaPp][Mm])?"""
        private val dateCandidates = listOf(
            Regex("""(?i)\b(?:date|dt|time)\s*[:=]?\s*((?:$DATE)(?:\s*(?:@|at)?\s*$TIME)?)"""),
            Regex("""(?i)\b((?:$DATE)\s*(?:@|at)?\s*$TIME)"""),
            Regex("""(?i)\bon\s+((?:$DATE))\b""")
        )

        /** Order of preference when one message reports several balances. */
        private fun balancePriority(label: String): Int = when {
            "avail" in label || "avl" in label -> 0
            "cle" in label || "clr" in label -> 1
            "led" in label || "book" in label -> 3
            else -> 2
        }
    }

    fun identifyInstitution(sender: String): String? = Institutions.resolve(sender)

    fun parse(sender: String, body: String, receivedAtEpochMillis: Long): BankParseResult {
        val institution = identifyInstitution(sender)
            ?: return BankParseResult.Rejected("Unrecognised bank or notification sender")

        val balanceMatch = balanceRegex.findAll(body)
            .filter { normaliseAmount(it.groupValues[3]) != null }
            .minByOrNull { balancePriority(it.groupValues[1].lowercase(Locale.ROOT)) }
        val amountMatch = amountRegexes.firstNotNullOfOrNull { it.find(body) }
        val transactionAmount = amountMatch?.groupValues?.get(2)?.let(::normaliseAmount)?.removePrefix("-")
        val direction = when {
            Regex("""(?i)\bdebit(?:ed)?\b|\bDR\b|\bwithdrawal\b|\bdebit\s*alert""").containsMatchIn(body) -> "DEBIT"
            Regex("""(?i)\bcredit(?:ed)?\b|\bCR\b|\bdeposit\b|\bcredit\s*alert""").containsMatchIn(body) -> "CREDIT"
            else -> null
        }
        if (balanceMatch == null && (transactionAmount == null || direction == null)) {
            return BankParseResult.Rejected("No reported balance or complete debit/credit transaction details found")
        }

        val balance = balanceMatch?.groupValues?.get(3)?.let(::normaliseAmount)
        val currencyMarker = balanceMatch?.groupValues?.get(2)?.takeIf { it.isNotEmpty() }
            ?: amountMatch?.groupValues?.get(1)
        val currency = currencyCode(currencyMarker, body)
        val balanceLabel = balanceMatch?.groupValues?.get(1)?.lowercase(Locale.ROOT).orEmpty()
        val balanceType = when {
            "avail" in balanceLabel || "avl" in balanceLabel -> "AVAILABLE"
            "cle" in balanceLabel || "clr" in balanceLabel -> "AVAILABLE"
            "led" in balanceLabel || "book" in balanceLabel -> "LEDGER"
            "cur" in balanceLabel || "c." in balanceLabel -> "CURRENT"
            else -> "UNKNOWN"
        }

        val account = accountRegexes.firstNotNullOfOrNull { (type, regex) ->
            regex.find(body)?.let { type to it.groupValues[1].uppercase(Locale.ROOT) }
        }

        val (eventAt, dateOnly, dateWarning) = extractEventTime(body, receivedAtEpochMillis)
        val warnings = mutableListOf<String>()
        if (account == null) warnings += "No explicit account identifier"
        if (eventAt == null) warnings += "No reliable event timestamp found; SMS time is used instead"
        if (dateOnly) warnings += "Event date has no time component"
        if (balanceMatch == null) warnings += "Transaction alert did not include a reported balance"
        if (balanceMatch != null && balanceType == "UNKNOWN") warnings += "Balance type is not explicitly identified as available or current"
        if (dateWarning != null) warnings += dateWarning

        val description = Regex("""(?i)\b(?:Desc|Narration|Narr|Remark|Details?)\s*:\s*([^\n]+)""")
            .find(body)?.groupValues?.get(1)?.trim()
            ?.take(120)

        val confidence = when {
            account != null && eventAt != null && balanceType != "UNKNOWN" -> 0.98
            account != null && eventAt != null -> 0.92
            account != null -> 0.85
            else -> 0.65
        }

        return BankParseResult.Success(
            ParsedBankMessage(
                institution = institution,
                accountHint = account?.second,
                accountHintType = account?.first,
                transactionDirection = direction,
                transactionAmount = transactionAmount,
                currencyCode = currency,
                reportedBalance = balance,
                balanceType = balanceType,
                eventAtEpochMillis = eventAt,
                eventDateOnly = dateOnly,
                descriptionHint = description,
                confidence = confidence,
                warnings = warnings,
                parserVersion = VERSION
            )
        )
    }

    private fun normaliseAmount(raw: String): String? = runCatching {
        BigDecimal(raw.replace(",", "").trim()).toPlainString()
    }.getOrNull()

    private fun currencyCode(marker: String?, body: String): String {
        return when (marker.orEmpty().uppercase(Locale.ROOT)) {
            "USD", "US$", "$" -> "USD"
            "GBP", "£" -> "GBP"
            "EUR", "€" -> "EUR"
            "NGN", "N", "₦" -> "NGN"
            else -> when {
                Regex("""(?i)\bUSD\b|US\$""").containsMatchIn(body) -> "USD"
                Regex("""(?i)\bGBP\b|£""").containsMatchIn(body) -> "GBP"
                Regex("""(?i)\bEUR\b|€""").containsMatchIn(body) -> "EUR"
                else -> "NGN"
            }
        }
    }

    /**
     * Returns the event time stated in the message, if any. An alert can't describe an event after
     * it arrived, so a stated time more than a few minutes after arrival (a clock or time-zone
     * mismatch) or more than a year before (e.g. a US-style month/day misread) is discarded and the
     * arrival time is used instead. A date with no time of day may be later the same day.
     */
    private fun extractEventTime(body: String, receivedAt: Long): Triple<Long?, Boolean, String?> {
        val raw = dateCandidates.firstNotNullOfOrNull { it.find(body)?.groupValues?.get(1)?.trim() }
            ?: return Triple(null, false, null)

        val cleaned = raw.replace(Regex("""\s*(?:@|\bat\b)\s*""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\s+"), " ").trim()
        val parsed: Pair<Long, Boolean>? = dateTimePatterns.firstNotNullOfOrNull { formatter ->
            try { LocalDateTime.parse(cleaned, formatter).atZone(zoneId).toInstant().toEpochMilli() to false } catch (_: DateTimeParseException) { null }
        } ?: datePatterns.firstNotNullOfOrNull { formatter ->
            try { LocalDate.parse(cleaned, formatter).atStartOfDay(zoneId).toInstant().toEpochMilli() to true } catch (_: DateTimeParseException) { null }
        }
        if (parsed == null) return Triple(null, false, "Event date was present but could not be parsed")

        val (millis, dateOnly) = parsed
        val oneDay = 24 * 60 * 60 * 1000L
        val futureTolerance = if (dateOnly) oneDay else 15 * 60 * 1000L
        if (millis > receivedAt + futureTolerance || millis < receivedAt - 400 * oneDay) {
            return Triple(null, false, "Event date is implausible relative to when the message arrived")
        }
        return Triple(millis, dateOnly, null)
    }
}
