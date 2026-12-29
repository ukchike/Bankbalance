package com.bankscope.parser

import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * Deterministic parser for Nigerian bank SMS and app-notification alerts. The sender (SMS
 * address, notification title or app label) is supplied by the ingestion layer. It never guesses
 * missing account digits; masked identifiers such as `219****043` are returned as-is.
 */
class NigerianBankMessageParser(
    private val zoneId: ZoneId = ZoneId.systemDefault()
) {
    companion object {
        const val VERSION = "ng-bank-parser-0.3.0"

        private const val CURRENCY = """(NGN|N(?=\s?[-.\d])|₦|USD|US\$|\$|GBP|£|EUR|€)"""
        private const val NUMBER = """(-?(?:\d[\d,]*(?:\.\d{1,2})?|\.\d{1,2}))"""

        private val balanceRegex = Regex(
            """(?i)\b(avail(?:able)?\.?\s*bal(?:ance)?|avl\.?\s*bal(?:ance)?|cle?a?re?d\.?\s*bal(?:ance)?|clr\.?\s*bal|ledger\s*bal(?:ance)?|ledg\.?\s*bal|book\s*bal(?:ance)?|curr(?:ent)?\.?\s*bal(?:ance)?|c\.\s*bal|new\s*bal(?:ance)?|a/?c\s*bal(?:ance)?|acct?\s*bal(?:ance)?|bal(?:ance)?)\s*(?:is|:|=|-)?\s*$CURRENCY?\s*$NUMBER\s*(CR|DR)?"""
        )
        private val amountRegexes = listOf(
            Regex("""(?i)\b(?:amt|amount|cr\s*amt|dr\s*amt|txn\s*amt)\s*[:=]?\s*$CURRENCY?\s*$NUMBER"""),
            Regex("""(?i)\b(?:debit|credit)\s*alert\s*[:=]?\s*$CURRENCY?\s*$NUMBER"""),
            Regex("""(?i)\b(?:debit(?:ed)?|credit(?:ed)?|withdrawal|deposit|transfer)\s*(?:of|with|by|:)?\s*$CURRENCY\s*$NUMBER"""),
            Regex("""(?i)\b(?:sent|received|paid|transferred)\s*$CURRENCY\s*$NUMBER"""),
            Regex("""(?i)\b(?:DR|CR)\s*:\s*$CURRENCY?\s*$NUMBER""")
        )
        private val accountRegexes = listOf(
            "ACCOUNT" to Regex("""(?i)\bDebit\s*:\s*([0-9Xx*#]{4,})\s+Amt\b"""),
            "ACCOUNT" to Regex("""(?i)(?:\bA\s*/\s*C|\bacct|\baccount|\bacc|\bac)\.?(?:\s*(?:no|number|num)\.?)?\s*[:#\-]?\s*([0-9Xx*#]{2,}[0-9]{2,}|[0-9]{4,})""")
        )
        private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
        private const val DATE = """\d{1,2}[-/ ](?:[A-Za-z]{3,9}|\d{1,2})[-/ ]\d{2,4}|\d{4}[-/]\d{1,2}[-/]\d{1,2}"""
        private const val TIME = """\d{1,2}:\d{2}(?::\d{2})?(?:\s*[AaPp]\.?[Mm]\b)?"""
        private const val DATE_TIME_GAP = """\s*(?:,|@|\bat\b|T|\btime\s*:)?\s*"""
        private val dateCandidates = listOf(
            Regex("""(?i)\b(?:date|dt|time|when)\s*[:=]?\s*((?:$DATE)(?:$DATE_TIME_GAP$TIME)?)"""),
            Regex("""(?i)\b((?:$DATE)$DATE_TIME_GAP$TIME)"""),
            Regex("""(?i)\bon\s+((?:$DATE))\b""")
        )
        private val dayFirst = Regex("""^(\d{1,2})[-/ ]([A-Za-z]{3,9}|\d{1,2})[-/ ](\d{4}|\d{2})(?!\d)""")
        private val yearFirst = Regex("""^(\d{4})[-/](\d{1,2})[-/](\d{1,2})(?!\d)""")
        private val timeOfDay = Regex("""(\d{1,2}):(\d{2})(?::(\d{2}))?\s*([AaPp])?""")

        /** Field labels used by bank alerts; free text (narration, payee) runs up to the next one. */
        private const val LABELS =
            """(?:To|Frm|From|(?:(?:CR|DR)\s*)?Am(?:oun)?t|Desc|Narration|Narr|Remarks?|Details?|Ref|When|Date|DT|Time|(?:Avail(?:able)?|Avl|Ledger|Book|Curr(?:ent)?|Clr|Cleared)\.?\s*Bal(?:ance)?|Bal(?:ance)?|Total|Acct|Acc|A/C)"""

        /**
         * Some alerts run fields together with no space ("xxxx674Amt: N3,000.00Desc: ...When: ...
         * 10:28pmBal: ..."). Put each capitalised label back on its own line.
         */
        private val gluedLabel = Regex(
            """(?<=[A-Z0-9!.*)]|[0-9][ap]m)(?=(?:To|Frm|From|Amt|Desc|Ref|When|Date|Bal|Acct)\s?:)"""
        )

        private fun field(names: String) = Regex(
            """(?i)(?:^|[\s,;!|])(?:$names)\s*:\s*(.*?)(?=[,;]?\s+$LABELS\s*(?:No\.?\s*)?:|[,;]\s*$LABELS\s*:|\n|$)"""
        )
        private val descriptionField = field("Desc|Narration|Narr|Remarks?|Details?")
        private val fromField = field("Frm|From")
        private val toField = field("To")
        private val freeTextFields = listOf(descriptionField, field("Ref"), fromField, toField)
        /** Zenith puts the narration, unlabelled, between the date and the amount. */
        private val zenithNarration = Regex("""(?is)\bDT\s*:\s*(?:$DATE)(?:\s*$TIME)?\s+(.+?)\s*\b(?:CR|DR)\s*Amt\s*:""")
        private val ownNumber = Regex("""^([0-9Xx*#]*[0-9]{3,})$""")

        private val debitWords = Regex("""(?i)\bdebit(?:ed)?\b(?!\s*card)|\bDR\b|\bwithdrawal\b|\b(?:you(?:\s+have|'ve)?\s+(?:just\s+)?(?:sent|transferred|paid)|money\s+sent)\b""")
        private val creditWords = Regex("""(?i)\bcredit(?:ed)?\b(?!\s*card)|\bCR\b|\bdeposit\b|\b(?:you(?:\s+have|'ve)?\s+(?:just\s+)?received|money\s+received)\b""")
        private val failedWords = Regex("""(?i)\b(?:declined|unsuccessful|failed|insufficient)\b""")
        private val oneTimeCode = Regex("""(?i)\bOTP\b|\bone[- ]time\s+(?:password|pin|code)\b""")

        private fun tidy(body: String): String = body
            .replace('\u00A0', ' ').replace("\r\n", "\n").replace('\r', '\n')
            .replace(gluedLabel, "\n")

        /** The message without narration, reference and payee text, which can contain anything ("DR OBI", other banks). */
        fun withoutFreeText(body: String): String =
            freeTextFields.fold(tidy(body)) { text, regex -> text.replace(regex, " ") }

        /** Order of preference when one message reports several balances. */
        private fun balancePriority(label: String): Int = when {
            "avail" in label || "avl" in label -> 0
            "cle" in label || "clr" in label -> 1
            "led" in label || "book" in label -> 3
            else -> 2
        }
    }

    fun identifyInstitution(sender: String): String? = Institutions.resolve(sender)

    fun parse(sender: String, rawBody: String, receivedAtEpochMillis: Long): BankParseResult {
        val body = tidy(rawBody)
        val institution = identifyInstitution(sender)
            ?: return BankParseResult.Rejected("Unrecognised bank or notification sender")

        val balanceMatch = balanceRegex.findAll(body)
            .filter { normaliseAmount(it.groupValues[3]) != null }
            .minByOrNull { balancePriority(it.groupValues[1].lowercase(Locale.ROOT)) }
        val amountMatch = amountRegexes.firstNotNullOfOrNull { it.find(body) }
        val transactionAmount = amountMatch?.groupValues?.get(2)?.let(::normaliseAmount)?.removePrefix("-")
        val fixedText = withoutFreeText(body)
        val direction = if (failedWords.containsMatchIn(fixedText)) null else directionOf(balanceRegex.replace(fixedText, " ")) ?: directionOf(body)
        if (balanceMatch == null && oneTimeCode.containsMatchIn(body)) {
            return BankParseResult.Rejected("One-time code, not a transaction alert")
        }
        if (balanceMatch == null && (transactionAmount == null || direction == null)) {
            return BankParseResult.Rejected("No reported balance or complete debit/credit transaction details found")
        }

        val balance = balanceMatch?.let { match ->
            val amount = normaliseAmount(match.groupValues[3])
            if (amount != null && isOverdrawn(match, body)) amount.removePrefix("-").let { "-$it" } else amount
        }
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
        } ?: ownAccountFromTransfer(body, direction)?.let { "ACCOUNT" to it }

        val (eventAt, dateOnly, dateWarning) = extractEventTime(body, receivedAtEpochMillis)
        val warnings = mutableListOf<String>()
        if (account == null) warnings += "No explicit account identifier"
        if (eventAt == null) warnings += "No reliable event timestamp found; SMS time is used instead"
        if (dateOnly) warnings += "Event date has no time component"
        if (balanceMatch == null) warnings += "Transaction alert did not include a reported balance"
        if (balanceMatch != null && balanceType == "UNKNOWN") warnings += "Balance type is not explicitly identified as available or current"
        if (dateWarning != null) warnings += dateWarning

        val description = descriptionOf(body, direction)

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

    /** Whichever of the debit/credit wordings comes first, since alerts lead with it. */
    private fun directionOf(text: String): String? {
        val debit = debitWords.find(text)?.range?.first
        val credit = creditWords.find(text)?.range?.first
        return when {
            debit == null && credit == null -> null
            credit == null || (debit != null && debit < credit) -> "DEBIT"
            else -> "CREDIT"
        }
    }

    /** "Bal:NGN1,119.69DR" is an overdraft. "Bal:500.00 DR Amt:..." is not: that DR starts the next field. */
    private fun isOverdrawn(balance: MatchResult, body: String): Boolean {
        if (!balance.groupValues[4].equals("DR", ignoreCase = true)) return false
        val glued = balance.value.dropLast(2).lastOrNull()?.isDigit() == true
        val rest = body.substring(balance.range.last + 1).trimStart()
        return glued && !rest.startsWith("Amt", ignoreCase = true) && !rest.startsWith(":")
    }

    /**
     * Alerts such as Source MFB's name the user's own account only as "Frm: xxxx674" (money sent) or
     * "To: xxxx674" (money received). The other side is the payee, so it is never used.
     */
    private fun ownAccountFromTransfer(body: String, direction: String?): String? {
        val own = when (direction) { "DEBIT" -> fromField; "CREDIT" -> toField; else -> return null }
        val value = own.find(body)?.groupValues?.get(1)?.trim() ?: return null
        return ownNumber.find(value)?.groupValues?.get(1)?.uppercase(Locale.ROOT)
    }

    private fun descriptionOf(body: String, direction: String?): String? {
        val narration = descriptionField.find(body)?.groupValues?.get(1) ?: zenithNarration.find(body)?.groupValues?.get(1)
        val other = when (direction) { "DEBIT" -> "To" to toField; "CREDIT" -> "From" to fromField; else -> null }
            ?.let { (word, regex) -> regex.find(body)?.groupValues?.get(1)?.trim()?.takeIf { v -> v.any(Char::isLetter) && !ownNumber.matches(v) }?.let { "$word $it" } }
        return listOfNotNull(other, narration?.replace(Regex("\\s+"), " ")?.trim(' ', '-', ',', ';'))
            .filter { it.isNotBlank() }.joinToString(" · ").take(120).ifEmpty { null }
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

        val parsed = parseDateTime(raw)
        if (parsed == null) return Triple(null, false, "Event date was present but could not be parsed")

        val (millis, dateOnly) = parsed
        val oneDay = 24 * 60 * 60 * 1000L
        val futureTolerance = if (dateOnly) oneDay else 15 * 60 * 1000L
        if (millis > receivedAt + futureTolerance || millis < receivedAt - 400 * oneDay) {
            return Triple(null, false, "Event date is implausible relative to when the message arrived")
        }
        return Triple(millis, dateOnly, null)
    }

    /** Day-first ("28/12/2026 05:06:43 PM", "26/12/26 at 10:28pm", "01-MAR-26") or ISO. Second value: no time of day. */
    private fun parseDateTime(raw: String): Pair<Long, Boolean>? {
        val (match, date) = dayFirst.find(raw)?.let { m ->
            val (d, mon, y) = m.destructured
            val month = mon.toIntOrNull() ?: (MONTHS.indexOf(mon.take(3).lowercase(Locale.ROOT)) + 1)
            m to runCatching { LocalDate.of(if (y.length == 2) 2000 + y.toInt() else y.toInt(), month, d.toInt()) }.getOrNull()
        } ?: yearFirst.find(raw)?.let { m ->
            val (y, mon, d) = m.destructured
            m to runCatching { LocalDate.of(y.toInt(), mon.toInt(), d.toInt()) }.getOrNull()
        } ?: return null
        if (date == null) return null

        val clock = timeOfDay.find(raw, match.range.last + 1)
            ?: return date.atStartOfDay(zoneId).toInstant().toEpochMilli() to true
        val (h, min, sec, half) = clock.destructured
        val hour = when {
            half.equals("p", true) && h.toInt() < 12 -> h.toInt() + 12
            half.equals("a", true) && h.toInt() == 12 -> 0
            else -> h.toInt()
        }
        return runCatching {
            date.atTime(hour, min.toInt(), sec.ifEmpty { "0" }.toInt()).atZone(zoneId).toInstant().toEpochMilli() to false
        }.getOrNull()
    }
}
