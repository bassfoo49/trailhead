package com.trailhead.core.catalog

import kotlin.math.ln

/** Orders the trails a name search found: the one you typed first, then close relatives, with nearer ones favoured. */
object NameRanker {
    /** The share of the typed (significant) words that start some word of the trail's name, 0 to 1. */
    fun coverage(trail: TrailRecord, queryTokens: List<String>): Double {
        val words = trail.searchName.split(' ')
        val significant = SearchText.significant(queryTokens)
        if (significant.isEmpty()) return 0.0
        return significant.count { q -> words.any { it.startsWith(q) } }.toDouble() / significant.size
    }

    fun score(trail: TrailRecord, queryTokens: List<String>, queryNormalized: String, distanceMiles: Double?): Double {
        val name = SearchText.normalize(trail.name)
        var score = 60.0 * coverage(trail, queryTokens)
        score += when {
            name == queryNormalized -> 40.0
            name.startsWith(queryNormalized) -> 20.0
            name.contains(queryNormalized) -> 10.0
            else -> 0.0
        }
        // A name with many words the user did not type is a weaker match than a tight one.
        val extraWords = (name.split(' ').size - queryTokens.size).coerceAtLeast(0)
        score -= 1.5 * extraWords
        if (trail.hiking) score += 6.0
        if (distanceMiles != null) score += 15.0 / (1.0 + distanceMiles / 25.0)
        score += 0.5 * ln(1.0 + trail.lengthMiles)
        return score
    }
}
