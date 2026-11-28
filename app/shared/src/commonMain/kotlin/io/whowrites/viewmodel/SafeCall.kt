package io.whowrites.viewmodel

import io.whowrites.core.RpcException
import kotlinx.coroutines.CancellationException

/**
 * User-facing Turkish error strings mapped from RPC/connection failures.
 * Detailed error diagnostics are logged without leaking raw exception messages into the UI.
 */
object CoreErrors {
    const val CORE_CONNECTION = "Çekirdeğe bağlanılamadı"
    const val WHATSAPP_ERROR = "WhatsApp hatası"
    const val INVALID_REQUEST = "Geçersiz istek"
    const val UNPAIRED = "WhatsApp hesabı eşleşmemiş"
    const val ALREADY_PAIRED = "WhatsApp hesabı zaten eşleşmiş"
}

/**
 * Executes [block] returning a [Result] while always rethrowing [CancellationException]
 * so coroutine cancellation never surfaces as a UI error.
 */
suspend inline fun <T> safeCall(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

fun rpcErrorMessage(code: Int): String = when (code) {
    -32700, -32600, -32601, -32602 -> CoreErrors.INVALID_REQUEST
    1001 -> CoreErrors.UNPAIRED
    1002 -> CoreErrors.ALREADY_PAIRED
    1003 -> CoreErrors.WHATSAPP_ERROR
    else -> CoreErrors.CORE_CONNECTION
}

fun Throwable.userFacingError(tag: String, operation: String): String {
    logCoreError(tag, operation, this)
    return when (this) {
        is RpcException -> rpcErrorMessage(code)
        else -> CoreErrors.CORE_CONNECTION
    }
}

fun connectionFailureMessage(tag: String, reason: String): String {
    println("W/WhoWrites[$tag]: connection failed: $reason")
    return CoreErrors.CORE_CONNECTION
}

fun whatsappStatusErrorMessage(tag: String, lastError: String): String {
    println("W/WhoWrites[$tag]: whatsapp status error: $lastError")
    return CoreErrors.WHATSAPP_ERROR
}

fun logCoreError(tag: String, operation: String, error: Throwable) {
    val detail = if (error is RpcException) {
        "code=${error.code}, message=${error.message}"
    } else {
        "${error::class.simpleName}: ${error.message}"
    }
    println("W/WhoWrites[$tag]: $operation failed ($detail)")
}
