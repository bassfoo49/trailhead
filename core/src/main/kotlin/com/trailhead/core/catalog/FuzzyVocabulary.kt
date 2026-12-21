package com.trailhead.core.catalog

import kotlin.math.abs

/**
 * Every word that appears in a trail name, used to correct typos: "lacamass" is offered "lacamas". The words are
 * kept in memory (a few thousand per state), so correcting a word takes a millisecond or two.
 */
class FuzzyVocabulary(searchNames: Collection<String>) {
    private val counts = HashMap<String, Int>()
    private val byLength = HashMap<Int, MutableList<String>>()

    init {
        for (name in searchNames) {
            for (word in name.split(' ')) {
                if (word.isEmpty()) continue
                if (counts.merge(word, 1, Int::plus) == 1) byLength.getOrPut(word.length) { mutableListOf() } += word
            }
        }
    }

    val size: Int get() = counts.size

    fun contains(word: String) = counts.containsKey(word)

    /** Known words one or two letters away from [word], closest and most common first. Short or known words get none. */
    fun suggest(word: String, limit: Int = 3): List<String> {
        if (word.length < MIN_LENGTH || contains(word)) return emptyList()
        val maxDistance = if (word.length <= 5) 1 else 2
        val found = ArrayList<Triple<Int, Int, String>>()
        for (length in (word.length - maxDistance)..(word.length + maxDistance)) {
            for (candidate in byLength[length].orEmpty()) {
                val distance = editDistance(word, candidate, maxDistance)
                if (distance <= maxDistance) found += Triple(distance, -(counts[candidate] ?: 0), candidate)
            }
        }
        return found.sortedWith(compareBy<Triple<Int, Int, String>>({ it.first }, { it.second }, { it.third })).take(limit).map { it.third }
    }

    companion object {
        private const val MIN_LENGTH = 4

        /**
         * Edit distance counting a swapped pair of letters as one edit. Gives up early and returns max+1 once the
         * distance is certain to exceed [max].
         */
        fun editDistance(a: String, b: String, max: Int): Int {
            val la = a.length
            val lb = b.length
            if (abs(la - lb) > max) return max + 1
            var prev2 = IntArray(lb + 1)
            var prev = IntArray(lb + 1) { it }
            var cur = IntArray(lb + 1)
            for (i in 1..la) {
                cur[0] = i
                var rowMin = cur[0]
                for (j in 1..lb) {
                    val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                    var v = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                    if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, prev2[j - 2] + 1)
                    cur[j] = v
                    if (v < rowMin) rowMin = v
                }
                if (rowMin > max) return max + 1
                val spare = prev2
                prev2 = prev
                prev = cur
                cur = spare
            }
            return prev[lb]
        }
    }
}
