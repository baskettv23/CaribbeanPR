package com.caribbeanpr.core

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Registro de errores local. Todo pasa por [redact] para que nunca queden
 * claves, tokens ni contraseñas en el archivo.
 */
object ErrorLog {
    private const val MAX_LINES = 400
    private const val MAX_BYTES = 256 * 1024
    private val memory = ArrayDeque<String>()
    @Volatile private var file: File? = null

    fun init(context: Context) {
        file = File(context.filesDir, "errors.log")
    }

    @Synchronized
    fun record(tag: String, t: Throwable? = null, message: String? = null) {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val detail = buildString {
            append(stamp).append(" [").append(tag).append("] ")
            if (message != null) append(message).append(' ')
            if (t != null) append(t::class.java.simpleName).append(": ").append(t.message ?: "")
        }
        val line = redact(detail).replace('\n', ' ')
        memory.addLast(line)
        while (memory.size > MAX_LINES) memory.removeFirst()
        try {
            file?.let { f ->
                if (f.exists() && f.length() > MAX_BYTES) f.writeText(memory.joinToString("\n", postfix = "\n"))
                else f.appendText(line + "\n")
            }
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun entries(): List<String> {
        val fromFile = try {
            file?.takeIf { it.exists() }?.readLines()?.takeLast(MAX_LINES)
        } catch (_: Exception) {
            null
        }
        return fromFile ?: memory.toList()
    }

    @Synchronized
    fun clear() {
        memory.clear()
        try {
            file?.delete()
        } catch (_: Exception) {
        }
    }

    private val patterns = listOf(
        Regex("(?i)(api_key|apikey|token|password|username|access_token|refresh_token|client_secret|client_id|code)=([^&\\s\"]+)") to "$1=***",
        Regex("(?i)bearer\\s+[A-Za-z0-9._\\-]+") to "Bearer ***",
        Regex("/(live|movie|series|timeshift)/[^/\\s]+/[^/\\s]+/") to "/$1/***/***/",
    )

    fun redact(input: String): String = patterns.fold(input) { acc, (regex, replacement) ->
        regex.replace(acc, replacement)
    }
}
