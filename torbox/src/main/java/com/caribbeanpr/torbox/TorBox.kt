package com.caribbeanpr.torbox

import com.caribbeanpr.core.Network
import com.caribbeanpr.core.Outcome
import com.caribbeanpr.core.UserFacingException
import com.caribbeanpr.core.outcome
import com.caribbeanpr.core.security.SecureStore
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Query

// ---------- Modelos (https://api-docs.torbox.app) ----------

@Serializable
data class TbResponse<T>(
    val success: Boolean = false,
    val detail: String? = null,
    val error: String? = null,
    val data: T? = null,
)

@Serializable
data class TbUser(
    val id: Long? = null,
    val email: String? = null,
    val plan: Int? = null,
    @SerialName("premium_expires_at") val premiumExpiresAt: String? = null,
) {
    val planName: String
        get() = when (plan) {
            0 -> "Gratis"
            1 -> "Essential"
            2 -> "Pro"
            3 -> "Standard"
            else -> "Plan ${plan ?: "?"}"
        }
}

@Serializable
data class TbFile(
    val id: Long,
    val name: String? = null,
    @SerialName("short_name") val shortName: String? = null,
    val size: Long = 0,
    val mimetype: String? = null,
) {
    val displayName: String get() = shortName ?: name?.substringAfterLast('/') ?: "Archivo $id"
    val isVideo: Boolean
        get() = mimetype?.startsWith("video") == true ||
            displayName.substringAfterLast('.').lowercase() in setOf("mkv", "mp4", "avi", "m4v", "ts", "webm", "mov")
}

@Serializable
data class TbTorrent(
    val id: Long,
    val name: String? = null,
    val size: Long = 0,
    val progress: Double = 0.0,
    @SerialName("download_state") val downloadState: String? = null,
    @SerialName("download_finished") val downloadFinished: Boolean = false,
    val files: List<TbFile> = emptyList(),
)

@Serializable
data class TbControl(
    @SerialName("torrent_id") val torrentId: Long,
    val operation: String,
)

interface TorBoxApi {
    @GET("user/me")
    suspend fun me(): TbResponse<TbUser>

    @GET("torrents/mylist")
    suspend fun myList(@Query("bypass_cache") bypassCache: Boolean = true): TbResponse<List<TbTorrent>>

    @GET("torrents/requestdl")
    suspend fun requestDownload(
        @Query("token") token: String,
        @Query("torrent_id") torrentId: Long,
        @Query("file_id") fileId: Long,
    ): TbResponse<String>

    @Multipart
    @POST("torrents/createtorrent")
    suspend fun createTorrent(@Part("magnet") magnet: RequestBody): TbResponse<JsonElement>

    @POST("torrents/controltorrent")
    suspend fun control(@Body body: TbControl): TbResponse<JsonElement>
}

/** Módulo TorBox: la API key se guarda cifrada y solo viaja en la cabecera Authorization (y en requestdl, que la exige). */
class TorBoxRepository(private val secure: SecureStore, baseClient: OkHttpClient) {
    private val client = baseClient.newBuilder()
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("Authorization", "Bearer ${key()}").build())
        }
        .build()

    private val api = Network.retrofit("https://api.torbox.app/v1/api/", client).create(TorBoxApi::class.java)

    private fun key() = secure.get(SecureStore.Keys.TORBOX).orEmpty()

    fun hasKey() = key().isNotBlank()

    fun saveKey(key: String?) = secure.put(SecureStore.Keys.TORBOX, key?.trim())

    suspend fun account(): Outcome<TbUser> = outcome("torbox.account") {
        requireKey()
        api.me().dataOrThrow()
    }

    suspend fun torrents(): Outcome<List<TbTorrent>> = outcome("torbox.list") {
        requireKey()
        val r = api.myList()
        if (!r.success) throw UserFacingException(r.detail ?: r.error ?: "TorBox no respondió")
        r.data.orEmpty()
    }

    suspend fun streamUrl(torrentId: Long, fileId: Long): Outcome<String> = outcome("torbox.requestdl") {
        requireKey()
        api.requestDownload(key(), torrentId, fileId).dataOrThrow()
    }

    suspend fun addMagnet(magnet: String): Outcome<Unit> = outcome("torbox.add") {
        requireKey()
        val clean = magnet.trim()
        if (!clean.startsWith("magnet:?")) throw UserFacingException("Pega un enlace magnet válido (magnet:?...)")
        val r = api.createTorrent(clean.toRequestBody("text/plain".toMediaType()))
        if (!r.success) throw UserFacingException(r.detail ?: r.error ?: "No se pudo añadir")
    }

    suspend fun delete(torrentId: Long): Outcome<Unit> = outcome("torbox.delete") {
        requireKey()
        val r = api.control(TbControl(torrentId, "delete"))
        if (!r.success) throw UserFacingException(r.detail ?: r.error ?: "No se pudo eliminar")
    }

    private fun requireKey() {
        if (!hasKey()) throw UserFacingException("Configura tu API key de TorBox en Ajustes › Cuentas")
    }

    private fun <T> TbResponse<T>.dataOrThrow(): T {
        val value = data
        if (!success || value == null) throw UserFacingException(detail ?: error ?: "TorBox no devolvió datos")
        return value
    }
}
