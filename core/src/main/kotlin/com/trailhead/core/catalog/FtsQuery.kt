package com.trailhead.core.catalog

/**
 * Builds SQLite FTS5 MATCH expressions from the words of a search. Words are already plain letters and digits
 * (see [SearchText]), and are still quoted, so nothing typed can break the expression.
 */
object FtsQuery {
    /** Every word must be present, each as a prefix: "dog mou" finds "Dog Mountain Trail". Null if there are no words. */
    fun allPrefix(tokens: List<String>): String? =
        tokens.takeIf { it.isNotEmpty() }?.joinToString(" AND ") { prefix(it) }

    /** At least one word. */
    fun anyPrefix(tokens: List<String>): String? =
        tokens.takeIf { it.isNotEmpty() }?.joinToString(" OR ") { prefix(it) }

    /**
     * One group per typed word: the word as typed (as a prefix) or any of its spelling corrections (exact).
     * Every group must match: ("lacamass"* OR "lacamas") AND ("heritage"*).
     */
    fun expanded(groups: List<List<String>>): String? {
        val usable = groups.filter { it.isNotEmpty() }
        if (usable.isEmpty()) return null
        return usable.joinToString(" AND ") { group ->
            (listOf(prefix(group.first())) + group.drop(1).map { quote(it) }).joinToString(" OR ", "(", ")")
        }
    }

    private fun prefix(token: String): String = if (token.length >= 2) quote(token) + "*" else quote(token)

    private fun quote(token: String): String = "\"" + token.replace("\"", "\"\"") + "\""
}
