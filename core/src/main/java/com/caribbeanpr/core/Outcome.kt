package com.caribbeanpr.core

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Resultado de una operación: éxito o error con mensaje listo para mostrar. */
sealed interface Outcome<out T> {
    data class Ok<T>(val value: T) : Outcome<T>
    data class Err(val message: String, val cause: Throwable? = null) : Outcome<Nothing>
}

inline fun <T> Outcome<T>.onOk(block: (T) -> Unit): Outcome<T> {
    if (this is Outcome.Ok) block(value)
    return this
}

inline fun <T> Outcome<T>.onErr(block: (String) -> Unit): Outcome<T> {
    if (this is Outcome.Err) block(message)
    return this
}

fun <T> Outcome<T>.getOrNull(): T? = (this as? Outcome.Ok)?.value

inline fun <T> Outcome<T>.label(ok: (T) -> String): String = when (this) {
    is Outcome.Ok -> "✓ " + ok(value)
    is Outcome.Err -> "✗ $message"
}

/** Error con un mensaje pensado para el usuario. */
class UserFacingException(message: String) : Exception(message)

/** Ejecuta [block] capturando errores, registrándolos y traduciéndolos a un mensaje claro. */
suspend fun <T> outcome(tag: String, block: suspend () -> T): Outcome<T> = try {
    Outcome.Ok(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    ErrorLog.record(tag, e)
    Outcome.Err(friendlyMessage(e), e)
}

fun friendlyMessage(e: Throwable): String {
    val text = when (e) {
        is UserFacingException -> e.message ?: "Error"
        is HttpException -> when (e.code()) {
            401, 403 -> "Credenciales no válidas o sin permiso (${e.code()})"
            404 -> "Recurso no encontrado (404)"
            429 -> "Demasiadas solicitudes. Espera un momento (429)"
            in 500..599 -> "El servidor tiene problemas (${e.code()})"
            else -> "Error HTTP ${e.code()}"
        }
        is UnknownHostException -> "Sin conexión o servidor inexistente"
        is SocketTimeoutException -> "Tiempo de espera agotado"
        is SerializationException -> "Respuesta inesperada del servidor"
        is IOException -> "Error de red: ${e.message ?: "desconocido"}"
        else -> e.message ?: e::class.java.simpleName
    }
    return ErrorLog.redact(text)
}
