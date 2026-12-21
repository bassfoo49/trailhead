package com.trailhead.core.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTextTest {
    @Test
    fun normalizeLowercasesAndStripsPunctuation() {
        assertEquals("lewis clark discovery greenway trail", SearchText.normalize("Lewis & Clark Discovery Greenway Trail"))
        assertEquals("trail 123", SearchText.normalize("  Trail #123 "))
    }

    @Test
    fun apostrophesAreDroppedSoNamesMatchHowPeopleTypeThem() {
        assertEquals("millies trail", SearchText.normalize("Millie's Trail"))
        assertEquals("karens connection", SearchText.normalize("Karen\u2019s Connection"))
    }

    @Test
    fun accentsAreRemoved() {
        assertEquals("ole", SearchText.normalize("Ol\u00E9"))
        assertEquals("champs elysee", SearchText.normalize("Champs Elys\u00E9e"))
    }

    @Test
    fun tokensSplitOnAnythingThatIsNotALetterOrDigit() {
        assertEquals(listOf("kettle", "crest", "trail", "north", "13n"), SearchText.tokens("Kettle Crest Trail North #13N"))
        assertTrue(SearchText.tokens("---").isEmpty())
    }

    @Test
    fun significantDropsFillerWordsButNeverEverything() {
        assertEquals(listOf("lacamas", "lake"), SearchText.significant(SearchText.tokens("Lacamas Lake Trail")))
        assertEquals(listOf("trail"), SearchText.significant(listOf("trail")))
        assertEquals(listOf("loop"), SearchText.significant(listOf("loop")))
    }

    @Test
    fun indexTextAddsTheShortAndLongForms() {
        val si = SearchText.indexText("Mt Si Trail")
        assertTrue("mount" in si.split(' '))
        val hood = SearchText.indexText("Mount Hood Trail")
        assertTrue("mt" in hood.split(' '))
        assertTrue("lake" in SearchText.indexText("Lk Serene").split(' '))
    }

    @Test
    fun indexTextDoesNotRepeatAWordThatIsAlreadyThere() {
        assertEquals("mt mount si", SearchText.indexText("Mt Mount Si"))
    }

    @Test
    fun indexTextIncludesTheReferenceNumber() {
        assertTrue("1255" in SearchText.indexText("Hoodoo Spur", "1255.12").split(' '))
    }
}
