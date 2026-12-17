package com.caribbeanpr.realdebrid

import com.caribbeanpr.core.ErrorLog
import com.caribbeanpr.core.Network
import com.caribbeanpr.core.Outcome
import com.caribbeanpr.core.UserFacingException
import com.caribbeanpr.core.outcome
import com.caribbeanpr.core.security.SecureStore
import kotlinx.coroutines.delay
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.HttpException
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

// ---------- Modelos (https://api.real-debrid.com) ----------

@Serializable
data class RdDeviceCode(
    @SerialName("device_code") val deviceCode: String,
    @SerialName("user_code") val userCode: String,
    val interval: Int = 5,
    @SerialName("expires_in") val expiresIn: Int = 600,
    @SerialName("verification_url") val verificationUrl: String = "https://real-debrid.com/device",
)

@Serializable
data class RdCredentials(
    @SerialName("client_id") val clientId: String? = null,
    @SerialName("client_secret") val clientSecret: String? = null,
)

@Serializable
data class RdToken(
    @SerialName("access_token") val accessToken: String,
    @SerialName("expires_in") val expiresIn: Long = 3600,
    @SerialName("refresh_token") val refreshToken: String? = null,
)

@Serializable
data class RdUser(
    val username: String? = null,
    val email: String? = null,
    val points: Long? = null,
    val type: String? = null,
    val expiration: String? = null,
)

@Serializable
data class RdTorrent(
    val id: String,
    val filename: String? = null,
    val bytes: Long = 0,
    val progress: Double = 0.0,
    val status: String? = null,
    val links: List<String> = emptyList(),
)

@Serializable
data class RdFile(val id: Int, val path: String? = null, val bytes: Long = 0, val selected: Int = 0)

@Serializable
data class RdTorrentInfo(
    val id: String,
    val filename: String? = null,
    val status: String? = null,
    val files: List<RdFile> = emptyList(),
    val links: List<String> = emptyList(),
)

@Serializable
data class RdUnrestricted(
    val filename: String? = null,
    val filesize: Long? = null,
    val download: String,
    val mimeType: String? = null,
    val streamable: Int? = null,
)

@Serializable
data class RdDownload(
    val id: String,
    val filename: String? = null,
    val filesize: Long? = null,
    val link: String? = null,
    val download: String,
)

interface RdOAuthApi {
    @GET("oauth/v2/device/code")
    suspend fun deviceCode(@Query("client_id") clientId: String, @Query("new_credentials") newCredentials: String = "yes"): RdDeviceCode

    @GET("oauth/v2/device/credentials")
    suspend fun credentials(@Query("client_id") clientId: String, @Query("code") deviceCode: String): RdCredentials

    @FormUrlEncoded
    @POST("oauth/v2/token")
    suspend fun token(
        @Field("client_id") clientId: String,
        @Field("client_secret") clientSecret: String,
        @Field("code") code: String,
        @Field("grant_type") grantType: String,
    ): RdToken
}

interface RdApi {
    @GET("rest/1.0/user")
    suspend fun user(): RdUser

    @GET("rest/1.0/torrents")
    suspend fun torrents(@Query("limit") limit: Int = 100): List<RdTorrent>

    @GET("rest/1.0/torrents/info/{id}")
    suspend fun torrentInfo(@Path("id") id: String): RdTorrentInfo

    @FormUrlEncoded
    @POST("rest/1.0/unrestrict/link")
    suspend fun unrestrict(@Field("link") link: String): RdUnrestricted

    @GET("rest/1.0/downloads")
    suspend fun downloads(@Query("limit") limit: Int = 100): List<RdDownload>
}

/**
 * Módulo Real-Debrid. Dos modos: OAuth por código de dispositivo (con renovación
 * automática del token) o token privado de la API. Todo se guarda cifrado.
 */
class RealDebridRepository(private val secure: SecureStore, private val baseClient: OkHttpClient) {
    private val oauth = Network.retrofit(BASE, baseClient).create(RdOAuthApi::class.java)
    private val refreshLock = Any()

    private val authedClient = baseClient.newBuilder()
        .addInterceptor { chain ->
            if (isOAuth() && expiresSoon()) refreshBlocking()
            val request = chain.request().newBuilder().header("Authorization", "Bearer ${access()}").build()
            val response = chain.proceed(request)
            if (response.code == 401 && isOAuth() && refreshBlocking()) {
                response.close()
                chain.proceed(request.newBuilder().header("Authorization", "Bearer ${access()}").build())
            } else {
                response
            }
        }
        .build()

    private val api = Network.retrofit(BASE, authedClient).create(RdApi::class.java)

    fun isConnected() = access().isNotBlank()
    fun mode(): String = secure.get(SecureStore.Keys.RD_MODE) ?: "none"

    fun savePrivateToken(token: String) {
        disconnect()
        secure.put(SecureStore.Keys.RD_ACCESS, token.trim())
        secure.put(SecureStore.Keys.RD_MODE, MODE_TOKEN)
    }

    fun disconnect() {
        listOf(
            SecureStore.Keys.RD_ACCESS, SecureStore.Keys.RD_REFRESH, SecureStore.Keys.RD_CLIENT_ID,
            SecureStore.Keys.RD_CLIENT_SECRET, SecureStore.Keys.RD_EXPIRES_AT, SecureStore.Keys.RD_MODE,
        ).forEach { secure.put(it, null) }
    }

    suspend fun startDeviceLogin(): Outcome<RdDeviceCode> = outcome("rd.device") { oauth.deviceCode(CLIENT_ID) }

    /** Espera a que el usuario apruebe el código en real-debrid.com/device y guarda los tokens. */
    suspend fun completeDeviceLogin(code: RdDeviceCode): Outcome<Unit> = outcome("rd.device.poll") {
        val deadline = System.currentTimeMillis() + code.expiresIn * 1000L
        var clientId: String? = null
        var clientSecret: String? = null
        while (clientId == null || clientSecret == null) {
            if (System.currentTimeMillis() > deadline) throw UserFacingException("El código expiró. Inténtalo de nuevo.")
            delay(code.interval.coerceAtLeast(3) * 1000L)
            try {
                val creds = oauth.credentials(CLIENT_ID, code.deviceCode)
                clientId = creds.clientId
                clientSecret = creds.clientSecret
            } catch (e: HttpException) {
                // Todavía no aprobado: seguimos esperando.
            }
        }
        val id = clientId ?: throw UserFacingException("Real-Debrid no devolvió credenciales")
        val secret = clientSecret ?: throw UserFacingException("Real-Debrid no devolvió credenciales")
        val token = oauth.token(id, secret, code.deviceCode, DEVICE_GRANT)
        disconnect()
        secure.put(SecureStore.Keys.RD_CLIENT_ID, id)
        secure.put(SecureStore.Keys.RD_CLIENT_SECRET, secret)
        saveToken(token)
        secure.put(SecureStore.Keys.RD_MODE, MODE_OAUTH)
    }

    suspend fun user(): Outcome<RdUser> = outcome("rd.user") { requireConnected(); api.user() }
    suspend fun torrents(): Outcome<List<RdTorrent>> = outcome("rd.torrents") { requireConnected(); api.torrents() }
    suspend fun torrentInfo(id: String): Outcome<RdTorrentInfo> = outcome("rd.info") { requireConnected(); api.torrentInfo(id) }
    suspend fun downloads(): Outcome<List<RdDownload>> = outcome("rd.downloads") { requireConnected(); api.downloads() }

    suspend fun unrestrict(link: String): Outcome<RdUnrestricted> = outcome("rd.unrestrict") {
        requireConnected()
        val clean = link.trim()
        if (!clean.startsWith("http")) throw UserFacingException("Pega un enlace válido (http...)")
        api.unrestrict(clean)
    }

    private fun requireConnected() {
        if (!isConnected()) throw UserFacingException("Conecta Real-Debrid en Ajustes › Cuentas")
    }

    private fun access() = secure.get(SecureStore.Keys.RD_ACCESS).orEmpty()
    private fun isOAuth() = mode() == MODE_OAUTH
    private fun expiresSoon(): Boolean {
        val expiresAt = secure.get(SecureStore.Keys.RD_EXPIRES_AT)?.toLongOrNull() ?: return false
        return System.currentTimeMillis() > expiresAt - 60_000
    }

    private fun saveToken(token: RdToken) {
        secure.put(SecureStore.Keys.RD_ACCESS, token.accessToken)
        token.refreshToken?.let { secure.put(SecureStore.Keys.RD_REFRESH, it) }
        secure.put(SecureStore.Keys.RD_EXPIRES_AT, (System.currentTimeMillis() + token.expiresIn * 1000).toString())
    }

    /** Renueva el token OAuth (llamada síncrona dentro del interceptor). */
    private fun refreshBlocking(): Boolean {
        synchronized(refreshLock) {
            val clientId = secure.get(SecureStore.Keys.RD_CLIENT_ID) ?: return false
            val clientSecret = secure.get(SecureStore.Keys.RD_CLIENT_SECRET) ?: return false
            val refresh = secure.get(SecureStore.Keys.RD_REFRESH) ?: return false
            return try {
                val body = FormBody.Builder()
                    .add("client_id", clientId)
                    .add("client_secret", clientSecret)
                    .add("code", refresh)
                    .add("grant_type", DEVICE_GRANT)
                    .build()
                val request = Request.Builder().url(BASE + "oauth/v2/token").post(body).build()
                baseClient.newCall(request).execute().use { r ->
                    if (r.isSuccessful) {
                        saveToken(Network.json.decodeFromString(RdToken.serializer(), r.body?.string().orEmpty()))
                        true
                    } else {
                        false
                    }
                }
            } catch (e: Exception) {
                ErrorLog.record("rd.refresh", e)
                false
            }
        }
    }

    companion object {
        private const val BASE = "https://api.real-debrid.com/"
        /** client_id público para aplicaciones de código abierto, según la documentación de Real-Debrid. */
        private const val CLIENT_ID = "X245A4XAIBGVM"
        private const val DEVICE_GRANT = "http://oauth.net/grant_type/device/1.0"
        const val MODE_OAUTH = "oauth"
        const val MODE_TOKEN = "token"
    }
}
