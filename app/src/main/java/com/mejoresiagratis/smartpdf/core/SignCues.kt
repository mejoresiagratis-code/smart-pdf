package com.mejoresiagratis.smartpdf.core

import kotlin.math.abs

/**
 * Pistas de firma en el texto de una página, en Kotlin puro para poder probarlas.
 *
 * Dos reglas que salen de un contrato real de 54 páginas:
 *  - «firma» dentro de un párrafo («entrará en vigor en la fecha de su firma») NO es un sitio
 *    para firmar. Solo cuenta como etiqueta si está en una línea corta, lleva dos puntos o
 *    empieza la línea («Firma del solicitante», «Fdo.:»).
 *  - Los contratos no suelen poner «Firma»: cierran con «Y en prueba de conformidad… firman
 *    el presente…» y debajo el nombre de cada parte en columnas. La firma va bajo cada columna.
 */
object SignCues {

    data class TextWord(val text: String, val x: Float, val y: Float, val w: Float, val h: Float) {
        val right get() = x + w
        val bottom get() = y + h
        val cy get() = y + h / 2f
    }

    /** Palabras agrupadas en líneas de arriba abajo, cada línea de izquierda a derecha. */
    fun lines(words: List<TextWord>): List<List<TextWord>> {
        val out = mutableListOf<MutableList<TextWord>>()
        for (w in words.sortedWith(compareBy({ it.cy }, { it.x }))) {
            val line = out.lastOrNull()
            if (line != null && abs(line.first().cy - w.cy) < maxOf(3f, w.h * 0.4f)) line += w else out += mutableListOf(w)
        }
        return out.map { l -> l.sortedBy { it.x } }
    }

    private fun norm(t: String) = Normalize.stripAccents(t.lowercase()).trim(' ', ':', '.', ',', ';', '(', ')', '_')

    /**
     * ¿La palabra [i] de [line] es una etiqueta de firma y no parte de una frase?
     * [cue] dice si la palabra es de las de firma (firma, fdo, firmado…).
     */
    fun isLabel(line: List<TextWord>, i: Int, cue: (String) -> Boolean): Boolean {
        val w = line[i]
        if (!cue(norm(w.text))) return false
        val t = w.text.trim()
        val next = line.getOrNull(i + 1)?.text?.trim().orEmpty()
        if (norm(t) == "firmado" && norm(next).startsWith("por")) return false // sello de firma digital
        if (t.endsWith(":") || next.startsWith(":")) return true
        if (norm(t) == "fdo") return true
        // «FIRMA DEL SOLICITANTE (o representante legal, en su caso)»
        if (i == 0 && t == "FIRMA" && line.size <= 14 && norm(next) in setOf("de", "del")) return true
        // Bloques de una columna con pocas palabras alrededor de la etiqueta
        val near = line.filter { abs(it.x - w.x) < 200f }
        if (near.size <= 5) return true
        return i == 0 && line.size <= 8
    }

    /** Una etiqueta de firma entera, con sus líneas. [isName]: es un «Fdo.:», donde va el nombre bajo la firma. */
    data class Label(val text: String, val x: Float, val y: Float, val right: Float, val bottom: Float, val isName: Boolean)

    /** Etiquetas de firma de la página. Las casillas de una misma fila cuentan por separado. */
    fun labels(words: List<TextWord>, cue: (String) -> Boolean): List<Label> {
        val blocks = lines(words).flatMap { columns(it, CELL_GAP) }
        val all = blocks.flatMap { b ->
            // «9. Firma de la solicitud» es el título de un apartado, no el sitio.
            if (b.first().text.matches(Regex("\\d{1,2}[.)-]*"))) return@flatMap emptyList()
            b.indices.filter { isLabel(b, it, cue) }.map { i ->
                val rows = mutableListOf(b.drop(i).takeWhile { w -> w.text.none { it in Fillers.CHARS } }.ifEmpty { listOf(b[i]) })
                val isName = norm(b[i].text) == "fdo"
                // «Firma autorizada y sello / de la empresa o entidad / pagadora:»
                while (!isName && rows.size < 3 && !rows.last().last().text.endsWith(":")) {
                    val last = rows.last()
                    val next = blocks.firstOrNull { n ->
                        val gap = n.first().y - last.first().y
                        abs(n.first().x - b[i].x) < 4f && gap > 2f && gap < last.first().h * 1.8f &&
                            n.size <= 8 && n.none { w -> w.text.any { it in Fillers.CHARS } }
                    } ?: break
                    rows += next
                }
                val ws = rows.flatten()
                Label(ws.joinToString(" ") { it.text }, ws.minOf { it.x }, ws.minOf { it.y }, ws.maxOf { it.right }, ws.maxOf { it.bottom }, isName)
            }.take(1)
        }
        return all.filterNot { l ->
            // Una frase de las instrucciones («Firma del solicitante.»), o el título «FIRMA» sobre las etiquetas de verdad.
            val sentence = !l.isName && l.text.endsWith(".") && l.text.count { it == ' ' } >= 2
            val title = !l.isName && ' ' !in l.text && !l.text.endsWith(":") &&
                all.any { o -> !o.isName && ' ' in o.text && o.y - l.y in 4f..40f }
            sentence || title
        }
    }

    private const val CELL_GAP = 15f

    /**
     * Cajas de firma bajo cada parte tras «… firman el presente …» / «en prueba de conformidad».
     * Devuelve las cajas en puntos de la página.
     */
    fun conformitySpots(page: Int, words: List<TextWord>, pageW: Float, pageH: Float): List<Box> {
        val ls = lines(words)
        val out = mutableListOf<Box>()
        for ((li, line) in ls.withIndex()) {
            val text = line.joinToString(" ") { norm(it.text) }
            if (!CONFORMITY.containsMatchIn(text)) continue
            // Fin del párrafo: líneas seguidas con poco salto (la del «a … de … de …» incluida).
            var end = li
            // (se corta antes de una línea partida en columnas: esas ya son las partes).
            while (end + 1 < ls.size && columns(ls[end + 1]).size == 1 &&
                ls[end + 1].first().y - ls[end].maxOf { it.bottom } < ls[end].first().h * 0.8f
            ) end++
            // Cabeceras de las partes («XFERA MÓVILES, S.A.U.», «EL DISTRIBUIDOR»), en columnas,
            // hasta el siguiente párrafo. Bajo cada una va una firma.
            val parEnd = ls[end].maxOf { it.bottom }
            val heads = mutableListOf<List<TextWord>>()
            for (l in ls.drop(end + 1)) {
                if (l.first().y - parEnd > 420f) break
                val cols = columns(l)
                if (cols.size == 1 && l.size > 8) break // empieza otro párrafo
                heads += cols.filter { isHeading(it) }
            }
            for (col in heads) {
                // Bajo la cabecera puede venir el nombre de quien firma: la caja va debajo de lo último.
                var bottom = col.maxOf { it.bottom }
                val x0 = col.minOf { it.x }; val x1 = col.maxOf { it.right }
                for (l in ls) {
                    if (l.first().y <= bottom || l.first().y - bottom > 22f) continue
                    val under = l.filter { it.x < x1 + 20f && it.right > x0 - 20f }
                    if (under.isNotEmpty() && !isHeading(under)) bottom = under.maxOf { it.bottom }
                }
                val w = 170f.coerceAtMost(pageW - 8f)
                val x = x0.coerceIn(4f, (pageW - w - 4f).coerceAtLeast(4f))
                val y = (bottom + 6f).coerceAtMost((pageH - 60f).coerceAtLeast(4f))
                val b = Box(page, x, y, w, 56f)
                if (out.none { it.page == b.page && abs(it.x - b.x) < 30f && abs(it.y - b.y) < 30f }) out += b
            }
        }
        return out
    }

    /** Nombre de una parte: corto y en mayúsculas («ORANGE ESPAGNE, S.A.», «EL DISTRIBUIDOR»). */
    fun isHeading(col: List<TextWord>): Boolean {
        if (col.size > 6) return false
        val letters = col.joinToString("") { it.text }.filter { it.isLetter() }
        if (letters.length < 4) return false
        return letters.count { it.isUpperCase() } >= letters.length * 0.7f
    }

    /** Parte una línea en columnas separadas por un hueco grande. */
    fun columns(line: List<TextWord>, gap: Float = 40f): List<List<TextWord>> {
        val out = mutableListOf(mutableListOf(line.first()))
        for (w in line.drop(1)) {
            if (w.x - out.last().last().right > gap) out += mutableListOf(w) else out.last() += w
        }
        return out
    }

    private val CONFORMITY = Regex("\\bfirman\\b|prueba de conformidad|en conformidad.*firm|leido y conforme")
}
