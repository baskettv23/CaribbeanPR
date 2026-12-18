package com.caribbeanpr.addons

import com.caribbeanpr.core.Network
import com.caribbeanpr.core.Outcome
import com.caribbeanpr.core.UserFacingException
import com.caribbeanpr.core.friendlyMessage
import com.caribbeanpr.core.outcome
import com.caribbeanpr.core.security.SecureStore
import com.caribbeanpr.core.settings.SettingsKeys
import com.caribbeanpr.core.settings.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Resultado de un addon para un título. */
data class AddonResult(val addon: ConfiguredAddon, val streams: List<ParsedStream>, val error: String?)

/**
 * Área de addons: Torrentio, Comet y Magnetar (cada uno con TorBox, Real-Debrid y solo
 * torrents, todos en latino) más addons propios por URL. Usa las claves que el usuario
 * guardó en Cuentas; las URL con claves nunca se guardan en texto plano.
 */
class AddonRepository(
    private val secure: SecureStore,
    private val settings: SettingsRepository,
    baseClient: OkHttpClient,
) {
    private val http = baseClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun keyFor(mode: DebridMode): String? = when (mode) {
        DebridMode.TORBOX -> secure.get(SecureStore.Keys.TORBOX)
        DebridMode.REALDEBRID -> secure.get(SecureStore.Keys.RD_ACCESS)
        DebridMode.TORRENT -> null
    }?.takeIf { it.isNotBlank() }

    fun presets(): List<ConfiguredAddon> = AddonId.values().flatMap { addon ->
        DebridMode.values().map { mode ->
            val key = keyFor(mode)
            val ready = mode == DebridMode.TORRENT || key != null
            ConfiguredAddon(
                id = "${addon.name}:${mode.name}",
                name = "${addon.label} · ${mode.label}",
                addon = addon,
                mode = mode,
                baseUrl = if (ready) AddonUrls.build(addon, mode, key) else AddonUrls.build(addon, mode, ""),
                color = addon.color,
                ready = ready,
                missing = if (ready) null else "Añade tu clave de ${mode.label} en Ajustes › Cuentas",
            )
        }
    }

    fun customAddons(): List<ConfiguredAddon> = customUrls().mapIndexed { i, url ->
        ConfiguredAddon(
            id = "custom:$url",
            name = "Addon propio ${i + 1} · " + (url.substringAfter("://").substringBefore('/')),
            addon = null,
            mode = null,
            baseUrl = url,
            color = 0xFF78909C,
            ready = true,
            missing = null,
        )
    }

    fun all(): List<ConfiguredAddon> = presets() + customAddons()

    /** Muestra la URL sin las claves. */
    fun maskedUrl(addon: ConfiguredAddon): String =
        AddonUrls.mask(addon.manifestUrl, listOf(keyFor(DebridMode.TORBOX), keyFor(DebridMode.REALDEBRID)))

    suspend fun setEnabled(id: String, enabled: Boolean) {
        val current = settings.current().disabledAddons
        settings.set(SettingsKeys.DISABLED_ADDONS, if (enabled) current - id else current + id)
    }

    suspend fun addCustom(manifestUrl: String): Outcome<AddonManifest> = outcome("addons.add") {
        val clean = manifestUrl.trim().replace("stremio://", "https://")
        if (!clean.startsWith("http")) throw UserFacingException("Pega la URL del manifest (https://…/manifest.json)")
        val base = clean.removeSuffix("/").removeSuffix("/manifest.json")
        val manifest = fetchManifest(base)
        secure.put(SecureStore.Keys.CUSTOM_ADDONS, (customUrls() + base).distinct().joinToString("\n"))
        manifest
    }

    fun removeCustom(baseUrl: String) {
        secure.put(SecureStore.Keys.CUSTOM_ADDONS, customUrls().filter { it != baseUrl }.joinToString("\n").ifEmpty { null })
    }

    suspend fun test(addon: ConfiguredAddon): Outcome<AddonManifest> = outcome("addons.test") {
        if (!addon.ready) throw UserFacingException(addon.missing ?: "No está listo")
        fetchManifest(addon.baseUrl)
    }

    /**
     * Pide fuentes a todos los addons activos en paralelo y emite cada resultado en
     * cuanto llega. [type] es "movie" o "series"; [id] es "tt123" o "tt123:1:2".
     */
    fun streams(type: String, id: String): Flow<AddonResult> = channelFlow {
        val s = settings.current()
        val active = all().filter { it.ready && it.id !in s.disabledAddons }
        if (active.isEmpty()) {
            send(AddonResult(ConfiguredAddon("none", "Addons", null, null, "", 0xFF78909C, false, null), emptyList(), "No hay addons activos. Actívalos en la sección Addons."))
            return@channelFlow
        }
        val maxBytes = if (s.maxStreamSizeGb > 0) s.maxStreamSizeGb * (1L shl 30) else Long.MAX_VALUE
        active.forEach { addon ->
            launch {
                val result = try {
                    val raw = fetchStreams(addon.baseUrl, type, id)
                    val parsed = raw.map { StreamParser.parse(addon, it) }
                        .filter { it.url != null || it.magnet != null }
                        .filter { (it.sizeBytes ?: 0) <= maxBytes }
                    AddonResult(addon, parsed, null)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    AddonResult(addon, emptyList(), friendlyMessage(e))
                }
                send(result)
            }
        }
    }

    private suspend fun fetchManifest(base: String): AddonManifest = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url("$base/manifest.json").build()).execute().use { r ->
            if (!r.isSuccessful) throw UserFacingException("El addon respondió ${r.code}")
            Network.json.decodeFromString(AddonManifest.serializer(), r.body?.string().orEmpty())
        }
    }

    private suspend fun fetchStreams(base: String, type: String, id: String): List<AddonStream> = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url("$base/stream/$type/$id.json").build()).execute().use { r ->
            if (!r.isSuccessful) throw UserFacingException("Respondió ${r.code}")
            Network.json.decodeFromString(StreamsResponse.serializer(), r.body?.string().orEmpty()).streams
        }
    }

    private fun customUrls(): List<String> =
        secure.get(SecureStore.Keys.CUSTOM_ADDONS)?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
}
