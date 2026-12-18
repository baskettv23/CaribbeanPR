package com.caribbeanpr.addons

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.net.URLEncoder

// ---------- Protocolo de addons (formato Stremio) ----------

@Serializable
data class StreamHints(
    val filename: String? = null,
    val videoSize: Long? = null,
    val bingeGroup: String? = null,
)

@Serializable
data class AddonStream(
    val name: String? = null,
    val title: String? = null,
    val description: String? = null,
    val url: String? = null,
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val behaviorHints: StreamHints? = null,
    val sources: List<String> = emptyList(),
)

@Serializable
data class StreamsResponse(val streams: List<AddonStream> = emptyList())

@Serializable
data class AddonManifest(
    val id: String = "",
    val name: String = "",
    val version: String = "",
    val description: String? = null,
    val types: List<String> = emptyList(),
    @SerialName("idPrefixes") val idPrefixes: List<String> = emptyList(),
)

/** Insignia de color que se muestra en cada fuente. */
data class Badge(val text: String, val color: Long)

/** Fuente ya interpretada, con todo lo necesario para mostrarla y reproducirla. */
data class ParsedStream(
    val addon: ConfiguredAddon,
    val title: String,
    val details: String,
    val resolution: String?,
    val visual: List<String>,
    val codec: String?,
    val audio: List<String>,
    val sizeBytes: Long?,
    val seeders: Int?,
    val languages: List<String>,
    val cached: Boolean?,
    val service: String?,
    val source: String?,
    val url: String?,
    val magnet: String?,
    val fileIdx: Int? = null,
) {
    val isTorrentOnly: Boolean get() = url == null && magnet != null

    val score: Int
        get() {
            var s = 0
            if (cached == true) s += 2000
            if (url != null) s += 500
            if ("Latino" in languages) s += 400 else if ("Español" in languages) s += 200
            s += when (resolution) {
                "4K" -> 60
                "1080p" -> 50
                "720p" -> 30
                "480p" -> 10
                else -> 0
            }
            s += (seeders ?: 0).coerceAtMost(200) / 10
            return s
        }

    /** Insignias a colores en el orden en que se muestran. */
    val badges: List<Badge>
        get() = buildList {
            when (cached) {
                true -> add(Badge("⚡ ${service ?: ""} En caché".trim(), 0xFF00C853))
                false -> add(Badge("⏳ ${service ?: ""} Descargar".trim(), 0xFF757575))
                null -> if (isTorrentOnly) add(Badge("🧲 P2P", DebridMode.TORRENT.color)) else service?.let { add(Badge(it, 0xFF546E7A)) }
            }
            resolution?.let { add(Badge(it, resolutionColor(it))) }
            visual.forEach { add(Badge(it, if (it == "DV") 0xFF8E24AA else 0xFFFF6D00)) }
            languages.forEach { add(Badge(languageLabel(it), languageColor(it))) }
            codec?.let { add(Badge(it, 0xFF00838F)) }
            audio.forEach { add(Badge(it, 0xFF1565C0)) }
            sizeBytes?.let { add(Badge("💾 " + formatBytes(it), 0xFF37474F)) }
            seeders?.let { add(Badge("👤 $it", if (it >= 50) 0xFF2E7D32 else if (it >= 10) 0xFFF9A825 else 0xFFC62828)) }
            source?.let { add(Badge("⚙ $it", 0xFF455A64)) }
        }

    companion object {
        fun resolutionColor(r: String): Long = when (r) {
            "4K" -> 0xFFFFB300
            "1440p" -> 0xFFAB47BC
            "1080p" -> 0xFF2979FF
            "720p" -> 0xFF43A047
            else -> 0xFF78909C
        }

        fun languageLabel(l: String) = when (l) {
            "Latino" -> "🇲🇽 Latino"
            "Español" -> "🇪🇸 Español"
            "Inglés" -> "🇺🇸 Inglés"
            "Dual" -> "🌐 Dual"
            else -> l
        }

        fun languageColor(l: String): Long = when (l) {
            "Latino" -> 0xFF00B8D4
            "Español" -> 0xFFD32F2F
            "Inglés" -> 0xFF3949AB
            else -> 0xFF5D4037
        }

        fun formatBytes(b: Long): String = when {
            b >= 1L shl 30 -> String.format(java.util.Locale.US, "%.2f GB", b / 1073741824.0)
            b >= 1L shl 20 -> String.format(java.util.Locale.US, "%.1f MB", b / 1048576.0)
            b >= 1L shl 10 -> String.format(java.util.Locale.US, "%.0f KB", b / 1024.0)
            else -> "$b B"
        }
    }
}

/** Lee el texto libre de cada addon y extrae calidad, idioma, tamaño, caché, etc. */
object StreamParser {
    private val sizeRegex = Regex("""(\d+(?:[.,]\d+)?)\s*(TB|GB|GiB|MB|MiB)\b""", RegexOption.IGNORE_CASE)
    private val seedersRegex = Regex("""(?:👤|👥|seeders?:?|seeds?:?)\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val sourceRegex = Regex("""⚙️?\s*([^\s\n|]+)""")

    fun parse(addon: ConfiguredAddon, s: AddonStream): ParsedStream {
        val name = s.name.orEmpty()
        val body = listOfNotNull(s.title, s.description).joinToString("\n")
        val all = listOfNotNull(name, body, s.behaviorHints?.filename).joinToString("\n")
        val lower = all.lowercase()

        val resolution = when {
            Regex("""2160p|\b4k\b|\buhd\b""").containsMatchIn(lower) -> "4K"
            "1440p" in lower -> "1440p"
            "1080p" in lower -> "1080p"
            "720p" in lower -> "720p"
            Regex("""480p|576p|\bsd\b""").containsMatchIn(lower) -> "480p"
            else -> null
        }
        val visual = buildList {
            if (Regex("""\bdv\b|dolby\s*vision|\bdovi\b""").containsMatchIn(lower)) add("DV")
            when {
                "hdr10+" in lower || "hdr10plus" in lower -> add("HDR10+")
                Regex("""\bhdr(10)?\b""").containsMatchIn(lower) -> add("HDR")
            }
        }
        val codec = when {
            Regex("""\bav1\b""").containsMatchIn(lower) -> "AV1"
            Regex("""x265|hevc|h\.?265""").containsMatchIn(lower) -> "HEVC"
            Regex("""x264|h\.?264|\bavc\b""").containsMatchIn(lower) -> "H.264"
            else -> null
        }
        val audio = buildList {
            if ("atmos" in lower) add("Atmos")
            if ("truehd" in lower) add("TrueHD")
            if (Regex("""dts[-\s]?hd|dts[-\s]?x""").containsMatchIn(lower)) add("DTS-HD") else if (Regex("""\bdts\b""").containsMatchIn(lower)) add("DTS")
            if (Regex("""\bddp|dd\+|e-?ac-?3""").containsMatchIn(lower)) add("DD+")
            when {
                "7.1" in lower -> add("7.1")
                "5.1" in lower -> add("5.1")
            }
        }
        val sizeBytes = sizeRegex.findAll(body + "\n" + name).lastOrNull()?.let { toBytes(it.groupValues[1], it.groupValues[2]) }
            ?: s.behaviorHints?.videoSize
        val seeders = seedersRegex.find(all)?.groupValues?.get(1)?.toIntOrNull()
        val languages = languagesOf(all, lower)
        val service = when {
            Regex("""\bTB\b|torbox""", RegexOption.IGNORE_CASE).containsMatchIn(name) -> "TB"
            Regex("""\bRD\b|real-?debrid""", RegexOption.IGNORE_CASE).containsMatchIn(name) -> "RD"
            else -> addon.mode?.takeIf { it != DebridMode.TORRENT }?.tag
        }
        val cached: Boolean? = when {
            s.url == null -> null
            addon.mode == DebridMode.TORRENT -> null
            "+]" in name || "⚡" in name || "cached" in name.lowercase() -> true
            "download" in name.lowercase() || "⬇" in name || "⏳" in name -> false
            else -> null
        }
        val source = sourceRegex.find(body)?.groupValues?.get(1)
        val title = s.behaviorHints?.filename
            ?: s.title?.lineSequence()?.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: s.description?.lineSequence()?.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: name.ifBlank { addon.name }
        val magnet = s.infoHash?.let { hash -> magnetOf(hash, title, s.sources) }
        return ParsedStream(
            addon = addon,
            title = title.trim(),
            details = body.lines().drop(1).joinToString("  ").trim(),
            resolution = resolution,
            visual = visual,
            codec = codec,
            audio = audio,
            sizeBytes = sizeBytes,
            seeders = seeders,
            languages = languages,
            cached = cached,
            service = service,
            source = source,
            url = s.url,
            magnet = magnet,
            fileIdx = s.fileIdx,
        )
    }

    fun languagesOf(text: String, lower: String = text.lowercase()): List<String> = buildList {
        if ("🇲🇽" in text || Regex("""\blatino\b|\blat\b|latam|spanish\W?latin|es-la|español latino|castellano latino""").containsMatchIn(lower)) add("Latino")
        if ("🇪🇸" in text || Regex("""castellano|\bspanish\b|español|\bspa\b|\besp\b|es-es""").containsMatchIn(lower)) add("Español")
        if ("🇺🇸" in text || "🇬🇧" in text || Regex("""\benglish\b|\beng\b""").containsMatchIn(lower)) add("Inglés")
        if (Regex("""\bdual\b|\bmulti\b""").containsMatchIn(lower)) add("Dual")
    }

    fun magnetOf(hash: String, name: String, sources: List<String>): String {
        val trackers = sources.filter { it.startsWith("tracker:") }.map { it.removePrefix("tracker:") }
        return buildString {
            append("magnet:?xt=urn:btih:").append(hash)
            append("&dn=").append(URLEncoder.encode(name, "UTF-8"))
            trackers.take(10).forEach { append("&tr=").append(URLEncoder.encode(it, "UTF-8")) }
        }
    }

    private fun toBytes(number: String, unit: String): Long? {
        val n = number.replace(',', '.').toDoubleOrNull() ?: return null
        val mult = when (unit.uppercase()) {
            "TB" -> 1L shl 40
            "GB", "GIB" -> 1L shl 30
            "MB", "MIB" -> 1L shl 20
            else -> 1L
        }
        return (n * mult).toLong()
    }
}
