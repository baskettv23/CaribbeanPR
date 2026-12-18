package com.caribbeanpr.addons

import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Addons de fuentes incluidos. Cada uno se ofrece con TorBox, con Real-Debrid y solo torrents. */
enum class AddonId(val label: String, val color: Long, val host: String) {
    TORRENTIO("Torrentio", 0xFF1FC8A0, "https://torrentio.strem.fun"),
    COMET("Comet", 0xFFFF8A3D, "https://comet.elfhosted.com"),
    MAGNETAR("Magnetar", 0xFFB06CFF, "https://7e2a912be9c9-magnetar.baby-beamup.club"),
}

enum class DebridMode(val label: String, val tag: String, val color: Long) {
    TORBOX("TorBox", "TB", 0xFF7C4DFF),
    REALDEBRID("Real-Debrid", "RD", 0xFF2E7D32),
    TORRENT("Solo torrents", "P2P", 0xFFE53935),
}

/** Un addon listo (o no) para consultar. [baseUrl] no incluye "/manifest.json". */
data class ConfiguredAddon(
    val id: String,
    val name: String,
    val addon: AddonId?,
    val mode: DebridMode?,
    val baseUrl: String,
    val color: Long,
    val ready: Boolean,
    val missing: String?,
) {
    val manifestUrl: String get() = "$baseUrl/manifest.json"
}

/**
 * Construye las URL de configuración de cada addon, siempre con prioridad al
 * español latino. Formatos tomados del código fuente de cada proyecto:
 * - Torrentio: pares clave=valor separados por "|" (language, qualityfilter, sort, torbox/realdebrid).
 * - Comet: JSON en base64 (debridServices, enableTorrent, languages.preferred).
 * - Magnetar: JSON en base64url (languages, sort, limit, region, debrid[{s,k}]).
 */
object AddonUrls {

    fun build(addon: AddonId, mode: DebridMode, key: String?): String = when (addon) {
        AddonId.TORRENTIO -> torrentio(mode, key)
        AddonId.COMET -> comet(mode, key)
        AddonId.MAGNETAR -> magnetar(mode, key)
    }

    fun torrentio(mode: DebridMode, key: String?): String {
        val parts = mutableListOf("sort=qualitysize", "language=latino,spanish", "qualityfilter=scr,cam")
        when (mode) {
            DebridMode.TORBOX -> parts += "torbox=${key.orEmpty()}"
            DebridMode.REALDEBRID -> parts += "realdebrid=${key.orEmpty()}"
            DebridMode.TORRENT -> Unit
        }
        return AddonId.TORRENTIO.host + "/" + parts.joinToString("|")
    }

    fun cometJson(mode: DebridMode, key: String?): String = buildJsonObject {
        put("maxResultsPerResolution", 0)
        put("maxSize", 0)
        put("cachedOnly", false)
        put("removeTrash", true)
        putJsonArray("resultFormat") { add("all") }
        putJsonArray("debridServices") {
            val service = when (mode) {
                DebridMode.TORBOX -> "torbox"
                DebridMode.REALDEBRID -> "realdebrid"
                DebridMode.TORRENT -> null
            }
            if (service != null) addJsonObject {
                put("service", service)
                put("apiKey", key.orEmpty())
            }
        }
        put("enableTorrent", mode == DebridMode.TORRENT)
        put("deduplicateStreams", true)
        put("scrapeDebridAccountTorrents", false)
        put("debridStreamProxyPassword", "")
        putJsonObject("languages") {
            putJsonArray("required") {}
            putJsonArray("allowed") {}
            putJsonArray("exclude") {}
            putJsonArray("preferred") {
                add("la")
                add("es")
            }
        }
    }.toString()

    fun comet(mode: DebridMode, key: String?): String {
        // Comet usa base64 estándar; se evita "/" (rompería la ruta) añadiendo espacios al JSON.
        var json = cometJson(mode, key)
        var encoded = Base64Codec.encode(json.encodeToByteArray(), urlSafe = false, padding = true)
        var tries = 0
        while ('/' in encoded && tries < 8) {
            json += " "
            encoded = Base64Codec.encode(json.encodeToByteArray(), urlSafe = false, padding = true)
            tries++
        }
        return AddonId.COMET.host + "/" + encoded
    }

    fun magnetarJson(mode: DebridMode, key: String?): String = buildJsonObject {
        putJsonArray("qualities") {
            add("2160p")
            add("1080p")
            add("720p")
            add("other")
        }
        putJsonArray("languages") {
            add("latino")
            add("espanol")
        }
        put("languageVersion", 2)
        put("sort", "quality")
        put("limit", 50)
        put("region", "PR")
        val service = when (mode) {
            DebridMode.TORBOX -> "torbox"
            DebridMode.REALDEBRID -> "realdebrid"
            DebridMode.TORRENT -> null
        }
        if (service != null) putJsonArray("debrid") {
            addJsonObject {
                put("s", service)
                put("k", key.orEmpty())
            }
        }
    }.toString()

    fun magnetar(mode: DebridMode, key: String?): String =
        AddonId.MAGNETAR.host + "/" + Base64Codec.encode(magnetarJson(mode, key).encodeToByteArray(), urlSafe = true, padding = false)

    /** Oculta claves para mostrarlas en pantalla. */
    fun mask(url: String, secrets: List<String?>): String =
        secrets.filterNotNull().filter { it.length >= 4 }.fold(url) { acc, s -> acc.replace(s, "••••" + s.takeLast(3)) }
}

/** Base64 propio (también funciona en pruebas unitarias, sin depender de Android). */
object Base64Codec {
    private const val STD = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private const val URL = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    fun encode(data: ByteArray, urlSafe: Boolean, padding: Boolean): String {
        val table = if (urlSafe) URL else STD
        val out = StringBuilder((data.size + 2) / 3 * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xff
            val b1 = if (i + 1 < data.size) data[i + 1].toInt() and 0xff else -1
            val b2 = if (i + 2 < data.size) data[i + 2].toInt() and 0xff else -1
            out.append(table[b0 shr 2])
            out.append(table[((b0 and 0x03) shl 4) or (if (b1 >= 0) b1 shr 4 else 0)])
            if (b1 >= 0) out.append(table[((b1 and 0x0f) shl 2) or (if (b2 >= 0) b2 shr 6 else 0)]) else if (padding) out.append('=')
            if (b2 >= 0) out.append(table[b2 and 0x3f]) else if (padding) out.append('=')
            i += 3
        }
        return out.toString()
    }
}
