package com.trailhead.core.osm

/** Turns what the user typed into the words worth matching against trail names. */
object SearchTerms {
    private val FILLER = setOf(
        "trail", "trails", "path", "paths", "route", "loop", "trailhead",
        "the", "a", "an", "of", "and", "at", "to", "in",
    )
    private const val MAX_TERMS = 5

    /**
     * Lower-case words of two letters or more, without filler such as "trail" that most names contain.
     * If nothing but filler was typed, the filler is kept so the search still has something to look for.
     */
    fun parse(query: String): List<String> {
        val words = query.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 2 }
            .distinct()
        return words.filter { it !in FILLER }.ifEmpty { words }.take(MAX_TERMS)
    }
}
