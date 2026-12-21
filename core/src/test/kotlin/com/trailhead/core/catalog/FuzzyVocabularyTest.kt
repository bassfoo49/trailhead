package com.trailhead.core.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FuzzyVocabularyTest {
    private val vocabulary = FuzzyVocabulary(
        listOf("lacamas heritage trail", "lacamas creek trail", "lacamas lake loop", "serene lake trail", "mailbox peak trail"),
    )

    @Test
    fun aTypoIsCorrectedToAKnownWord() {
        assertEquals(listOf("lacamas"), vocabulary.suggest("lacamass"))
        assertEquals(listOf("lacamas"), vocabulary.suggest("lacmas"))
        assertEquals(listOf("serene"), vocabulary.suggest("sernee")) // two letters swapped
    }

    @Test
    fun aKnownWordNeedsNoCorrection() {
        assertTrue(vocabulary.suggest("lacamas").isEmpty())
    }

    @Test
    fun shortWordsAreNotCorrected() {
        assertTrue(vocabulary.suggest("lak").isEmpty())
    }

    @Test
    fun aWordNothingLikeAnythingGetsNothing() {
        assertTrue(vocabulary.suggest("qwertyuiop").isEmpty())
    }

    @Test
    fun theMoreCommonWordWinsATie() {
        val v = FuzzyVocabulary(listOf("creek trail", "creek loop", "creel point"))
        assertEquals("creek", v.suggest("creeh").first())
    }

    @Test
    fun editDistanceCountsASwapAsOneEdit() {
        assertEquals(1, FuzzyVocabulary.editDistance("serene", "sernee", 2))
        assertEquals(1, FuzzyVocabulary.editDistance("lacamas", "lacamass", 2))
        assertEquals(1, FuzzyVocabulary.editDistance("canyon", "canon", 3)) // one letter missing
        assertEquals(3, FuzzyVocabulary.editDistance("abcdef", "uvwxyz", 2)) // gives up beyond the limit: max + 1
    }

    @Test
    fun vocabularyCountsEachWordOnce() {
        assertEquals(9, vocabulary.size) // lacamas heritage trail creek lake loop serene mailbox peak
    }
}
