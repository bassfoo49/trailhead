package com.trailhead.core.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogVersionTest {
    @Test
    fun aPointReleaseIsNewerThanItsMajorAndOlderThanTheNextMajor() {
        assertTrue(CatalogVersion.compare("v2", "v2.1") < 0)
        assertTrue(CatalogVersion.compare("v2.1", "v3") < 0)
        assertTrue(CatalogVersion.compare("v3", "v2.1") > 0)
    }

    @Test
    fun numbersAreComparedAsNumbersNotText() {
        assertTrue(CatalogVersion.compare("v10", "v9") > 0)
        assertTrue(CatalogVersion.compare("v2.10", "v2.9") > 0)
    }

    @Test
    fun sameVersionIsEqualEvenWithATrailingZero() {
        assertEquals(0, CatalogVersion.compare("v2.1", "v2.1"))
        assertEquals(0, CatalogVersion.compare("v2", "v2.0"))
    }

    @Test
    fun partsAreReadInOrder() {
        assertEquals(listOf(2, 1), CatalogVersion.parts("v2.1"))
        assertEquals(listOf(12), CatalogVersion.parts("v12"))
    }
}
