package com.bankscope.data

import com.bankscope.parser.Institutions

/**
 * Decides whether an account identifier from a bank alert (often masked, e.g. `226****071`,
 * `312XXXX901`, `0236****66`) refers to an account the user already has, whose own identifier
 * may be a full 10-digit NUBAN, a few last digits, or an earlier masked identifier.
 *
 * Masked characters are unknown, so two identifiers are compatible when their visible leading
 * and trailing digits don't contradict each other, and they agree on at least three digits in
 * total. An identifier of fewer than 10 plain digits is treated as "last digits only".
 */
object AccountMatcher {
    private const val NUBAN_LENGTH = 10
    private const val MIN_EVIDENCE = 3

    private data class Shape(val lead: String, val trail: String)

    private fun shape(identifier: String): Shape? {
        val cleaned = identifier.uppercase().replace(Regex("[\\s.\\-]"), "")
        if (cleaned.isEmpty()) return null
        if (cleaned.all(Char::isDigit)) {
            return if (cleaned.length >= NUBAN_LENGTH) Shape(cleaned, cleaned) else Shape("", cleaned)
        }
        val lead = cleaned.takeWhile(Char::isDigit)
        val trail = cleaned.takeLastWhile(Char::isDigit)
        return if (lead.isEmpty() && trail.isEmpty()) null else Shape(lead, trail)
    }

    fun identifiersMatch(a: String, b: String): Boolean {
        val x = shape(a) ?: return false
        val y = shape(b) ?: return false
        if (x.trail.isEmpty() || y.trail.isEmpty()) return false
        if (!(x.trail.endsWith(y.trail) || y.trail.endsWith(x.trail))) return false
        val trailEvidence = minOf(x.trail.length, y.trail.length)
        var leadEvidence = 0
        if (x.lead.isNotEmpty() && y.lead.isNotEmpty()) {
            if (!(x.lead.startsWith(y.lead) || y.lead.startsWith(x.lead))) return false
            leadEvidence = minOf(x.lead.length, y.lead.length)
        }
        return trailEvidence + leadEvidence >= MIN_EVIDENCE
    }

    fun sameInstitution(a: String, b: String): Boolean =
        Institutions.canonical(a).equals(Institutions.canonical(b), ignoreCase = true)

    /** Short suffix for display, e.g. "••0071" or "••071". */
    fun displaySuffix(identifier: String): String {
        val trail = identifier.takeLastWhile(Char::isDigit)
        return when {
            trail.isNotEmpty() -> trail.takeLast(4)
            identifier.isNotBlank() -> identifier.takeLast(4)
            else -> ""
        }
    }

    /**
     * Masked number for display that keeps the visible leading digits too, so two accounts at the
     * same bank ending in the same digits are told apart: "301••901" vs "312••901". Falls back to
     * "••0071" when only trailing digits are known.
     */
    fun displayMasked(identifier: String): String {
        val cleaned = identifier.uppercase().replace(Regex("[\\s.\\-]"), "")
        if (cleaned.isEmpty()) return ""
        val lead = if (cleaned.all(Char::isDigit)) "" else cleaned.takeWhile(Char::isDigit)
        val tail = displaySuffix(cleaned)
        return if (lead.isNotEmpty()) "${lead.take(3)}••${tail.takeLast(3)}" else "••$tail"
    }
}
