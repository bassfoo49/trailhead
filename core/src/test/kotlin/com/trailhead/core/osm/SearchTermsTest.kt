package com.trailhead.core.osm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTermsTest {
    @Test
    fun fillerWordsAreDropped() {
        assertEquals(listOf("lacamas", "lake"), SearchTerms.parse("Lacamas Lake trail"))
        assertEquals(listOf("wildwood"), SearchTerms.parse("  The Wildwood Trail "))
    }

    @Test
    fun onlyFillerIsKeptSoTheSearchStillHasSomething() {
        assertEquals(listOf("trail"), SearchTerms.parse("trail"))
        assertEquals(listOf("the", "trail"), SearchTerms.parse("The Trail"))
    }

    @Test
    fun punctuationSplitsWordsAndTinyWordsGo() {
        assertEquals(listOf("st", "john"), SearchTerms.parse("St. John's"))
        assertTrue(SearchTerms.parse("a").isEmpty())
        assertTrue(SearchTerms.parse("   ").isEmpty())
    }

    @Test
    fun repeatedWordsAreCountedOnceAndTheListIsCapped() {
        assertEquals(listOf("lake"), SearchTerms.parse("lake Lake LAKE"))
        assertEquals(5, SearchTerms.parse("aa bb cc dd ee ff gg").size)
    }

    @Test
    fun accentedLettersSurvive() {
        assertEquals(listOf("caf\u00E9", "creek"), SearchTerms.parse("Caf\u00E9 Creek"))
    }
}
