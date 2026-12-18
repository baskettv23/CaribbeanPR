package com.caribbeanpr.torrent

import android.content.Context
import com.caribbeanpr.core.ErrorLog
import com.caribbeanpr.core.UserFacingException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionHandle
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import java.io.File
import kotlin.coroutines.coroutineContext

/** Estado que se muestra mientras se prepara un torrent. */
data class TorrentProgress(
    val stage: String,
    val buffered: Float,
    val peers: Int,
    val speedBytes: Int,
)

/** Archivo de un torrent que se está reproduciendo. */
class TorrentStream internal constructor(
    val handle: TorrentHandle,
    val file: File,
    val name: String,
    val fileSize: Long,
    val fileOffset: Long,
    val pieceLength: Int,
    val totalPieces: Int,
)

/**
 * Motor de torrents dentro de la app (libtorrent vía libtorrent4j): descarga en orden,
 * prioriza las piezas que el reproductor necesita y las sirve en un servidor HTTP local
 * (127.0.0.1) para que ExoPlayer las reproduzca sin apps externas. Al cerrar el
 * reproductor se detiene y borra lo descargado.
 */
object TorrentEngine {
    private val lock = Any()
    private var session: SessionManager? = null
    private var server: LocalStreamServer? = null

    @Volatile
    var current: TorrentStream? = null
        private set

    val isActive: Boolean get() = current != null

    private val videoExtensions = setOf("mkv", "mp4", "avi", "m4v", "ts", "webm", "mov", "wmv", "mpg", "mpeg", "m2ts")

    private fun session(): SessionManager = synchronized(lock) {
        session?.takeIf { it.isRunning } ?: SessionManager(false).also { sm ->
            val settings = SettingsPack()
                .connectionsLimit(200)
                .activeDownloads(2)
                .uploadRateLimit(150 * 1024)
            sm.start(SessionParams(settings))
            session = sm
        }
    }

    private fun server(): LocalStreamServer = synchronized(lock) {
        server ?: LocalStreamServer { current }.also {
            it.start()
            server = it
        }
    }

    /** Carpeta con más espacio libre entre la caché interna y la externa. */
    private fun downloadDir(context: Context): File {
        val candidates = listOfNotNull(context.externalCacheDir, context.cacheDir).map { File(it, "torrents") }
        return candidates.maxByOrNull { (it.parentFile ?: it).usableSpace }!!.apply { mkdirs() }
    }

    /**
     * Prepara el torrent y devuelve la URL local para el reproductor. [fileIdx] es el
     * archivo que indicó el addon; si falta, se elige el video más grande.
     */
    suspend fun prepare(
        context: Context,
        magnet: String,
        fileIdx: Int?,
        onProgress: (TorrentProgress) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        stop()
        val sm = session()
        val dir = downloadDir(context)
        onProgress(TorrentProgress("Buscando el torrent en la red…", 0f, 0, 0))
        val data = sm.fetchMagnet(magnet, 90, dir)
            ?: throw UserFacingException("No se encontraron pares para este torrent. Prueba otra fuente con más seeders.")
        coroutineContext.ensureActive()
        val info = TorrentInfo.bdecode(data)
        val files = info.files()
        val index = fileIdx?.takeIf { it in 0 until files.numFiles() }
            ?: (0 until files.numFiles())
                .filter { files.fileName(it).substringAfterLast('.').lowercase() in videoExtensions }
                .maxByOrNull { files.fileSize(it) }
            ?: (0 until files.numFiles()).maxByOrNull { files.fileSize(it) }
            ?: throw UserFacingException("El torrent no tiene archivos")
        val size = files.fileSize(index)
        val free = dir.usableSpace
        if (free < size + 200L * 1024 * 1024) {
            throw UserFacingException(
                "No hay espacio suficiente: el archivo pesa ${gb(size)} y quedan ${gb(free)} libres. Elige una fuente más pequeña o usa TorBox/Real-Debrid."
            )
        }
        val priorities = Array(files.numFiles()) { if (it == index) Priority.TOP_PRIORITY else Priority.IGNORE }
        sm.download(info, dir, null, priorities, null, TorrentFlags.SEQUENTIAL_DOWNLOAD)
        val handle = sm.find(info.infoHash()) ?: throw UserFacingException("No se pudo iniciar el torrent")
        val stream = TorrentStream(
            handle = handle,
            file = File(files.filePath(index, dir.absolutePath)),
            name = files.fileName(index),
            fileSize = size,
            fileOffset = files.fileOffset(index),
            pieceLength = info.pieceLength(),
            totalPieces = info.numPieces(),
        )
        current = stream

        // Prioridad máxima al principio y al final del archivo (índices de MP4/MKV).
        val range = TorrentMath.pieceRange(stream.fileOffset, stream.fileSize, stream.pieceLength)
        val head = TorrentMath.piecesFor(BUFFER_BYTES, stream.pieceLength).coerceAtMost(range.count())
        val headPieces = (range.first until range.first + head).toList()
        val tailPieces = listOf(range.last - 1, range.last).filter { it >= range.first && it !in headPieces }
        (headPieces + tailPieces).forEachIndexed { i, p -> handle.setPieceDeadline(p, i * 150) }

        val wanted = headPieces + tailPieces
        val started = System.currentTimeMillis()
        while (true) {
            coroutineContext.ensureActive()
            val have = wanted.count { handle.havePiece(it) }
            val status = handle.status()
            onProgress(
                TorrentProgress(
                    stage = if (status.numPeers() == 0) "Conectando con pares…" else "Cargando búfer…",
                    buffered = have.toFloat() / wanted.size,
                    peers = status.numPeers(),
                    speedBytes = status.downloadRate(),
                )
            )
            if (have == wanted.size) break
            if (System.currentTimeMillis() - started > START_TIMEOUT_MS) {
                stop()
                throw UserFacingException("El torrent va muy lento (pocos seeders). Prueba otra fuente.")
            }
            delay(500)
        }
        server().urlFor(stream)
    }

    /** Detiene el torrent actual y borra lo descargado. */
    fun stop() {
        val stream = current ?: return
        current = null
        try {
            session?.remove(stream.handle, SessionHandle.DELETE_FILES)
        } catch (e: Exception) {
            ErrorLog.record("torrent.stop", e)
        }
    }

    /** Se llama mientras el reproductor pide datos: adelanta las piezas siguientes. */
    internal fun prioritizeFrom(stream: TorrentStream, filePosition: Long) {
        val first = TorrentMath.pieceAt(stream.fileOffset, filePosition, stream.pieceLength)
        val last = TorrentMath.pieceRange(stream.fileOffset, stream.fileSize, stream.pieceLength).last
        val ahead = TorrentMath.piecesFor(READ_AHEAD_BYTES, stream.pieceLength)
        for (i in 0 until ahead) {
            val p = first + i
            if (p > last) break
            if (!stream.handle.havePiece(p)) stream.handle.setPieceDeadline(p, i * 100)
        }
    }

    private fun gb(bytes: Long) = String.format(java.util.Locale.US, "%.1f GB", bytes / 1073741824.0)

    private const val BUFFER_BYTES = 12L * 1024 * 1024
    private const val READ_AHEAD_BYTES = 40L * 1024 * 1024
    private const val START_TIMEOUT_MS = 4 * 60 * 1000L
}

/** Cálculos de piezas (separados para poder probarlos). */
object TorrentMath {
    fun pieceAt(fileOffset: Long, position: Long, pieceLength: Int): Int = ((fileOffset + position) / pieceLength).toInt()

    fun pieceRange(fileOffset: Long, fileSize: Long, pieceLength: Int): IntRange =
        pieceAt(fileOffset, 0, pieceLength)..pieceAt(fileOffset, (fileSize - 1).coerceAtLeast(0), pieceLength)

    fun piecesFor(bytes: Long, pieceLength: Int): Int = ((bytes + pieceLength - 1) / pieceLength).toInt().coerceAtLeast(1)

    /** Bytes que se pueden leer desde [position] sin salir de la pieza actual. */
    fun bytesLeftInPiece(fileOffset: Long, position: Long, pieceLength: Int): Long =
        pieceLength - ((fileOffset + position) % pieceLength)

    /** Interpreta "bytes=inicio-fin". Devuelve (inicio, fin inclusivo) o null. */
    fun parseRange(header: String?, size: Long): Pair<Long, Long>? {
        if (header == null || !header.startsWith("bytes=") || size <= 0) return null
        val spec = header.removePrefix("bytes=").substringBefore(',').trim()
        val startText = spec.substringBefore('-')
        val endText = spec.substringAfter('-', "")
        return if (startText.isEmpty()) {
            val suffix = endText.toLongOrNull() ?: return null
            (size - suffix).coerceAtLeast(0) to size - 1
        } else {
            val start = startText.toLongOrNull() ?: return null
            if (start >= size) return null
            val end = endText.toLongOrNull()?.coerceAtMost(size - 1) ?: (size - 1)
            if (end < start) null else start to end
        }
    }

    fun mimeFor(name: String): String = when (name.substringAfterLast('.').lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "avi" -> "video/x-msvideo"
        "ts", "m2ts" -> "video/mp2t"
        "mov" -> "video/quicktime"
        else -> "application/octet-stream"
    }
}
