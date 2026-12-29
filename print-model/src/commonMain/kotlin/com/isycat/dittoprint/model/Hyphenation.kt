package com.isycat.dittoprint.model

/** Where a word of British English can be broken with a hyphen, by Liang's patterns as TeX uses them. */
object Hyphenation {
    /** The fewest letters before and after a hyphen. */
    private const val BEFORE = 2
    private const val AFTER = 3

    /** Each pattern's letters, with the weight of a break before each of them and after the last. */
    private val patterns: Map<String, IntArray> by lazy {
        HYPHENATION_PATTERNS.split(' ', '\n').filter { it.isNotEmpty() }.associate { pattern ->
            val letters = pattern.filterNot { it.isDigit() }
            val weights = IntArray(letters.length + 1)
            var at = 0
            for (sign in pattern) if (sign.isDigit()) weights[at] = sign - '0' else at++
            letters to weights
        }
    }
    private val longest by lazy { patterns.keys.maxOf { it.length } }

    private val exceptions: Map<String, List<Int>> by lazy {
        HYPHENATION_EXCEPTIONS.split(' ').associate { word ->
            val places = ArrayList<Int>()
            var letters = 0
            for (sign in word) if (sign == '-') places += letters else letters++
            word.replace("-", "") to places
        }
    }

    /** The places in [word], counted in letters from its start, where a hyphen can go. [word] is letters only. */
    fun breaks(word: String): List<Int> {
        if (word.length < BEFORE + AFTER) return emptyList()
        val lower = word.lowercase()
        if (lower.length != word.length) return emptyList()
        exceptions[lower]?.let { return it }
        val whole = ".$lower."
        val weights = IntArray(whole.length + 1)
        for (from in whole.indices) for (to in from + 1..minOf(whole.length, from + longest)) {
            patterns[whole.substring(from, to)]?.forEachIndexed { index, weight -> if (weight > weights[from + index]) weights[from + index] = weight }
        }
        return (BEFORE..word.length - AFTER).filter { weights[it + 1] % 2 == 1 }
    }
}
