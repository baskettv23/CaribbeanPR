package com.caribbeanpr.torrent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TorrentMathTest {
    @Test
    fun piecesForFileInsideTorrent() {
        // Archivo que empieza a mitad de la pieza 2 (pieza de 1 MiB).
        val piece = 1 shl 20
        val offset = 2L * piece + 500
        assertEquals(2, TorrentMath.pieceAt(offset, 0, piece))
        assertEquals(2..4, TorrentMath.pieceRange(offset, 2L * piece, piece))
        assertEquals(piece - 500L, TorrentMath.bytesLeftInPiece(offset, 0, piece))
        assertEquals(12, TorrentMath.piecesFor(12L * piece, piece))
        assertEquals(1, TorrentMath.piecesFor(10, piece))
    }

    @Test
    fun parsesRanges() {
        assertEquals(0L to 999L, TorrentMath.parseRange("bytes=0-", 1000))
        assertEquals(100L to 199L, TorrentMath.parseRange("bytes=100-199", 1000))
        assertEquals(900L to 999L, TorrentMath.parseRange("bytes=-100", 1000))
        assertEquals(500L to 999L, TorrentMath.parseRange("bytes=500-5000", 1000))
        assertNull(TorrentMath.parseRange("bytes=2000-", 1000))
        assertNull(TorrentMath.parseRange(null, 1000))
    }

    @Test
    fun mimeTypes() {
        assertEquals("video/x-matroska", TorrentMath.mimeFor("Pelicula.Latino.1080p.MKV"))
        assertEquals("video/mp4", TorrentMath.mimeFor("a.mp4"))
    }

    @Test
    fun addsTrackersWithoutDuplicates() {
        val m = "magnet:?xt=urn:btih:abc&tr=" + java.net.URLEncoder.encode("udp://tracker.opentrackr.org:1337/announce", "UTF-8")
        val out = TorrentMath.withTrackers(m)
        assertEquals(TorrentMath.publicTrackers.size, out.split("&tr=").size - 1)
    }
}
