package com.example.normpix.finance.share

import com.example.normpix.finance.data.FinanceRepository
import com.example.normpix.finance.domain.Account
import com.example.normpix.finance.domain.EMI_NOTE_PREFIX
import com.example.normpix.finance.domain.FinanceTransaction
import com.example.normpix.finance.domain.MoneyFormatter
import com.example.normpix.finance.domain.RecurrenceFrequency
import com.example.normpix.finance.domain.RecurringRule
import com.example.normpix.finance.domain.TransactionType
import com.example.normpix.finance.domain.shortDate
import com.example.normpix.finance.domain.timeLabel
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Pure rules for matching a shared receipt or message to an already-recorded transaction —
 * including an auto-recorded recurring bill whose timestamp is midnight or whose amount shifted
 * slightly (e.g. cashback or convenience fee) — and for merging the receipt safely onto it.
 */
object ExistingEntryMatch {
    /** How many calendar days either side a non-daily recurring bill can be paid and still match. */
    const val RECURRING_MATCH_DAYS = 3L

    private val separatorNoise = Regex("""[^\p{L}\p{N}]+""")
    private val multiSpace = Regex("""\s+""")
    private val noteReference = Regex("""\bRef\s+([A-Za-z0-9]{6,35})\b""", RegexOption.IGNORE_CASE)

    /** Generic words that must never match two unrelated payees on their own. */
    private val genericPayeeWords = setOf(
        "bill", "bills", "payment", "payments", "pay", "paid", "transfer", "upi",
        "card", "bank", "from", "to", "india", "ltd", "limited", "private", "pvt",
    )

    /** The reference an entry carries in its note ("Ref 428312345678"), or null. */
    fun referenceIn(note: String?): String? = note?.let { noteReference.find(it)?.groupValues?.get(1) }

    /**
     * Looks for an existing ledger entry that matches a shared payment: first via [FinanceRepository.possibleDuplicates]
     * (exact reference, or same type + amount + payee within ±3 h / same day), then via nearby auto-recorded recurring
     * entries (same day for daily rules, ±[RECURRING_MATCH_DAYS] days otherwise, also matching gross total before rewards
     * or a variable recurring biller).
     */
    suspend fun findMatch(
        repository: FinanceRepository,
        type: TransactionType?,
        amount: Long?,
        grossAmount: Long?,
        occurredAt: LocalDateTime,
        payee: String?,
        reference: String?,
        categoryId: Long?,
        toAccountId: Long?,
        timeKnown: Boolean,
        allowRecurringWindow: Boolean = true,
    ): FoundExistingMatch? {
        val duplicates = repository.possibleDuplicates(
            type = type,
            amount = amount,
            occurredAt = occurredAt,
            payee = payee,
            reference = reference,
            limit = 3,
            timeKnown = timeKnown,
        )
        if (duplicates.isNotEmpty()) {
            val ref = reference?.trim()?.takeIf { it.isNotEmpty() }
            val first = duplicates.first()
            val exactRefHit = ref != null && referenceIn(first.note).equals(ref, ignoreCase = true)
            // Keep an exact reference match first; otherwise prefer an entry that still has no receipt attached.
            val best = if (exactRefHit) first else (duplicates.firstOrNull { it.picture == null } ?: first)
            return FoundExistingMatch(best, fromRecurringWindow = false)
        }
        if (!allowRecurringWindow || type == null || (amount == null && grossAmount == null)) return null
        val (candidates, rules) = repository.recurringTransactionsAround(type, occurredAt, RECURRING_MATCH_DAYS)
        val recurring = pickRecurringMatch(
            candidates = candidates,
            rulesById = rules,
            type = type,
            amount = amount,
            grossAmount = grossAmount,
            occurredAt = occurredAt,
            payee = payee,
            reference = reference,
            categoryId = categoryId,
            toAccountId = toAccountId,
        ) ?: return null
        return FoundExistingMatch(recurring, fromRecurringWindow = true)
    }

    /**
     * Whether two payee names likely refer to the same merchant or biller:
     * exact normalized match ("BSNL Broadband" vs "bsnl broadband"), or one appears as whole
     * words inside the other ("BSNL Broadband" inside "BSNL Broadband/Landline", "Airtel"
     * inside "Airtel Postpaid"), excluding short (< 3 chars) or generic words.
     */
    fun payeesMatch(a: String?, b: String?): Boolean {
        val left = normalizePayee(a) ?: return false
        val right = normalizePayee(b) ?: return false
        if (left == right) return true
        val (shorter, longer) = if (left.length <= right.length) left to right else right to left
        if (shorter.length < 3 || shorter in genericPayeeWords) return false
        val shortWords = shorter.split(' ')
        val longWords = longer.split(' ')
        if (shortWords.all { it in genericPayeeWords }) return false
        if (shortWords.size > longWords.size) return false
        for (start in 0..(longWords.size - shortWords.size)) {
            var allEqual = true
            for (i in shortWords.indices) {
                if (longWords[start + i] != shortWords[i]) {
                    allEqual = false
                    break
                }
            }
            if (allEqual) return true
        }
        return false
    }

    private fun normalizePayee(value: String?): String? = value
        ?.lowercase()
        ?.replace(separatorNoise, " ")
        ?.replace(multiSpace, " ")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

    /**
     * Picks the single best matching auto-recorded recurring transaction from [candidates]
     * (all having `recurringId != null` and matching [type]), or null when none fits safely.
     */
    fun pickRecurringMatch(
        candidates: List<FinanceTransaction>,
        rulesById: Map<Long, RecurringRule>,
        type: TransactionType,
        amount: Long?,
        grossAmount: Long?,
        occurredAt: LocalDateTime,
        payee: String?,
        reference: String?,
        categoryId: Long?,
        toAccountId: Long?,
    ): FinanceTransaction? {
        if (amount == null && grossAmount == null) return null
        val targetDate = occurredAt.toLocalDate()
        val ref = reference?.trim()?.takeIf { it.isNotEmpty() }
        val hasIncomingPayee = !payee.isNullOrBlank()

        data class Scored(
            val tx: FinanceTransaction,
            val noPicture: Boolean,
            val exactAmount: Boolean,
            val dayGap: Long,
            val payeeMatched: Boolean,
        )

        val scored = candidates.mapNotNull { candidate ->
            if (candidate.recurringId == null || candidate.type != type) return@mapNotNull null
            val dayGap = abs(ChronoUnit.DAYS.between(candidate.occurredAt.toLocalDate(), targetDate))
            val rule = rulesById[candidate.recurringId]
            val maxDays = if (rule != null && rule.frequency == RecurrenceFrequency.Daily && rule.interval == 1) 0L else RECURRING_MATCH_DAYS
            if (dayGap > maxDays) return@mapNotNull null

            // A different reference on the existing entry proves it is another payment.
            val existingRef = referenceIn(candidate.note)
            if (ref != null && existingRef != null && !existingRef.equals(ref, ignoreCase = true)) return@mapNotNull null

            val exactAmount = (amount != null && candidate.amount == amount) ||
                (grossAmount != null && candidate.amount == grossAmount)

            val hasCandidatePayee = !candidate.payee.isNullOrBlank()
            val payeeMatched = hasCandidatePayee && hasIncomingPayee && payeesMatch(candidate.payee, payee)

            val fits = when (type) {
                TransactionType.Transfer -> {
                    exactAmount && (toAccountId == null || candidate.toAccountId == null || candidate.toAccountId == toAccountId)
                }
                TransactionType.Expense, TransactionType.Income -> {
                    if (exactAmount) {
                        when {
                            hasCandidatePayee && hasIncomingPayee -> payeeMatched
                            // One side has no payee (e.g. recurring rule filed by category only):
                            // require same day or matching category.
                            else -> dayGap == 0L || (categoryId != null && candidate.categoryId == categoryId)
                        }
                    } else {
                        // Variable bill or cashback without a printed gross total:
                        // only match an untouched recurring entry with matching non-blank payees and reasonable amount proximity.
                        // Never touch a split loan EMI pair ("EMI ... - principal/interest").
                        candidate.picture == null &&
                            existingRef == null &&
                            !candidate.note.orEmpty().startsWith(EMI_NOTE_PREFIX) &&
                            payeeMatched &&
                            amount != null &&
                            amountsCloseEnough(candidate.amount, amount)
                    }
                }
            }
            if (!fits) return@mapNotNull null
            Scored(
                tx = candidate,
                noPicture = candidate.picture == null,
                exactAmount = exactAmount,
                dayGap = dayGap,
                payeeMatched = payeeMatched,
            )
        }

        return scored.sortedWith(
            compareByDescending<Scored> { it.noPicture }
                .thenByDescending { it.exactAmount }
                .thenBy { it.dayGap }
                .thenByDescending { it.payeeMatched }
                .thenByDescending { it.tx.occurredAt }
                .thenByDescending { it.tx.id ?: 0L },
        ).firstOrNull()?.tx
    }

    /** Within 50% of the larger figure (both > 0): handles cashback discounts, fees, and tariff changes without absurd mismatches. */
    private fun amountsCloseEnough(a: Long, b: Long): Boolean {
        if (a <= 0L || b <= 0L) return false
        val larger = maxOf(a, b)
        return abs(a - b) * 2L <= larger
    }

    /**
     * Merges [incomingNote] into [existingNote] without dropping user text or repeating segments
     * or references already present.
     */
    fun mergeNotes(existingNote: String?, incomingNote: String?): String? {
        val existingParts = splitNoteParts(existingNote)
        val incomingParts = splitNoteParts(incomingNote)
        if (existingParts.isEmpty()) return incomingParts.joinToString(" · ").ifEmpty { null }
        if (incomingParts.isEmpty()) return existingParts.joinToString(" · ").ifEmpty { null }

        val existingRef = referenceIn(existingNote)
        val seen = existingParts.mapTo(HashSet()) { it.lowercase() }
        val merged = existingParts.toMutableList()
        for (part in incomingParts) {
            val lower = part.lowercase()
            if (lower in seen) continue
            val partRef = referenceIn(part)
            if (partRef != null && existingRef != null && partRef.equals(existingRef, ignoreCase = true)) continue
            merged += part
            seen += lower
        }
        return merged.joinToString(" · ").ifEmpty { null }
    }

    private fun splitNoteParts(note: String?): List<String> = note
        ?.split(" · ")
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        .orEmpty()

    /**
     * Builds the safe update plan for attaching a shared receipt (and/or its details) onto [existing].
     *
     * Rules:
     * - Preserves `id`, `type`, `categoryId`, `personId`, `tagIds`, `recurringId`, `createdAt`, and non-blank `payee`.
     * - For a split payment (`splitGroup != null`), only attaches/replaces the picture and never touches amounts or fields.
     * - For a financed EMI purchase (`financedByAccountId != null`), locks amount, account, payee, and timestamp so receipt
     *   sharing can only attach/replace the receipt picture and merge note details without corrupting the EMI plan.
     * - Updates `amount` only when the share read a positive debit that differs (e.g. cashback lowered the debit).
     * - Updates `accountId` / `toAccountId` only when the share matched a visible active account (not a child sub-loan) that differs.
     * - Updates `occurredAt` for recurring entries when the receipt gave a real payment date/time.
     * - Merges missing reference/cashback segments into `note`.
     */
    fun planUpdate(
        existing: FinanceTransaction,
        prefill: SharedTransactionPrefill,
        hasPicture: Boolean,
        activeAccounts: List<Account>,
        money: MoneyFormatter,
        now: LocalDateTime,
        is24Hour: Boolean = false,
    ): ExistingEntryPlan {
        val isSplit = existing.splitGroup != null
        val isFinanced = existing.financedByAccountId != null
        val replacesPicture = hasPicture && existing.picture != null

        if (isSplit) {
            return ExistingEntryPlan(
                existing = existing,
                updated = existing,
                hasPicture = hasPicture,
                replacesPicture = replacesPicture,
                isSplit = true,
                changes = emptyList(),
                needsReview = replacesPicture,
            )
        }

        val isTransfer = existing.type == TransactionType.Transfer
        val activeById = activeAccounts.filter { !it.isSubLoan }.associateBy { it.id }

        val newAmount = if (isFinanced) {
            existing.amount
        } else {
            prefill.amount?.takeIf { it > 0 && it != existing.amount } ?: existing.amount
        }
        val amountChanged = newAmount != existing.amount

        val newAccountId = if (isFinanced) {
            existing.accountId
        } else {
            prefill.accountId
                ?.takeIf { it != existing.accountId && it in activeById && (!isTransfer || it != existing.toAccountId) }
                ?: existing.accountId
        }
        val accountChanged = newAccountId != existing.accountId

        val newToAccountId = if (isTransfer && !isFinanced) {
            prefill.toAccountId
                ?.takeIf { it != existing.toAccountId && it in activeById && it != newAccountId }
                ?: existing.toAccountId
        } else {
            existing.toAccountId
        }
        val toAccountChanged = newToAccountId != existing.toAccountId

        val newPayee = if (!isFinanced && !isTransfer && existing.payee.isNullOrBlank() && !prefill.payee.isNullOrBlank()) {
            prefill.payee
        } else {
            existing.payee
        }
        val payeeAdded = newPayee != existing.payee

        val newNote = mergeNotes(existing.note, prefill.note)
        val noteChanged = newNote != existing.note

        val newOccurredAt = if (isFinanced) existing.occurredAt else mergedTimestamp(existing, prefill)
        val timeChanged = newOccurredAt != existing.occurredAt

        val changes = buildList {
            if (amountChanged) add("Amount: ${money.format(existing.amount)} → ${money.format(newAmount)}")
            if (accountChanged) {
                val fromName = activeById[existing.accountId]?.name
                val toName = activeById[newAccountId]?.name
                if (fromName != null && toName != null) {
                    add("${if (isTransfer) "From" else "Account"}: $fromName → $toName")
                } else if (toName != null) {
                    add("${if (isTransfer) "From" else "Account"}: $toName")
                }
            }
            if (toAccountChanged) {
                activeById[newToAccountId]?.name?.let { add("To: $it") }
            }
            if (payeeAdded && newPayee != null) add("Payee: $newPayee")
            if (noteChanged) {
                val added = addedNoteParts(existing.note, prefill.note).joinToString(" · ")
                val label = if (existing.note.isNullOrBlank()) "Adds note" else "Appends to note"
                add(if (added.isNotEmpty() && added.length <= 64) "$label: $added" else "$label from receipt")
            }
            if (timeChanged) {
                val dateDiffers = newOccurredAt.toLocalDate() != existing.occurredAt.toLocalDate()
                if (dateDiffers) {
                    add("Date: ${shortDate(newOccurredAt, now)} at ${timeLabel(newOccurredAt, is24Hour)}")
                } else {
                    add("Time: ${timeLabel(newOccurredAt, is24Hour)}")
                }
            }
        }

        val updated = existing.copy(
            amount = newAmount,
            accountId = newAccountId,
            toAccountId = newToAccountId,
            payee = newPayee,
            note = newNote,
            occurredAt = newOccurredAt,
        )

        val needsReview = amountChanged || accountChanged || toAccountChanged || replacesPicture
        return ExistingEntryPlan(
            existing = existing,
            updated = updated,
            hasPicture = hasPicture,
            replacesPicture = replacesPicture,
            isSplit = false,
            changes = changes,
            needsReview = needsReview,
        )
    }

    private fun addedNoteParts(existingNote: String?, incomingNote: String?): List<String> {
        val existingParts = splitNoteParts(existingNote)
        val incomingParts = splitNoteParts(incomingNote)
        if (existingParts.isEmpty()) return incomingParts
        val existingRef = referenceIn(existingNote)
        val seen = existingParts.mapTo(HashSet()) { it.lowercase() }
        return incomingParts.filter { part ->
            val lower = part.lowercase()
            val partRef = referenceIn(part)
            lower !in seen && (partRef == null || existingRef == null || !partRef.equals(existingRef, ignoreCase = true))
        }
    }

    private fun mergedTimestamp(existing: FinanceTransaction, prefill: SharedTransactionPrefill): LocalDateTime {
        if (existing.recurringId == null) return existing.occurredAt
        val incoming = prefill.occurredAt ?: return existing.occurredAt
        if (prefill.dateNeedsChoice) return existing.occurredAt
        return if (prefill.timeRead) {
            incoming
        } else if (incoming.toLocalDate() != existing.occurredAt.toLocalDate()) {
            LocalDateTime.of(incoming.toLocalDate(), existing.occurredAt.toLocalTime())
        } else {
            existing.occurredAt
        }
    }
}

/** Result of matching a shared payment against already-recorded entries. */
data class FoundExistingMatch(
    val transaction: FinanceTransaction,
    /** True when matched through the recurring-payment window rather than strict duplicate detection. */
    val fromRecurringWindow: Boolean,
)

/**
 * What attaching a shared receipt or message to an already-recorded transaction [existing] does,
 * and whether it can finish in one tap ([canQuickAttach]) or should open for review first.
 */
data class ExistingEntryPlan(
    val existing: FinanceTransaction,
    val updated: FinanceTransaction,
    val hasPicture: Boolean,
    val replacesPicture: Boolean,
    val isSplit: Boolean,
    val changes: List<String>,
    val needsReview: Boolean,
) {
    /** True when there is a receipt to attach or at least one field update to apply. */
    val hasAction: Boolean get() = hasPicture || (!isSplit && changes.isNotEmpty())

    /**
     * Safe for one-tap attach (with Undo): brings a receipt picture, [existing] has none yet,
     * and no amount or account is being changed.
     */
    val canQuickAttach: Boolean get() = hasPicture && !replacesPicture && !needsReview
}
