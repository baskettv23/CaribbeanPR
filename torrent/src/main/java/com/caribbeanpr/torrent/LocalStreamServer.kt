package com.caribbeanpr.torrent

import com.caribbeanpr.core.ErrorLog
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLEncoder
import java.util.UUID
import kotlin.concurrent.thread

/**
 * Servidor HTTP mínimo en 127.0.0.1 con soporte de Range. Entrega el archivo del
 * torrent al reproductor y espera a cada pieza que todavía no se ha descargado.
 */
internal class LocalStreamServer(private val currentStream: () -> TorrentStream?) {
    private lateinit var socket: ServerSocket
    private val token = UUID.randomUUID().toString().take(12)

    fun start() {
        socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        thread(name = "torrent-http", isDaemon = true) {
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (e: Exception) {
                    break
                }
                thread(name = "torrent-http-client", isDaemon = true) { handle(client) }
            }
        }
    }

    fun urlFor(stream: TorrentStream): String =
        "http://127.0.0.1:${socket.localPort}/$token/" + URLEncoder.encode(stream.name, "UTF-8").replace("+", "%20")

    private fun handle(client: Socket) {
        client.use { s ->
            try {
                s.soTimeout = 120_000
                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                val requestLine = reader.readLine() ?: return
                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    val i = line.indexOf(':')
                    if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
                }
                val parts = requestLine.split(" ")
                val method = parts.getOrNull(0) ?: "GET"
                val path = parts.getOrNull(1).orEmpty()
                val out = s.getOutputStream()
                val stream = currentStream()
                if (stream == null || !path.startsWith("/$token/")) {
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    return
                }
                val size = stream.fileSize
                val range = TorrentMath.parseRange(headers["range"], size)
                val start = range?.first ?: 0L
                val end = range?.second ?: (size - 1)
                val length = end - start + 1
                val status = if (range != null) "206 Partial Content" else "200 OK"
                val header = buildString {
                    append("HTTP/1.1 ").append(status).append("\r\n")
                    append("Content-Type: ").append(TorrentMath.mimeFor(stream.name)).append("\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    append("Content-Length: ").append(length).append("\r\n")
                    if (range != null) append("Content-Range: bytes ").append(start).append('-').append(end).append('/').append(size).append("\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(header.toByteArray())
                if (method == "HEAD") return
                sendBody(stream, out, start, end)
            } catch (_: SocketException) {
                // El reproductor cerró la conexión (por ejemplo al adelantar).
            } catch (e: Exception) {
                ErrorLog.record("torrent.http", e)
            }
        }
    }

    private fun sendBody(stream: TorrentStream, out: OutputStream, start: Long, end: Long) {
        TorrentEngine.prioritizeFrom(stream, start)
        val buffer = ByteArray(64 * 1024)
        var position = start
        var lastPriority = start
        RandomAccessFile(stream.file.apply { parentFile?.mkdirs() }, "r").use { file ->
            while (position <= end) {
                if (TorrentEngine.current !== stream) return
                val piece = TorrentMath.pieceAt(stream.fileOffset, position, stream.pieceLength)
                waitForPiece(stream, piece, position)
                val inPiece = TorrentMath.bytesLeftInPiece(stream.fileOffset, position, stream.pieceLength)
                var remaining = minOf(inPiece, end - position + 1)
                file.seek(position)
                while (remaining > 0) {
                    val read = file.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    if (read <= 0) {
                        Thread.sleep(100)
                        continue
                    }
                    out.write(buffer, 0, read)
                    position += read
                    remaining -= read
                }
                if (position - lastPriority > 8L * 1024 * 1024) {
                    TorrentEngine.prioritizeFrom(stream, position)
                    lastPriority = position
                }
            }
            out.flush()
        }
    }

    private fun waitForPiece(stream: TorrentStream, piece: Int, position: Long) {
        if (stream.handle.havePiece(piece)) return
        TorrentEngine.prioritizeFrom(stream, position)
        val started = System.currentTimeMillis()
        while (!stream.handle.havePiece(piece)) {
            if (TorrentEngine.current !== stream) throw SocketException("Torrent detenido")
            if (System.currentTimeMillis() - started > 180_000) throw SocketException("Tiempo de espera agotado")
            Thread.sleep(150)
        }
    }
}
