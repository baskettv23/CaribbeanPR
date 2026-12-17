package com.caribbeanpr.iptv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class XmltvTimeTest {
    @Test
    fun parsesUtc() {
        assertEquals(Instant.parse("2024-12-17T19:30:00Z").toEpochMilli(), XmltvTime.parse("20241217193000 +0000"))
    }

    @Test
    fun appliesOffset() {
        assertEquals(Instant.parse("2024-12-17T18:30:00Z").toEpochMilli(), XmltvTime.parse("20241217193000 +0100"))
        assertEquals(Instant.parse("2024-12-17T23:30:00Z").toEpochMilli(), XmltvTime.parse("20241217193000 -0400"))
    }

    @Test
    fun withoutOffsetIsUtc() {
        assertEquals(Instant.parse("2024-12-17T19:30:00Z").toEpochMilli(), XmltvTime.parse("20241217193000"))
    }

    @Test
    fun rejectsGarbage() {
        assertNull(XmltvTime.parse("ayer"))
        assertNull(XmltvTime.parse(null))
    }
}
