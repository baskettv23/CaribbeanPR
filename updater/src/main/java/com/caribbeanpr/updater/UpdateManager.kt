package com.caribbeanpr.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.caribbeanpr.core.ErrorLog
import com.caribbeanpr.core.Network
import com.caribbeanpr.core.Outcome
import com.caribbeanpr.core.UserFacingException
import com.caribbeanpr.core.friendlyMessage
import com.caribbeanpr.core.outcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.HttpException
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Path
import java.io.File
import java.security.MessageDigest

@Serializable
data class GhAsset(
    val name: String,
    val size: Long = 0,
    @SerialName("browser_download_url") val downloadUrl: String,
    val digest: String? = null,
)

@Serializable
data class GhRelease(
    @SerialName("tag_name") val tagName: String,
    val name: String? = null,
    val body: String? = null,
    @SerialName("published_at") val publishedAt: String? = null,
    val assets: List<GhAsset> = emptyList(),
)

interface GitHubApi {
    @Headers("Accept: application/vnd.github+json")
    @GET("repos/{owner}/{repo}/releases/latest")
    suspend fun latest(@Path("owner") owner: String, @Path("repo") repo: String): GhRelease
}

data class UpdateInfo(
    val version: String,
    val installedVersion: String,
    val notes: String,
    val sizeBytes: Long,
    val apkUrl: String,
    val sha256: String?,
    val publishedAt: String?,
    val isNewer: Boolean,
)

sealed interface DownloadState {
    data class Progress(val fraction: Float, val downloaded: Long, val total: Long) : DownloadState
    data class Ready(val file: File) : DownloadState
    data class Failed(val message: String) : DownloadState
}

/**
 * Actualizador desde GitHub Releases: consulta la última versión, compara, descarga,
 * verifica SHA-256 y paquete, y abre el instalador del sistema (siempre con confirmación).
 */
class UpdateManager(
    private val context: Context,
    private val http: OkHttpClient,
    repository: String,
    private val installedVersion: String,
) {
    private val owner = repository.substringBefore('/')
    private val repo = repository.substringAfter('/')
    private val api = Network.retrofit("https://api.github.com/", http).create(GitHubApi::class.java)

    val repositoryUrl = "https://github.com/$repository"

    suspend fun check(): Outcome<UpdateInfo> = outcome("updater.check") {
        val release = try {
            api.latest(owner, repo)
        } catch (e: HttpException) {
            if (e.code() == 404) throw UserFacingException("Todavía no hay versiones publicadas en GitHub")
            throw e
        }
        val apk = release.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
            ?: throw UserFacingException("La última versión no incluye un APK")
        val sha = apk.digest?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
            ?: release.assets.firstOrNull { it.name.equals(apk.name + ".sha256", ignoreCase = true) }
                ?.let { fetchText(it.downloadUrl).trim().split(Regex("\\s+")).firstOrNull() }
        val remote = release.tagName.trimStart('v', 'V')
        UpdateInfo(
            version = remote,
            installedVersion = installedVersion,
            notes = release.body?.trim()?.ifEmpty { null } ?: "Sin notas de versión",
            sizeBytes = apk.size,
            apkUrl = apk.downloadUrl,
            sha256 = sha?.lowercase(),
            publishedAt = release.publishedAt?.take(10),
            isNewer = VersionComparator.compare(remote, installedVersion) > 0,
        )
    }

    fun download(info: UpdateInfo): Flow<DownloadState> = flow {
        val expected = info.sha256 ?: throw UserFacingException("La versión no trae huella SHA-256; no se puede verificar")
        val dir = File(context.cacheDir, "updates").apply {
            mkdirs()
            listFiles()?.forEach { it.delete() }
        }
        val out = File(dir, "CaribbeanPR-${info.version}.apk")
        val digest = MessageDigest.getInstance("SHA-256")
        http.newCall(Request.Builder().url(info.apkUrl).build()).execute().use { response ->
            if (!response.isSuccessful) throw UserFacingException("La descarga falló (${response.code})")
            val body = response.body ?: throw UserFacingException("Descarga vacía")
            val total = body.contentLength().takeIf { it > 0 } ?: info.sizeBytes
            body.byteStream().use { input ->
                out.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    var lastEmit = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        done += read
                        if (done - lastEmit >= 256 * 1024) {
                            lastEmit = done
                            emit(DownloadState.Progress(if (total > 0) done.toFloat() / total else 0f, done, total))
                        }
                    }
                    emit(DownloadState.Progress(1f, done, total))
                }
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (!actual.equals(expected, ignoreCase = true)) {
            out.delete()
            throw UserFacingException("La verificación de integridad falló. El archivo se descartó.")
        }
        val pkg = context.packageManager.getPackageArchiveInfo(out.path, 0)?.packageName
        if (pkg != null && pkg != context.packageName) {
            out.delete()
            throw UserFacingException("El APK descargado no corresponde a esta aplicación")
        }
        emit(DownloadState.Ready(out))
    }.catch { e ->
        if (e is CancellationException) throw e
        ErrorLog.record("updater.download", e)
        emit(DownloadState.Failed(friendlyMessage(e)))
    }.flowOn(Dispatchers.IO)

    /** En Android 8+ hace falta permitir "instalar apps desconocidas" para esta app. */
    fun needsInstallPermission(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()

    fun installPermissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Abre el instalador del sistema: Android siempre pide confirmación al usuario. */
    fun installIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun clearDownloads() {
        File(context.cacheDir, "updates").deleteRecursively()
    }

    private suspend fun fetchText(url: String): String = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw UserFacingException("No se pudo leer la huella SHA-256")
            r.body?.string().orEmpty()
        }
    }
}

object VersionComparator {
    /** Compara versiones tipo "1.0.12" (ignora "v" inicial y sufijos como "-beta"). */
    fun compare(a: String, b: String): Int {
        val pa = parts(a)
        val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val diff = pa.getOrElse(i) { 0 } - pb.getOrElse(i) { 0 }
            if (diff != 0) return diff.coerceIn(-1, 1)
        }
        return 0
    }

    private fun parts(v: String): List<Int> =
        v.trim().trimStart('v', 'V').substringBefore('-').substringBefore(' ')
            .split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
}
