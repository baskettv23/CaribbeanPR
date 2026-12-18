package com.caribbeanpr.torrent

import android.content.Context
import com.caribbeanpr.core.ErrorLog
import com.caribbeanpr.core.UserFacingException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.libtorrent4j.AddTorrentParams
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionHandle
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.swig.settings_pack
import java.io.File
import kotlin.coroutines.coroutineContext

/** Estado que se muestra mientras se prepara un torrent. */
data class TorrentProgress(
    val stage: String,
    val buffered: Float,
    val peers: Int,
    val speedBytes: Int,
    val downloadedBytes: Long = 0,
    val seconds: Int = 0,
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
            sm.start(SessionParams(fastSettings()))
            session = sm
        }
    }

    /** Ajustes para encontrar pares rápido y arrancar el video cuanto antes. */
    private fun fastSettings(): SettingsPack {
        val sp = SettingsPack()
            .connectionsLimit(500)
            .activeDownloads(3)
            .activeLimit(15)
            .maxPeerlistSize(4000)
            .uploadRateLimit(150 * 1024)
        fun int(type: settings_pack.int_types, value: Int) = sp.setInteger(type.swigValue(), value)
        fun bool(type: settings_pack.bool_types, value: Boolean) = sp.setBoolean(type.swigValue(), value)
        int(settings_pack.int_types.connection_speed, 200)
        int(settings_pack.int_types.torrent_connect_boost, 100)
        int(settings_pack.int_types.peer_connect_timeout, 7)
        int(settings_pack.int_types.request_timeout, 10)
        int(settings_pack.int_types.piece_timeout, 10)
        int(settings_pack.int_types.max_out_request_queue, 1500)
        int(settings_pack.int_types.min_reconnect_time, 2)
        bool(settings_pack.bool_types.announce_to_all_trackers, true)
        bool(settings_pack.bool_types.announce_to_all_tiers, true)
        bool(settings_pack.bool_types.strict_end_game_mode, true)
        bool(settings_pack.bool_types.smooth_connects, false)
        bool(settings_pack.bool_types.dht_aggressive_lookups, true)
        bool(settings_pack.bool_types.enable_dht, true)
        bool(settings_pack.bool_types.enable_lsd, true)
        sp.setString(
            settings_pack.string_types.dht_bootstrap_nodes.swigValue(),
            "dht.libtorrent.org:25401,router.bittorrent.com:6881,dht.transmissionbt.com:6881,router.utorrent.com:6881,dht.aelitis.com:6881",
        )
        return sp
    }

    /** Enciende el motor (DHT y conexiones) antes de que el usuario elija una fuente. */
    fun warmUp() {
        try {
            session()
        } catch (e: Throwable) {
            ErrorLog.record("torrent.warmup", e)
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
        // Se añade el magnet una sola vez: los pares que encuentra al buscar los datos
        // del torrent se quedan conectados para la descarga (antes se perdían).
        val uri = TorrentMath.withTrackers(magnet)
        val hash = AddTorrentParams.parseMagnetUri(uri).infoHashes.best
        sm.download(uri, dir, TorrentFlags.SEQUENTIAL_DOWNLOAD)
        var found: TorrentHandle? = null
        val searchStarted = System.currentTimeMillis()
        while (true) {
            coroutineContext.ensureActive()
            found = found ?: sm.find(hash)?.takeIf { it.isValid }
            val st = found?.status()
            if (st != null && st.hasMetadata()) break
            onProgress(
                TorrentProgress(
                    stage = if ((st?.numPeers() ?: 0) == 0) "Buscando el torrent en la red…" else "Recibiendo datos del torrent…",
                    buffered = 0f,
                    peers = st?.numPeers() ?: 0,
                    speedBytes = st?.downloadRate() ?: 0,
                    seconds = ((System.currentTimeMillis() - searchStarted) / 1000).toInt(),
                )
            )
            if (System.currentTimeMillis() - searchStarted > 90_000) {
                found?.let { removeQuietly(it) }
                throw UserFacingException("No se encontraron pares para este torrent. Prueba otra fuente con más seeders.")
            }
            delay(300)
        }
        val h = found ?: throw UserFacingException("No se pudo iniciar el torrent")
        val info = h.torrentFile() ?: throw UserFacingException("No se pudieron leer los datos del torrent")
        val files = info.files()
        val index = fileIdx?.takeIf { it in 0 until files.numFiles() }
            ?: (0 until files.numFiles())
                .filter { files.fileName(it).substringAfterLast('.').lowercase() in videoExtensions }
                .maxByOrNull { files.fileSize(it) }
            ?: (0 until files.numFiles()).maxByOrNull { files.fileSize(it) }
            ?: throw UserFacingException("El torrent no tiene archivos")
        h.prioritizeFiles(Array(files.numFiles()) { if (it == index) Priority.TOP_PRIORITY else Priority.IGNORE })
        val size = files.fileSize(index)
        val free = dir.usableSpace
        if (free < size + 200L * 1024 * 1024) {
            removeQuietly(h)
            throw UserFacingException(
                "No hay espacio suficiente: el archivo pesa ${gb(size)} y quedan ${gb(free)} libres. Elige una fuente más pequeña o usa TorBox/Real-Debrid."
            )
        }
        val handleReady = h
        val stream = TorrentStream(
            handle = handleReady,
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
        val handle = handleReady
        (headPieces + tailPieces).forEachIndexed { i, p -> handle.setPieceDeadline(p, i * 150) }

        // Para empezar basta con el inicio del archivo; el final se pide solo si el reproductor lo necesita.
        val startPieces = (range.first until range.first + TorrentMath.piecesFor(START_BYTES, stream.pieceLength).coerceAtMost(range.count())).toList()
        val targetBytes = startPieces.size.toLong() * stream.pieceLength
        val started = System.currentTimeMillis()
        while (true) {
            coroutineContext.ensureActive()
            val have = startPieces.count { handle.havePiece(it) }
            val status = handle.status()
            val done = status.totalWantedDone()
            val fraction = if (have == startPieces.size) 1f else (done.toFloat() / targetBytes).coerceIn(have.toFloat() / startPieces.size, 0.99f)
            val peers = status.numPeers()
            val waited = ((System.currentTimeMillis() - started) / 1000).toInt()
            onProgress(
                TorrentProgress(
                    stage = when {
                        peers == 0 -> "Conectando con pares…"
                        peers < 5 && waited > 20 -> "Pocos pares ($peers): si no avanza, prueba otra fuente con más seeders"
                        else -> "Cargando búfer…"
                    },
                    buffered = fraction,
                    peers = peers,
                    speedBytes = status.downloadRate(),
                    downloadedBytes = done,
                    seconds = waited,
                )
            )
            if (have == startPieces.size) break
            if (System.currentTimeMillis() - started > START_TIMEOUT_MS) {
                stop()
                throw UserFacingException("El torrent va muy lento (pocos seeders). Prueba otra fuente.")
            }
            delay(500)
        }
        server().urlFor(stream)
    }

    private fun removeQuietly(handle: TorrentHandle) {
        try {
            session?.remove(handle, SessionHandle.DELETE_FILES)
        } catch (e: Exception) {
            ErrorLog.record("torrent.remove", e)
        }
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
    private const val START_BYTES = 4L * 1024 * 1024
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

    /** Trackers públicos que se añaden a cada magnet para encontrar más pares. */
    val publicTrackers = listOf(
        "udp://tracker.opentrackr.org:1337/announce",
        "udp://open.demonii.com:1337/announce",
        "udp://open.stealth.si:80/announce",
        "udp://tracker.torrent.eu.org:451/announce",
        "udp://exodus.desync.com:6969/announce",
        "udp://explodie.org:6969/announce",
        "udp://tracker.dler.org:6969/announce",
        "udp://tracker.openbittorrent.com:6969/announce",
        "udp://tracker.tiny-vps.com:6969/announce",
        "udp://tracker.moeking.me:6969/announce",
        "udp://tracker.theoks.net:6969/announce",
        "udp://opentracker.io:6969/announce",
        "http://tracker.opentrackr.org:1337/announce",
        "https://tracker.tamersunion.org:443/announce",
    )

    fun withTrackers(magnet: String): String {
        val existing = magnet.split('&').filter { it.startsWith("tr=") }
            .map { java.net.URLDecoder.decode(it.removePrefix("tr="), "UTF-8") }.toSet()
        return magnet + publicTrackers.filter { it !in existing }
            .joinToString("") { "&tr=" + java.net.URLEncoder.encode(it, "UTF-8") }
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
