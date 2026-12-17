package com.caribbeanpr.updater

import org.junit.Assert.assertEquals
import org.junit.Test

class VersionComparatorTest {
    @Test
    fun comparesNumerically() {
        assertEquals(1, VersionComparator.compare("1.0.12", "1.0.9"))
        assertEquals(-1, VersionComparator.compare("1.0.9", "1.0.12"))
        assertEquals(0, VersionComparator.compare("v1.0.5", "1.0.5"))
    }

    @Test
    fun handlesDifferentLengthsAndSuffixes() {
        assertEquals(1, VersionComparator.compare("1.1", "1.0.99"))
        assertEquals(0, VersionComparator.compare("1.0", "1.0.0"))
        assertEquals(0, VersionComparator.compare("1.0.3-beta", "1.0.3"))
    }
}
