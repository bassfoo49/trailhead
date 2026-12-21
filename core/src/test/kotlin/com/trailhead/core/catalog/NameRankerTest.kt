package com.trailhead.core.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NameRankerTest {
    private fun trail(name: String, miles: Double = 2.0, hiking: Boolean = true) = TrailRecord(
        uid = "wa:" + SearchText.normalize(name).replace(' ', '_'), region = "wa", trailId = name, name = name,
        searchName = SearchText.indexText(name), lengthMiles = miles, lat = 45.0, lon = -122.0,
        fclass = "path", hiking = hiking, ref = null, osmId = null,
    )

    private fun score(t: TrailRecord, query: String, miles: Double? = null) =
        NameRanker.score(t, SearchText.tokens(query), SearchText.normalize(query), miles)

    @Test
    fun theTrailYouTypedBeatsALongerRelative() {
        val exact = trail("Mailbox Peak Trail")
        val relative = trail("Mailbox Peak Old Trail")
        assertTrue(score(exact, "mailbox peak trail") > score(relative, "mailbox peak trail"))
    }

    @Test
    fun coverageIsTheShareOfTypedWordsFound() {
        assertEquals(1.0, NameRanker.coverage(trail("Lacamas Heritage Trail"), SearchText.tokens("lacamas heritage")), 1e-9)
        assertEquals(0.5, NameRanker.coverage(trail("Lacamas Creek Trail"), SearchText.tokens("lacamas heritage")), 1e-9)
    }

    @Test
    fun aPartialWordCountsAsFound() {
        assertEquals(1.0, NameRanker.coverage(trail("Mailbox Peak Trail"), SearchText.tokens("mailb")), 1e-9)
    }

    @Test
    fun theWordTrailDoesNotCountAgainstATrailWithoutIt() {
        // "Ape Cave" typed as "ape cave trail": the filler word is ignored for coverage.
        assertEquals(1.0, NameRanker.coverage(trail("Ape Cave"), SearchText.tokens("ape cave trail")), 1e-9)
    }

    @Test
    fun aNearerTrailBeatsAFartherOneWithTheSameName() {
        val t = trail("Heritage Trail")
        assertTrue(score(t, "heritage trail", miles = 2.0) > score(t, "heritage trail", miles = 80.0))
    }

    @Test
    fun aHikingTrailBeatsARoadWithTheSameMatch() {
        assertTrue(score(trail("Hidden Lake Trail", hiking = true), "hidden lake") > score(trail("Hidden Lake Trail", hiking = false), "hidden lake"))
    }

    @Test
    fun accentsAndShortFormsDoNotHurtTheMatch() {
        val t = trail("Mt Si Trail")
        assertEquals(1.0, NameRanker.coverage(t, SearchText.tokens("mount si")), 1e-9)
    }
}
