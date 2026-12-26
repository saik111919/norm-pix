package com.example.normpix.finance.statement

import com.example.normpix.finance.domain.parseMinorUnits

/** Which way a statement says money went, in a "Dr" / "Cr" marker. */
enum class StatementSide { Debit, Credit }

/**
 * An amount as a statement cell wrote it, in minor units. [negative] says it carried a minus sign or brackets; [side] is the "Dr" or
 * "Cr" that came with it, when one did.
 */
class StatementAmount(val minor: Long, val negative: Boolean, val side: StatementSide?)

/** Reading the amounts in a bank statement. */
object StatementAmounts {
    /**
     * [cell] as an amount - "1,23,456.78" (Indian grouping), "Rs. 500", "INR 1,200.00", "₹99", "1,234.50 Dr", "Cr 800", "-250",
     * "(250.00)" - or null when it is blank or is not an amount (so a cell of text is never read as zero). Only a decimal point
     * separates the paise: a comma that is followed by one or two digits and nothing more is a decimal comma ("12,50", "1.234,50"),
     * never a thousands mark, since Indian and Western grouping both put three digits (or the last three) after a comma.
     */
    fun parse(cell: String, decimals: Int = 2): StatementAmount? {
        var text = cell.trim()
        // No amount within the ledger's limit needs a long cell. Bound the work of removing wrappers.
        if (text.isEmpty() || text.length > 64) return null
        var negative = false
        var signed = false
        var currency = false
        var side: StatementSide? = null
        if (text.startsWith("(") && text.endsWith(")")) {
            negative = true
            signed = true
            text = text.substring(1, text.length - 1).trim()
        }
        // What can wrap the figure - a sign, a currency, a Dr or Cr - in any order: peeled off until nothing more comes off.
        while (text.isNotEmpty()) {
            val leading = text.first() in MINUS || text.first() == '+'
            if (leading || text.last() in MINUS) {
                if (signed) return null
                signed = true
                negative = text.first() != '+'
                text = (if (leading) text.drop(1) else text.dropLast(1)).trim()
                continue
            }
            val mark = currencyStart.find(text) ?: currencyEnd.find(text)
            if (mark != null) {
                if (currency) return null
                currency = true
                text = text.removeRange(mark.range).trim()
                continue
            }
            val direction = sideStart.find(text) ?: sideEnd.find(text) ?: break
            if (side != null) return null
            side = sideOf(direction.groupValues[1])
            text = text.removeRange(direction.range).trim()
        }
        val number = decimalPoint(text)
        if (!figure.matches(number)) return null
        val minor = parseMinorUnits(number, decimals) ?: return null
        return StatementAmount(minor, negative, side)
    }

    /** Whether [cell] says nothing: empty, or a dash or "NA" the bank puts where there is no amount. */
    fun isBlank(cell: String): Boolean {
        val text = cell.trim()
        return text.isEmpty() || text.all { it in MINUS || it == '.' || it == '_' || it == '*' } || text.uppercase() in NONE
    }

    /** The side a Dr / Cr marker ("Dr", "CR", "Debit", "D", "Withdrawal", "W", ...) names; null for anything else. */
    fun sideOf(marker: String): StatementSide? = when (marker.trim().trimEnd('.').uppercase()) {
        "DR", "D", "DEBIT", "DEBITED", "WITHDRAWAL", "W", "WDL", "DB" -> StatementSide.Debit
        "CR", "C", "CREDIT", "CREDITED", "DEPOSIT", "CD" -> StatementSide.Credit
        else -> null
    }

    /** [text] with its digits grouped by commas and its paise after a point: a decimal comma is turned into a point. */
    private fun decimalPoint(text: String): String {
        val comma = text.lastIndexOf(',')
        if (comma < 0 || comma < text.lastIndexOf('.')) return text
        val after = text.substring(comma + 1).trim()
        if (after.length !in 1..2 || !after.all(Char::isDigit)) return text
        val whole = text.substring(0, comma)
        // A dot here can only be a thousands separator. Keep grouping visible until it is checked.
        if ('.' in whole && ',' in whole) return text
        return whole.replace('.', ',') + "." + after
    }

    private val figure = Regex("""(?:\d+|\d{1,3}(?:[, ]\d{3})+|\d{1,2}(?:[, ]\d{2})+[, ]\d{3})?(?:\.\d+)?""")
    private val MINUS = charArrayOf('-', '−', '–')
    private val NONE = setOf("NA", "N/A", "NIL", "NULL")
    private val currencyStart = Regex("""(?i)^(?:rs\.?|inr|₹)\s*""")
    private val currencyEnd = Regex("""(?i)\s*(?:rs\.?|inr|₹)$""")
    private val sideStart = Regex("""(?i)^(dr|cr|debit|credit)(?![a-z])\.?\s*""")
    private val sideEnd = Regex("""(?i)\s*(?<![a-z])(dr|cr|debit|credit)\.?$""")
}
