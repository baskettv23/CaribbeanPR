package com.caribbeanpr.iptv

import com.caribbeanpr.core.data.ContentKind

data class M3uEntry(
    val name: String,
    val url: String,
    val logo: String?,
    val group: String,
    val tvgId: String?,
)

data class M3uHeader(val epgUrl: String?)

/** Lector de listas M3U/M3U8 extendidas (#EXTINF, #EXTGRP, url-tvg). Procesa línea a línea. */
object M3uParser {
    private val attrRegex = Regex("""([\w-]+)="([^"]*)"""")
    const val DEFAULT_GROUP = "Sin categoría"

    fun parse(lines: Sequence<String>, onHeader: (M3uHeader) -> Unit = {}): Sequence<M3uEntry> = sequence {
        var info: String? = null
        var extGroup: String? = null
        for (raw in lines) {
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXTM3U") -> {
                    val a = attributes(line)
                    onHeader(M3uHeader(a["url-tvg"] ?: a["x-tvg-url"]))
                }
                line.startsWith("#EXTINF") -> {
                    info = line
                    extGroup = null
                }
                line.startsWith("#EXTGRP:") -> extGroup = line.substringAfter(":").trim()
                line.startsWith("#") -> Unit
                else -> {
                    val currentInfo = info
                    if (currentInfo != null) {
                        yield(build(currentInfo, line, extGroup))
                    } else if (looksLikeUrl(line)) {
                        yield(M3uEntry(line.substringAfterLast('/'), line, null, DEFAULT_GROUP, null))
                    }
                    info = null
                    extGroup = null
                }
            }
        }
    }

    fun attributes(line: String): Map<String, String> =
        attrRegex.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }

    private fun build(info: String, url: String, extGroup: String?): M3uEntry {
        val a = attributes(info)
        val lastAttrEnd = attrRegex.findAll(info).lastOrNull()?.range?.last ?: -1
        val tail = info.substring(lastAttrEnd + 1)
        val name = tail.substringAfter(",", "").trim()
            .ifEmpty { a["tvg-name"].orEmpty() }
            .ifEmpty { url.substringAfterLast('/') }
        val group = a["group-title"]?.trim()?.ifEmpty { null } ?: extGroup?.ifEmpty { null } ?: DEFAULT_GROUP
        return M3uEntry(
            name = name,
            url = url,
            logo = a["tvg-logo"]?.ifBlank { null },
            group = group,
            tvgId = a["tvg-id"]?.ifBlank { null },
        )
    }

    private fun looksLikeUrl(line: String) =
        line.startsWith("http://") || line.startsWith("https://") || line.startsWith("rtmp://") || line.startsWith("rtsp://")

    /** Decide si la entrada es TV en directo, película o serie según la URL y la categoría. */
    fun inferKind(group: String, url: String): String {
        val u = url.lowercase()
        val g = java.text.Normalizer.normalize(group.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
        return when {
            "/movie/" in u -> ContentKind.MOVIE
            "/series/" in u -> ContentKind.SERIES
            "serie" in g -> ContentKind.SERIES
            "pelic" in g || "movie" in g || "vod" in g || "film" in g -> ContentKind.MOVIE
            else -> ContentKind.LIVE
        }
    }
}
