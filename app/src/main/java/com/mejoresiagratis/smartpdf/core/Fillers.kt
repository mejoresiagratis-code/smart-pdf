package com.mejoresiagratis.smartpdf.core

/**
 * Caracteres de relleno que marcan un hueco en un PDF plano: «____», «…» y puntos seguidos «.....».
 *
 * El punto suelto no cuenta: «Fdo.», «C.P.» o el final de una frase no son huecos, y tres puntos
 * son unos puntos suspensivos. Hacen falta [MIN_DOTS] seguidos.
 */
object Fillers {
    const val CHARS = "_…"
    private const val MIN_DOTS = 4

    /** Para cada carácter de la línea, si es relleno. */
    fun mask(chars: List<String>): BooleanArray {
        val out = BooleanArray(chars.size) { chars[it].isNotEmpty() && chars[it] in CHARS }
        var i = 0
        while (i < chars.size) {
            if (chars[i] != ".") { i++; continue }
            var j = i
            while (j < chars.size && chars[j] == ".") j++
            if (j - i >= MIN_DOTS) for (k in i until j) out[k] = true
            i = j
        }
        return out
    }

    /**
     * Puntos de un índice («Capítulo 1 ........ 5»): a la derecha solo queda el número de página.
     * [word] es el relleno ya normalizado (los puntos llegan como «…»).
     */
    fun isIndexLeader(word: String, textsToTheRight: List<String>): Boolean =
        '…' in word && textsToTheRight.size == 1 && textsToTheRight[0].trim().matches(Regex("\\d{1,4}"))
}
