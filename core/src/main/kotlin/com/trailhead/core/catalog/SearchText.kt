package com.trailhead.core.catalog

import java.text.Normalizer
import java.util.Locale

/** Turns trail names and typed searches into the same plain form, so they can be matched. */
object SearchText {
    /** Words most trail names contain: useful for ranking, but not worth requiring in a search. */
    private val FILLER = setOf("trail", "trails", "path", "paths", "loop", "hike", "route", "trailhead")

    /** Short forms that mean the same thing: a trail called "Mt Si" is found by "Mount Si" and the other way round. */
    private val ALIAS_GROUPS = listOf(
        listOf("mt", "mount"), listOf("mtn", "mountain"), listOf("lk", "lake"), listOf("cr", "creek"),
        listOf("fk", "fork"), listOf("pt", "point"), listOf("rdg", "ridge"),
    )
    private val ALIASES: Map<String, List<String>> = ALIAS_GROUPS.flatMap { group -> group.map { it to group } }.toMap()

    private val COMBINING_MARKS = Regex("\\p{Mn}+")
    private val APOSTROPHES = Regex("[\u2019\u2018\u02BC'`]")
    private val NOT_ALPHANUMERIC = Regex("[^a-z0-9]+")

    /** Lower case, accents removed, apostrophes dropped ("Millie's" becomes "millies"), everything else a single space. */
    fun normalize(text: String): String =
        Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(COMBINING_MARKS, "")
            .replace(APOSTROPHES, "")
            .replace(NOT_ALPHANUMERIC, " ")
            .trim()

    fun tokens(text: String): List<String> = normalize(text).split(' ').filter { it.isNotEmpty() }

    /** The words worth requiring in a search: [tokens] without filler like "trail" (kept if that would leave nothing). */
    fun significant(tokens: List<String>): List<String> = tokens.filter { it !in FILLER }.ifEmpty { tokens }

    /** The text stored for searching: the words of every part, followed by the short and long forms they imply. */
    fun indexText(vararg parts: String?): String {
        val words = parts.flatMap { tokens(it.orEmpty()) }
        val extra = LinkedHashSet<String>()
        for (word in words) {
            ALIASES[word]?.forEach { alias -> if (alias != word && alias !in words) extra += alias }
        }
        return (words + extra).joinToString(" ")
    }
}
