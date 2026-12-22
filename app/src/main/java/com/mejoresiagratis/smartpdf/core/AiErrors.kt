package com.mejoresiagratis.smartpdf.core

/** Convierte el error técnico de la IA en algo que diga qué pasa y qué hacer. */
object AiErrors {
    fun explain(raw: String): String {
        val text = raw.removePrefix("Error: ").trim()
        fun has(vararg words: String) = words.any { text.contains(it, ignoreCase = true) }
        return when {
            has("credit balance", "exceeded your current quota", "insufficient_quota") ->
                "La cuenta de esa clave no tiene saldo. Añádelo en la web donde la creaste y vuelve a probar."
            has("clave de la API no es válida", "respondió 401") ->
                "La clave no es válida. Cópiala entera, sin espacios, y vuelve a pegarla."
            has("respondió 403") -> "Esa clave no tiene permiso para usar la IA."
            has("respondió 429") -> "Hay demasiadas peticiones con esa clave. Espera un minuto y vuelve a probar."
            has("respondió 5") -> "El servicio está fallando ahora mismo. La clave puede estar bien; prueba en unos minutos."
            has("sin conexión") -> "No hay conexión a internet o el servicio no responde. Revisa la red y vuelve a probar."
            else -> text.ifEmpty { "La IA no ha respondido." }
        }
    }
}
