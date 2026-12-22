package com.mejoresiagratis.smartpdf.core

/**
 * PDF que se ven bien pero cuyo texto, al leerlo, son símbolos sueltos: la fuente lleva mal la tabla
 * que dice qué letra es cada dibujo. Pasa con algunas impresoras de PDF.
 *
 * Sin esto, ninguna frase del formulario se encuentra y los campos salen con nombres sin sentido.
 */
object TextRepair {
    /** Marca una letra que no se sabe cuál es. */
    const val UNKNOWN = '\uFFFD'

    /** Algunas impresoras guardan cada letra «del revés»: su código y el verdadero suman esto. */
    private const val MIRROR = 0x120

    private const val MIN_CHARS = 20
    private const val MAX_ODD = 0.25f
    private const val ACCENTED = "áéíóúüñçàèìòùâêîôûäëïöãõÁÉÍÓÚÜÑÇÀÈÌÒÙÂÊÎÔÛÄËÏÖÃÕ"

    private fun isOdd(c: Char): Boolean = when {
        c == UNKNOWN || c in '\uE000'..'\uF8FF' || c.isISOControl() -> true
        c in '\u0080'..'\u00FF' -> c !in ACCENTED
        else -> c in '\u0100'..'\u024F'
    }

    /** Si el texto parece escrito en algún idioma y no una ristra de símbolos. Vacío: no. */
    fun legible(text: String): Boolean {
        var odd = 0
        var seen = 0
        for (c in text) if (!c.isWhitespace()) { seen++; if (isOdd(c)) odd++ }
        return seen > 0 && odd <= seen * MAX_ODD
    }

    fun mirror(text: String): String = buildString(text.length) {
        for (c in text) append(if (c in '!'..'\u00FF') (MIRROR - c.code).toChar() else c)
    }

    /** Vocales en su proporción normal: con otra tabla mal puesta, el texto girado no las tendría. */
    private fun looksWritten(text: String): Boolean {
        val letters = Normalize.stripAccents(text).lowercase().filter { it in 'a'..'z' }
        if (letters.length < MIN_CHARS / 2) return false
        return letters.count { it in "aeiou" }.toFloat() / letters.length in 0.25f..0.65f
    }

    /**
     * Qué hacer con el texto de una fuente, a partir de todo lo que escribe en el documento. null si
     * ya se lee bien o hay demasiado poco para saberlo. Si no tiene arreglo, sus letras se marcan
     * como desconocidas para no hacerlas pasar por palabras.
     */
    fun fixFor(sample: String): ((String) -> String)? {
        if (sample.count { !it.isWhitespace() } < MIN_CHARS || legible(sample)) return null
        val turned = mirror(sample)
        if (legible(turned) && looksWritten(turned)) return ::mirror
        return { t -> t.map { if (it.isWhitespace()) it else UNKNOWN }.joinToString("") }
    }
}
