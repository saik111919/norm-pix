package com.example.normpix.finance.share

import com.example.normpix.finance.domain.CurrencySpec
import com.example.normpix.finance.domain.MoneyFormatter
import com.example.normpix.finance.domain.TransactionType

/** Only what was redeemed for this payment. Points are counts, never rupees. */
data class RewardUsage(
    val cashback: Long? = null,
    val rewards: Long? = null,
    val points: Long? = null,
    /** PhonePe shows a single balance and doesn't say how much came from each source. */
    val cashbackOrGiftCard: Long? = null,
) {
    /** Total INR minor units redeemed across cashback, rewards, and combined gift-card balances. */
    val monetary: Long get() = (cashback ?: 0L) + (rewards ?: 0L) + (cashbackOrGiftCard ?: 0L)

    internal fun describe(money: MoneyFormatter): String = listOfNotNull(
        cashback?.let { "Cashback used ${money.format(it, trimZeroFraction = true)}" },
        cashbackOrGiftCard?.let { "Cashback/PhonePe Gift Card used ${money.format(it, trimZeroFraction = true)}" },
        rewards?.let { "Rewards used ${money.format(it, trimZeroFraction = true)}" },
        points?.let { "Reward points used ${if (money.hidden) MoneyFormatter.HIDDEN_DIGITS else it}" },
    ).joinToString(" · ")
}

/**
 * A payment can show a merchant total as its headline, even in words, and a different debit in the
 * payment breakdown. Read the funding rows independently of the app's choice of headline.
 */
internal class ReceiptFunding private constructor() {
    private val debits = linkedSetOf<Long>()
    private val totals = linkedSetOf<Long>()
    private val paid = linkedSetOf<Long>()
    private val used = linkedSetOf<Part>()
    private val unlabelled = linkedSetOf<Part>()
    private val printed = mutableSetOf<Long>()
    private var otherAdjustments = false
    private val paymentRows = mutableMapOf<Int, String>()
    private val benefitAmounts = mutableSetOf<Long>()
    private enum class Kind { Cashback, CashbackOrGiftCard, Rewards, Points }
    private data class Part(val kind: Kind, val value: Long)

    // PhonePe groups these under "Debited from". The same ₹ can be read as 7 on both rows.
    private enum class Source { Total, Gift, Account }
    private val sources = mutableMapOf<Source, MutableList<SettledAmount>>()
    private var otherSourceSeen = false

    /** A reward in a column of its own must not become a second payment, an account, or a payer's message. */
    fun paymentText(text: String): String = if (paymentRows.isEmpty()) text else
        text.lines().mapIndexed { index, row -> paymentRows[index] ?: row }.joinToString("\n")

    fun paymentHeadline(headline: String?): String? =
        headline?.takeUnless { SharedTransactionParser.headlineAmount(it, 2) in benefitAmounts }

    fun paymentLayout(receipt: ReceiptLayout): ReceiptLayout = ReceiptLayout(
        receipt.rows.filterIndexed { i, _ -> paymentRows[i] != "" }, paymentHeadline(receipt.headline), receipt.name, receipt.placed,
    )

    fun applyTo(draft: ParsedTransactionDraft): ParsedTransactionDraft {
        if (draft.type == TransactionType.Income || draft.foreignCurrency != null || draft.selfTransfer != null ||
            draft.status == SharedStatus.Requested || draft.status == SharedStatus.Failed || draft.status == SharedStatus.Pending
        ) return draft

        val charges = debits.ifEmpty { paid }
        val bank = charges.singleOrNull()
        val gross = totals.singleOrNull()
        val figures = (draft.ambiguousAmounts + listOfNotNull(draft.amount, gross)).distinct()
        // "Cashback ₹5" alone might be an offer. It counts only if the other two figures prove the split.
        val parts = used.toMutableSet()
        if (bank != null) {
            val possible = parts + unlabelled
            val combined = bank + possible.sumOf { it.value }
            if (possible.none { it.kind == Kind.Points } && (combined in figures || combined in printed)) parts += possible
        }
        if (parts.isEmpty()) {
            if (Source.Gift in sources) return draft.copy(amount = bank?.takeIf { it > 0 }, ambiguousAmounts = emptyList())
            return draft
        }
        val byKind = parts.groupBy { it.kind }
        // Repeated rows are common. Two different figures for the same benefit are not safe to add up.
        if (byKind.values.any { it.size > 1 }) return draft.copy(amount = bank?.takeIf { it > 0 }, ambiguousAmounts = emptyList())
        fun value(kind: Kind) = byKind[kind]?.single()?.value
        val usage = RewardUsage(value(Kind.Cashback), value(Kind.Rewards), value(Kind.Points), value(Kind.CashbackOrGiftCard))
        val monetary = usage.monetary
        val amount = when {
            charges.size > 1 -> null
            bank != null -> bank
            otherAdjustments || usage.cashbackOrGiftCard != null -> null
            // Only subtract from an explicitly gross total. "You paid" can already be net.
            gross != null && usage.points == null && figures.all { it == gross || it == gross - monetary || it in benefitAmounts } -> gross - monetary
            gross != null || totals.size > 1 -> null
            figures.size == 2 && usage.points == null && figures.max() - figures.min() == monetary -> figures.min()
            else -> draft.amount
        }
        return draft.copy(
            amount = amount?.takeIf { it > 0 },
            ambiguousAmounts = when {
                charges.size > 1 -> charges.filter { it > 0 }
                amount == null && gross == null -> draft.ambiguousAmounts
                else -> emptyList()
            },
            type = TransactionType.Expense,
            kind = SharedKind.Payment,
            rewardUsage = usage,
        )
    }

    /** A labelled source and its amount, never the bill amount, the fee rows or the UPI reference. */
    private fun readSource(source: Source, figure: String): Boolean {
        val reading = sourceAmount(figure) ?: SettledAmount(null)
        sources.getOrPut(source) { mutableListOf() }.add(reading)
        if (source == Source.Gift) benefitAmounts += reading.options()
        return source == Source.Gift
    }

    private fun SettledAmount.options() = amount?.let { listOf(it) } ?: ambiguous

    private fun resolveSources() {
        val giftRows = sources[Source.Gift] ?: return
        val accountRows = sources[Source.Account].orEmpty()
        val gifts = giftRows.flatMap { it.options() }.distinct()
        val accounts = accountRows.flatMap { it.options() }.distinct()
        val total = sources[Source.Total]?.singleOrNull()
        val onlyTwo = giftRows.size == 1 && accountRows.size == 1 && !otherSourceSeen &&
            debits.isEmpty() && used.isEmpty() && unlabelled.isEmpty()
        // A dropped ₹ can leave even the total ambiguous ("726.21" or "26.21").
        // At most two readings per figure. Accept only a unique matching pair.
        val split = if (onlyTwo && total != null) {
            val totals = total.options()
            accounts.flatMap { debit ->
                gifts.filter { debit + it in totals }.map { debit to it }
            }.singleOrNull()
        } else null
        if (split == null) debits += accounts else debits += split.first
        // OCR sometimes loses the small figure beside the balance. The final total already
        // includes fees. Never use the base bill amount or an uncertain total for this.
        val charge = accounts.singleOrNull()
        val credit = when {
            split != null -> split.second
            onlyTwo && gifts.isEmpty() && charge != null && total?.amount != null -> total.amount - charge
            else -> gifts.singleOrNull()
        }
        if (credit != null && credit > 0) used += Part(Kind.CashbackOrGiftCard, credit)
    }

    /** True for a standalone reward row, including an offer or a reward earned for later. */
    private fun readClause(line: String): Boolean {
        // An unmarked number is money only with a specific cash label, never a count of points.
        bareCashback.matchEntire(line)?.let { match ->
            SharedTransactionParser.toMinor(match.groupValues[1], 2)?.let { used += Part(Kind.Cashback, it) }
            return true
        }
        val amounts = money.findAll(line).toList()
        if (amounts.isNotEmpty() && adjustment.containsMatchIn(line)) otherAdjustments = true
        var rewardRow = false
        for ((index, match) in amounts.withIndex()) {
            val digits = match.groups[1]?.value ?: match.groupValues[2]
            val value = SharedTransactionParser.toMinor(digits, 2) ?: if (zero.matches(digits)) 0L else continue
            val before = line.substring(amounts.getOrNull(index - 1)?.range?.last?.plus(1) ?: 0, match.range.first).trim()
            val after = line.substring(match.range.last + 1, amounts.getOrNull(index + 1)?.range?.first ?: line.length).trim()
            val label = rewardBefore.find(before)
            // In "Total ₹100 Cashback used ₹5" the label goes with the following figure.
            val benefit = label ?: rewardAfter.find(after)?.takeUnless {
                index < amounts.lastIndex && rewardBefore.matches(after)
            }
            if (benefit != null) {
                benefitAmounts += value
                rewardRow = amounts.size == 1
                if (value == 0L || promo.containsMatchIn(before) || promo.containsMatchIn(after)) continue
                val kind = if (benefit.groupValues[1].startsWith("cash", ignoreCase = true)) Kind.Cashback else Kind.Rewards
                val lead = if (label == null) before else before.take(label.range.first).trimEnd()
                val explicit = redeemed.containsMatchIn(benefit.value) || usedBefore.containsMatchIn(lead) ||
                    usedAfter.containsMatchIn(after) || viaReward.containsMatchIn(after)
                val part = Part(kind, value)
                if (explicit) used += part else if (!excluded.containsMatchIn(before)) unlabelled += part
            } else if (!excluded.containsMatchIn(before) && !adjustment.containsMatchIn(before) &&
                !otherSource.containsMatchIn(after)
            ) {
                when {
                    before.isEmpty() && after.isEmpty() -> printed += value
                    totalBefore.containsMatchIn(before) || included.containsMatchIn(after) -> totals += value
                    debitBefore.containsMatchIn(before) || debitAfter.containsMatchIn(after) -> debits += value
                    paidBefore.containsMatchIn(before) -> paid += value
                }
            }
        }
        if (amounts.isNotEmpty()) return rewardRow
        if (reward.containsMatchIn(line)) {
            val count = (points.find(line) ?: pointsBelow.find(line))?.groupValues?.get(1)?.replace(",", "")?.toLongOrNull()
            if (count != null && count > 0 && !promo.containsMatchIn(line) && redeemed.containsMatchIn(line)) {
                used += Part(Kind.Points, count)
            }
            return count != null || (promo.containsMatchIn(line) && !payment.containsMatchIn(line))
        }
        // Some bank alerts say "debited by 250.00" without a rupee sign.
        if (!adjustment.containsMatchIn(line) && !excluded.containsMatchIn(line)) {
            for (match in SharedTransactionParser.verbAmount.findAll(line)) {
                if (!match.value.startsWith("debited", ignoreCase = true)) continue
                val digits = match.groupValues[1]
                debits += SharedTransactionParser.toMinor(digits, 2) ?: if (zero.matches(digits)) 0L else continue
            }
        }
        return false
    }

    companion object {
        private const val BENEFIT = """(cash[ -]?back|rewards?(?:\s+points?)?|points?|coins?)"""
        private const val USED = """(?:used|redeemed|applied|utili[sz]ed|spent|deducted|adjusted)"""
        private val reward = Regex("""(?i)\b$BENEFIT\b""")
        private const val NUMBER = """((?>\d[\d,]*(?:\.\d+)?))"""
        private val money = Regex(
            """(?i)(?<![\p{L}\d])(?:₹|rs\.?|inr|रु\.?)\s*[-:]?\s*$NUMBER(?![.,]\d|\s*%|\p{L})|""" +
                """(?<![\p{L}\d.,/])$NUMBER\s*(?:rupees?|inr|rs\.?)(?!\p{L}|\s*\d)""",
        )
        private val zero = Regex("""0+(?:\.0{1,2})?""")
        private val zeroCharge = Regex("""(?i)(?:₹|rs\.?|inr)?\s*0+(?:\.0{1,2})?""")
        private val debitHeading = Regex("""(?i)^(?:debited|paid)\s+from\s*:?$""")
        private val totalLabel = Regex("""(?i)^total\s+amount\b""")
        private val giftLabel = Regex("""(?i)\bcash[ -]?back\s*/?\s*phone\s*pe\s+gift[ -]?card\b""")
        private val accountLabel = Regex("""(?i)(?<!\d)\d{0,8}[x*•]{2,}\d{2,8}(?!\d)""")
        private val rewardBefore = Regex(
            """(?i)\b$BENEFIT\b(?:\s+(?:balance|amount))?(?:\s+(?:$USED|earned|won|credited|available|refunded|reversed))?(?:\s+(?:of|worth))?[\s:()=-]*$""",
        )
        private val bareCashback = Regex("""(?i)cash[ -]?back\s+$USED[\s:=-]+(\d{1,6}(?:\.\d{1,2})?)""")
        private const val OTHER_SOURCE = """(?:voucher|gift[ -]?card|wallet)"""
        private val adjustment = Regex("""(?i)\b(?:fees?|charges?|surcharge|gst|tax|discount|coupon|$OTHER_SOURCE)\b""")
        private val otherSource = Regex("""(?i)^(?:(?:paid\s+)?(?:from|via|using|with)\s+)?(?:\w+\s+)?$OTHER_SOURCE\b""")
        private val rewardAfter = Regex("""(?i)^(?:(?:of|in|from|via|using|with)\s+)?$BENEFIT\b(?:\s+$USED)?""")
        private val redeemed = Regex("""(?i)\b$USED\b""")
        private val usedBefore = Regex("""(?i)\b(?:$USED|paid\s+(?:via|using|with|from)|using|with|including|includes?)\s*(?:your\s*)?$""")
        private val usedAfter = Regex("""(?i)^(?:was\s+)?$USED\b""")
        private val viaReward = Regex("""(?i)^(?:via|using|with|from)\s+$BENEFIT\b""")
        private val points = Regex("""(?i)(?<![\d.,])(\d[\d,]{0,8})\s*(?:reward\s+)?(?:points?|coins?)\b""")
        private val pointsBelow = Regex("""(?i)\b(?:points?|coins?)\s+$USED[\s:=-]+(\d[\d,]{0,8})$""")
        private val promo = Regex(
            """(?i)\b(?:earn(?:ed)?|win|won|get|got|received|credited|available|offer|upto|up\s+to|expired?|pending|will|can|not|next|unlock|failed|reversed|refunded)\b|%""",
        )
        private val excluded = Regex("""(?i)\b(?:balance|bal|limit|due|outstanding|fees?|charges?|tax|offer|discount|saved)\b""")
        private val payment = Regex("""(?i)\b(?:paid|debited|payment|sent|received|transfer)\b""")
        private val debitBefore = Regex(
            """(?i)\b(?:debited|deducted|charged|paid\s+(?:from|via|using|with)|bank|a/?c|account|card|upi|net\s+(?:paid|amount))\b""" +
                """(?:\s+[\w*•.-]{1,18}){0,5}[\s:()=-]*$|[x*•]{2,}\d{3,6}[\s:()=-]*$""",
        )
        private val paidBefore = Regex("""(?i)\b(?:you\s+paid|paid\s+by\s+you|total\s+paid|amount\s+paid|paid\s+amount)[\s:=-]*$""")
        private val debitAfter = Regex("""(?i)^(?:(?:was|is|paid)\s+)?(?:debited|deducted|charged|from|via\s+upi|using\s+upi)\b""")
        private val totalBefore = Regex(
            """(?i)\b(?:total(?:\s+(?:amount|payment))?|(?:order|bill|gross)\s+amount)[\s:=-]*$""",
        )
        private val included = Regex("""(?i)\b(?:including|includes?|inclusive of)\s*$""")
        private val separator = Regex("""[;|!]|\?(?!\d)|,\s+|(?<![Rr][Ss])\.\s+""")

        private class Clause(val row: Int, val text: String)

        private fun sourceAmount(figure: String): SettledAmount? =
            amountSighting(figure)?.let { settle(listOf(it), 2, rupeePrinted = true) }
                ?: if (zeroCharge.matches(figure)) SettledAmount(0) else null

        private fun sourceLabel(text: String, underDebit: Boolean): Pair<Source, String>? {
            fun after(label: MatchResult) = text.substring(label.range.last + 1).trimStart(' ', ':')
            totalLabel.find(text)?.let { return Source.Total to after(it) }
            if (!underDebit) return null
            giftLabel.find(text)?.let { return if (promo.containsMatchIn(text)) null else Source.Gift to after(it) }
            accountLabel.find(text)?.let { return Source.Account to after(it) }
            return null
        }

        private fun isLabel(text: String): Boolean = !money.containsMatchIn(text) &&
            (reward.containsMatchIn(text) || adjustment.containsMatchIn(text) || debitBefore.containsMatchIn(text) ||
                totalBefore.containsMatchIn(text) || paidBefore.containsMatchIn(text))

        fun read(text: String, ledger: CurrencySpec): ReceiptFunding? {
            if (ledger.code != "INR" || !reward.containsMatchIn(text)) return null
            val funding = ReceiptFunding()
            val end = SharedTransactionParser.footerStart(text, after = 0)
            val rows = SharedTransactionParser.normalize(text.substring(0, end)).lines()
            // Split punctuation first: a value on the next line may share it with another field.
            val clauses = rows.flatMapIndexed { index, row ->
                separator.split(row).filter { it.isNotBlank() }.map { Clause(index, it.trim()) }
            }
            val kept = mutableListOf<Clause>()
            val combinedBalance = giftLabel.containsMatchIn(text)
            var index = 0
            var sourcesUntil = 0
            while (index < clauses.size) {
                val first = clauses[index++]
                // Two sources, each with its value beside it or underneath.
                if (combinedBalance && debitHeading.matches(first.text)) sourcesUntil = index + 4
                val next = clauses.getOrNull(index)
                val source = if (combinedBalance) sourceLabel(first.text, index <= sourcesUntil) else null
                val paired = next != null && if (source != null) {
                    source.second.isEmpty() && sourceAmount(next.text) != null
                } else money.matches(next.text.removePrefix("-")) && isLabel(first.text)
                val below = if (paired) clauses[index++].text else null
                val rewardRow = if (source != null) {
                    funding.readSource(source.first, below ?: source.second)
                } else {
                    if (index <= sourcesUntil && adjustment.containsMatchIn(first.text)) funding.otherSourceSeen = true
                    funding.readClause(if (below == null) first.text else first.text + " " + below)
                }
                if (rewardRow) {
                    funding.paymentRows[first.row] = ""
                    if (paired) funding.paymentRows[next.row] = ""
                } else {
                    kept += first
                    if (paired) kept += next
                }
            }
            // Retain other clauses on a mixed line, especially the payment status, payee and reference.
            for ((row, parts) in kept.filter { it.row in funding.paymentRows }.groupBy { it.row }) {
                funding.paymentRows[row] = parts.joinToString("; ") { it.text }
            }
            funding.resolveSources()
            return funding
        }
    }
}
