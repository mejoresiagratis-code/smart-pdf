package com.mejoresiagratis.smartpdf.core

/**
 * Cuándo merece la pena repetir una llamada que el servicio ha rechazado sin atenderla. Así una página
 * no se queda sin leer por un pico de peticiones, que obligaba a repetirla entera a mano.
 */
object Retry {
    const val MAX_TRIES = 3
    private const val MAX_WAIT_MS = 20_000L

    /** Espera antes del siguiente intento, o null si no hay que repetir. [tried]: intentos ya hechos. */
    fun waitMs(code: Int, retryAfter: String?, body: String, tried: Int): Long? {
        if (tried >= MAX_TRIES) return null
        val asked = retryAfter?.trim()?.toDoubleOrNull()?.let { (it * 1000).toLong().coerceAtLeast(0) }
        return when (code) {
            // Sin «retry-after» suele ser falta de saldo o un tope de gasto: repetir no arregla nada.
            429 -> asked?.takeIf { !body.contains("insufficient_quota") }
            503, 529 -> asked ?: (1000L shl (tried - 1))
            else -> null
        }?.takeIf { it <= MAX_WAIT_MS }
    }
}
