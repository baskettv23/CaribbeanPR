package com.caribbeanpr.iptv

import com.caribbeanpr.core.data.ContentKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class M3uParserTest {
    private val sample = """
        #EXTM3U url-tvg="http://epg.example/guide.xml"
        #EXTINF:-1 tvg-id="wapa.pr" tvg-logo="http://logo/wapa.png" group-title="Puerto Rico, Local",WAPA TV
        http://stream.example/wapa.m3u8
        #EXTINF:-1 tvg-name="Sin Coma" group-title="Películas",
        http://vod.example/movie/1.mp4
        #EXTINF:-1,Canal con grupo extgrp
        #EXTGRP:Deportes
        http://stream.example/dep.ts
        http://stream.example/suelto.ts
    """.trimIndent()

    @Test
    fun parsesEntriesAndHeader() {
        var epg: String? = null
        val items = M3uParser.parse(sample.lineSequence()) { epg = it.epgUrl }.toList()
        assertEquals("http://epg.example/guide.xml", epg)
        assertEquals(4, items.size)

        val wapa = items[0]
        assertEquals("WAPA TV", wapa.name)
        assertEquals("Puerto Rico, Local", wapa.group)
        assertEquals("wapa.pr", wapa.tvgId)
        assertEquals("http://logo/wapa.png", wapa.logo)

        assertEquals("Sin Coma", items[1].name)
        assertEquals("Deportes", items[2].group)
        assertEquals("suelto.ts", items[3].name)
        assertNull(items[3].tvgId)
    }

    @Test
    fun infersKind() {
        assertEquals(ContentKind.MOVIE, M3uParser.inferKind("Películas", "http://x/1.mp4"))
        assertEquals(ContentKind.SERIES, M3uParser.inferKind("Series HBO", "http://x/2.mkv"))
        assertEquals(ContentKind.MOVIE, M3uParser.inferKind("Otros", "http://x/movie/u/p/3.mp4"))
        assertEquals(ContentKind.LIVE, M3uParser.inferKind("Deportes", "http://x/live.ts"))
    }
}
