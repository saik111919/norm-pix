package com.example.normpix.finance.share

/**
 * An amount written out in words, as Indian receipts print it under the figure - "Rupees Seventy Four Only", "One Lakh
 * Twenty Five Thousand Rupees and Fifty Paise" - read as a number. It is the receipt's own second copy of its amount, in
 * a different shape from the digits, so it is a good check on them: a ₹ the recognizer read as a 7 ("774") is still
 * "Seventy Four" in words.
 *
 * Indian English: hundred, thousand, lakh (or lac) and crore, with an "and" wherever people put one. A line counts only
 * when every word on it is a number word, a currency word ("Rupees", "Rs", "Paise", "Only") or "and", with at least one
 * number word and a currency word among them; anything else is not an amount in words, whatever else it says. Words
 * the recognizer misspelled by a letter ("Sevnty", "Thousnad") or ran together ("SeventyFour") are put right first, but
 * only to a word that is the one nearest to them.
 */
internal object AmountWords {
    private val units = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen",
        "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
    )
    private val tens = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")

    /** Every number word below a hundred, by its value. */
    private val numbers: Map<String, Int> = buildMap {
        units.forEachIndexed { value, word -> put(word, value) }
        tens.forEachIndexed { index, word -> put(word, 20 + 10 * index) }
        put("fourty", 40)
    }

    /** What multiplies the number before it: "hundred" within a thousand, the others for what came before them. */
    private val scales: Map<String, Long> = mapOf(
        "hundred" to 100L, "thousand" to 1_000L, "lakh" to 100_000L, "lakhs" to 100_000L, "lac" to 100_000L, "lacs" to 100_000L,
        "crore" to 10_000_000L, "crores" to 10_000_000L, "million" to 1_000_000L,
    )
    private val rupeeWords = setOf("rupees", "rupee", "rs", "inr")
    private val paiseWords = setOf("paise", "paisa", "ps")
    private val glue = setOf("and", "only")

    private val vocabulary: Set<String> = numbers.keys + scales.keys + rupeeWords + paiseWords + glue
    private val longestWord = vocabulary.maxOf { it.length }

    /** The words a fuzzy match may land on: not the short ones, which sit one letter from half the language. */
    private val fuzzyTargets: List<String> = (numbers.keys + scales.keys + setOf("rupees", "rupee", "paise", "paisa")).filter { it.length >= 4 }

    /** Never more than this many lines are put together for one amount: a long amount wraps to a second or third line. */
    private const val MAX_LINES = 3

    private const val MAX_RUPEES = 99_99_99_99_999L

    private val notLetters = Regex("""[^a-z]+""")

    /**
     * The amount [lines] spell out, in minor units of a currency with [decimals] decimals, or null when no line does. The first
     * line - or first run of up to three lines, for an amount that wraps - that is an amount in words and nothing else.
     */
    fun find(lines: List<String>, decimals: Int = 2): Long? {
        var start = 0
        while (start < lines.size) {
            val first = words(lines[start])
            if (first == null) {
                start++
                continue
            }
            // The run of lines that are all words from here, then the longest of it that reads as an amount: "Rupees One Lakh
            // Twenty Five Thousand" is an amount on its own, but not the whole of it when "Five Hundred Only" follows.
            val tokens = first.toMutableList()
            var amount = parse(tokens, decimals)
            for (next in start + 1 until minOf(lines.size, start + MAX_LINES)) {
                tokens += words(lines[next]) ?: break
                parse(tokens, decimals)?.let { amount = it }
            }
            if (amount != null) return amount
            start++
        }
        return null
    }

    /** [text] as an amount in words, in minor units, or null when it is not one. */
    fun parse(text: String, decimals: Int = 2): Long? = words(text)?.let { parse(it, decimals) }

    private fun parse(tokens: List<String>, decimals: Int): Long? {
        if (tokens.none { it in numbers || it in scales }) return null
        if (tokens.none { it in rupeeWords || it in paiseWords || it == "only" }) return null

        val paiseAt = tokens.indexOfLast { it in paiseWords }
        var rupeeTokens = tokens
        var paise = 0L
        if (paiseAt >= 0) {
            // The paise are the number just before the word: back to the "and" or the rupees that part it from the rupees.
            var from = paiseAt
            while (from > 0 && tokens[from - 1] !in rupeeWords && tokens[from - 1] != "and") from--
            paise = number(tokens.subList(from, paiseAt)) ?: return null
            if (paise !in 0..99) return null
            rupeeTokens = tokens.subList(0, from)
        }
        val rupees = if (rupeeTokens.any { it in numbers || it in scales }) number(rupeeTokens) ?: return null else 0L
        if (rupees > MAX_RUPEES) return null
        val minor = when {
            decimals >= 2 -> rupees * pow10(decimals) + paise * pow10(decimals - 2)
            else -> if (paise == 0L) rupees * pow10(decimals) else return null
        }
        return minor.takeIf { it > 0 }
    }

    private fun pow10(n: Int): Long {
        var value = 1L
        repeat(n) { value *= 10 }
        return value
    }

    /** [text] as the vocabulary words it is made of, or null when any word on it isn't one (or can't be put right to one). */
    private fun words(text: String): List<String>? {
        if (text.any(Char::isDigit)) return null
        val raw = text.lowercase().split(notLetters).filter { it.isNotEmpty() }
        if (raw.isEmpty()) return null
        val out = mutableListOf<String>()
        for (token in raw) out += resolve(token) ?: return null
        return out
    }

    /** The vocabulary word(s) [token] stands for: itself, a run-together pair or more, or the one word nearest to it. */
    private fun resolve(token: String): List<String>? {
        // An OCR run longer than a whole amount in words is noise. Bound the segmentation work on shared input.
        if (token.length > 96) return null
        if (token in vocabulary) return listOf(token)
        if (token.length >= 6) segment(token)?.let { return it }
        if (token.length >= 4) nearest(token)?.let { return listOf(it) }
        return null
    }

    /** [token] split into vocabulary words ("seventyfour"), the fewest of them; null when it can't be. */
    private fun segment(token: String): List<String>? {
        val best = arrayOfNulls<List<String>>(token.length + 1)
        best[0] = emptyList()
        for (end in 1..token.length) {
            for (start in maxOf(0, end - longestWord)..end - 3) {
                val before = best[start] ?: continue
                val word = token.substring(start, end)
                if (word !in vocabulary) continue
                val candidate = before + word
                if (best[end] == null || candidate.size < best[end]!!.size) best[end] = candidate
            }
        }
        return best[token.length]?.takeIf { it.size > 1 }
    }

    /** The only [fuzzyTargets] word within a letter (two, for a long word) of [token] - a swapped pair counts as one - or null. */
    private fun nearest(token: String): String? {
        val limit = if (token.length >= 8) 2 else 1
        return fuzzyTargets.singleOrNull {
            kotlin.math.abs(it.length - token.length) <= limit && distance(it, token, limit) <= limit
        }
    }

    /** Edit distance between [a] and [b] where swapping two neighbouring letters is one edit. */
    private fun distance(a: String, b: String, limit: Int): Int {
        // Only two previous rows are needed, including the one for a transposition.
        val width = b.length + 1
        val d = IntArray(3 * width)
        for (j in 0..b.length) d[j] = j
        for (i in 1..a.length) {
            val row = i % 3 * width
            val previous = (i - 1) % 3 * width
            d[row] = i
            var best = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var value = minOf(d[previous + j] + 1, d[row + j - 1] + 1, d[previous + j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    value = minOf(value, d[(i - 2) % 3 * width + j - 2] + 1)
                }
                d[row + j] = value
                best = minOf(best, value)
            }
            if (best > limit) return best
        }
        return d[a.length % 3 * width + b.length]
    }

    /** The whole number [tokens] say, in units: "one lakh twenty five thousand" is 125000. Null when they say none. */
    private fun number(tokens: List<String>): Long? {
        var total = 0L
        var current = 0L
        var seen = false
        for (token in tokens) {
            val value = numbers[token]
            val scale = scales[token]
            when {
                value != null -> {
                    current += value
                    seen = true
                }
                scale == 100L -> {
                    current = (if (current == 0L) 1L else current) * 100L
                    seen = true
                }
                scale != null -> {
                    if (current > MAX_RUPEES / scale) return null
                    total += (if (current == 0L) 1L else current) * scale
                    current = 0L
                    seen = true
                }
            }
            if (total + current > MAX_RUPEES) return null
        }
        return if (seen) total + current else null
    }
}
