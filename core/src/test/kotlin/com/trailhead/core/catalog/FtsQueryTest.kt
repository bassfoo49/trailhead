package com.trailhead.core.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FtsQueryTest {
    @Test
    fun allPrefixRequiresEveryWordAsAPrefix() {
        assertEquals("\"dog\"* AND \"mou\"*", FtsQuery.allPrefix(listOf("dog", "mou")))
    }

    @Test
    fun aOneLetterWordIsNotTreatedAsAPrefix() {
        assertEquals("\"a\"", FtsQuery.allPrefix(listOf("a")))
    }

    @Test
    fun anyPrefixAcceptsOne() {
        assertEquals("\"ape\"* OR \"canyon\"*", FtsQuery.anyPrefix(listOf("ape", "canyon")))
    }

    @Test
    fun noWordsMeansNoQuery() {
        assertNull(FtsQuery.allPrefix(emptyList()))
        assertNull(FtsQuery.anyPrefix(emptyList()))
        assertNull(FtsQuery.expanded(emptyList()))
    }

    @Test
    fun expandedOffersCorrectionsAsExactAlternatives() {
        val q = FtsQuery.expanded(listOf(listOf("lacamass", "lacamas"), listOf("heritage")))
        assertEquals("(\"lacamass\"* OR \"lacamas\") AND (\"heritage\"*)", q)
    }

    @Test
    fun aQuoteCannotEscapeTheExpression() {
        assertEquals("\"a\"\"b\"*", FtsQuery.allPrefix(listOf("a\"b")))
    }
}
