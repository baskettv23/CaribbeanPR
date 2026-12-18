package com.caribbeanpr.addons

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class AddonsTest {
    private fun addon(mode: DebridMode) =
        ConfiguredAddon("x", "Test", AddonId.TORRENTIO, mode, "https://x", 0, true, null)

    @Test
    fun base64MatchesJava() {
        val samples = listOf("", "a", "ab", "abc", "{\"k\":\"ñ?>\"}", "hola mundo latino")
        samples.forEach { s ->
            val bytes = s.encodeToByteArray()
            assertEquals(Base64.getEncoder().encodeToString(bytes), Base64Codec.encode(bytes, urlSafe = false, padding = true))
            assertEquals(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes), Base64Codec.encode(bytes, urlSafe = true, padding = false))
        }
    }

    @Test
    fun torrentioUrlHasLatinoAndKey() {
        val url = AddonUrls.torrentio(DebridMode.TORBOX, "KEY123")
        assertTrue(url.startsWith("https://torrentio.strem.fun/"))
        assertTrue("language=latino,spanish" in url)
        assertTrue("torbox=KEY123" in url)
        assertFalse("realdebrid" in AddonUrls.torrentio(DebridMode.TORRENT, null))
    }

    @Test
    fun cometConfigDecodes() {
        val url = AddonUrls.comet(DebridMode.REALDEBRID, "RDKEY")
        val encoded = url.substringAfterLast('/')
        assertFalse('/' in encoded)
        val json = String(Base64.getDecoder().decode(encoded))
        assertTrue("\"service\":\"realdebrid\"" in json)
        assertTrue("\"preferred\":[\"la\",\"es\"]" in json)
        assertTrue("\"enableTorrent\":false" in json)
        assertTrue("\"enableTorrent\":true" in AddonUrls.cometJson(DebridMode.TORRENT, null))
    }

    @Test
    fun magnetarConfigDecodes() {
        val token = AddonUrls.magnetar(DebridMode.TORBOX, "TBK").substringAfterLast('/')
        assertTrue(token.matches(Regex("^[A-Za-z0-9_-]+$")))
        val json = String(Base64.getUrlDecoder().decode(token))
        assertTrue("\"languages\":[\"latino\",\"espanol\"]" in json)
        assertTrue("{\"s\":\"torbox\",\"k\":\"TBK\"}" in json)
    }

    @Test
    fun parsesTorrentioCachedStream() {
        val s = AddonStream(
            name = "Torrentio\n[TB+] 4k HDR",
            title = "Pelicula.2024.2160p.WEB-DL.DV.HDR.x265.Latino.Atmos\n👤 154 💾 18.5 GB ⚙️ ThePirateBay\n🇲🇽 / 🇬🇧",
            url = "https://torrentio.strem.fun/resolve/torbox/x/y",
        )
        val p = StreamParser.parse(addon(DebridMode.TORBOX), s)
        assertEquals("4K", p.resolution)
        assertEquals(true, p.cached)
        assertEquals("TB", p.service)
        assertEquals(154, p.seeders)
        assertEquals("HEVC", p.codec)
        assertTrue("DV" in p.visual && "HDR" in p.visual)
        assertTrue("Latino" in p.languages && "Inglés" in p.languages)
        assertTrue("Atmos" in p.audio)
        assertEquals("ThePirateBay", p.source)
        assertEquals((18.5 * (1L shl 30)).toLong(), p.sizeBytes)
    }

    @Test
    fun parsesTorrentOnlyStream() {
        val s = AddonStream(name = "Torrentio\n1080p", title = "Serie.S01E02.1080p.Castellano\n👤 12 💾 1.2 GB", infoHash = "abcdef", sources = listOf("tracker:udp://t.example:80"))
        val p = StreamParser.parse(addon(DebridMode.TORRENT), s)
        assertNull(p.cached)
        assertTrue(p.isTorrentOnly)
        assertTrue(p.magnet!!.startsWith("magnet:?xt=urn:btih:abcdef"))
        assertTrue("Español" in p.languages)
        assertEquals("1080p", p.resolution)
    }

    @Test
    fun uncachedRealDebrid() {
        val s = AddonStream(name = "Torrentio\n[RD download] 720p", title = "x 720p", url = "https://r")
        val p = StreamParser.parse(addon(DebridMode.REALDEBRID), s)
        assertEquals(false, p.cached)
        assertEquals("RD", p.service)
    }
}
