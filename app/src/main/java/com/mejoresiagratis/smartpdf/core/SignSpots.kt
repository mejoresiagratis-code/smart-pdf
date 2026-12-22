package com.mejoresiagratis.smartpdf.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Dónde se propone firmar: una sola vez por firma, en un sitio libre, sin tapar lo escrito y
 * separando lo que firma quien rellena de lo que firma otra persona (la empresa, la oficina…).
 */
object SignSpots {
    private const val MAX_H = 52f
    private const val MIN_H = 18f
    private val WIDTHS = listOf(170f, 120f, 80f)
    private const val GAP = 3f

    private val MINE = Regex("solicitante|interesad|titular|perceptor|declarante|trabajador|recurrente|contribuyente")
    private val OTHER = Regex(
        "\\bempresa|\\bentidad|pagador|\\bsello|administracion|funcionari|receptor|\\borgano|diligencia|" +
            "notificacion|secretari|registrador|ayuntamiento|testigo|representante",
    )
    /** Palabras que, encima de un «Firma:» a secas, dicen que ese recuadro no es de quien rellena. */
    private val OTHER_CELL = Regex("diligencia|\\bsello|funcionari|receptor|administracion")
    private val SIGN = Regex("firma|signat|rubrica")
    private val DATA = Regex("fecha|lugar|localidad|poblacion|ciudad|municipio|\\bdia|\\bmes|\\bano|nombre|apellid|dni|nif|nie|cargo|calidad|empresa|entidad|email|correo|telefono")

    private fun norm(t: String) = Normalize.stripAccents(t).lowercase()

    /** Firma otra persona, no quien rellena, según lo que pone junto al hueco. */
    fun isOther(label: String): Boolean = norm(label).let { !MINE.containsMatchIn(it) && OTHER.containsMatchIn(it) }

    /** Lo mismo cuando la etiqueta es solo «Firma:» o «Fdo.:» y quién firma lo dice la cabecera ([heading]). */
    fun isOther(label: String, heading: String): Boolean = when {
        MINE.containsMatchIn(norm(label)) -> false
        else -> isOther(label) || norm(heading).let { !MINE.containsMatchIn(it) && OTHER_CELL.containsMatchIn(it) }
    }

    /**
     * Un campo de texto que en realidad es el recuadro de la firma. Que su nombre lleve «firma» no
     * basta: en un apartado «Fecha y firma» lo llevan también la localidad, el día o el nombre.
     */
    fun isSignatureBox(fieldName: String, box: Box): Boolean {
        val name = norm(fieldName.substringAfterLast('.').replace('_', ' '))
        return box.h >= MIN_H && box.w >= 50f && SIGN.containsMatchIn(name) && !DATA.containsMatchIn(name)
    }

    /**
     * El campo de texto que ocupa el recuadro de la firma bajo la etiqueta [label], aunque su nombre
     * no lo diga («Texto90»): grande, pegado debajo y sin nada que hable de fecha, lugar o nombre.
     */
    fun boxUnder(label: Box, fields: List<FormField>): FormField? = fields.filter { f ->
        val b = f.box
        f.source == FieldSource.ACROFORM && (f.type == FieldType.TEXT || f.type == FieldType.MULTILINE) &&
            b.page == label.page && b.h in 30f..130f && b.w in 80f..320f &&
            b.y - label.bottom in -6f..12f && b.x < label.right && b.right > label.x
    }.minByOrNull { abs(it.box.y - label.bottom) }

    /** Los recuadros en fila bajo un «Firmas:», uno por firmante. */
    fun boxesUnder(label: Box, fields: List<FormField>): List<FormField> = fields.filter { f ->
        val b = f.box
        f.source == FieldSource.ACROFORM && (f.type == FieldType.TEXT || f.type == FieldType.MULTILINE) &&
            b.page == label.page && b.h in 30f..130f && b.w in 80f..320f && b.y - label.bottom in -6f..20f
    }

    /**
     * El mejor hueco libre para la etiqueta [label]: debajo o a su derecha, y encima si es un «Fdo.:»,
     * que se escribe bajo la firma. [taken] es lo que ya hay en la página y [frames], los recuadros
     * dibujados: si hay uno vacío junto a la etiqueta, es ese. null si no cabe.
     */
    fun freeBox(label: Box, above: Boolean, taken: List<Box>, page: PageSize, frames: List<Box> = emptyList()): Box? {
        val others = taken.filter { it.page == label.page && it != label }
        val frame = frames.filter { r ->
            val beside = r.x - label.right in -2f..30f && label.cy in (r.y - 8f)..r.bottom
            val under = r.y - label.bottom in -4f..10f && r.x < label.right && r.right > label.x
            r.page == label.page && r.w in 80f..320f && r.h in MIN_H..130f && (beside || under) && others.none { shared(it, r) > 4f }
        }.minByOrNull { it.w * it.h }
        if (frame != null) return frame
        // En una fila de recuadros, no pasar al de al lado.
        val nextCell = others.filter { abs(it.cy - label.cy) < 4f && it.x > label.right + 14f }.minOfOrNull { it.x } ?: page.w
        val rowTop = others.filter { abs(it.cy - label.cy) < 6f && it.x < label.x + WIDTHS.first() && it.right > label.x }.minOfOrNull { it.y } ?: label.y
        fun span(x: Float, w: Float, from: Float, up: Boolean, down: Boolean): Pair<Float, Float>? {
            val inColumn = others.filter { it.x < x + w && it.right > x }
            if (inColumn.any { it.y < from && it.bottom > from }) return null
            val top = if (up) max(GAP, (inColumn.filter { it.bottom <= from }.maxOfOrNull { it.bottom } ?: 0f) + GAP) else from
            val bottom = if (down) min(page.h - GAP, (inColumn.filter { it.y >= from }.minOfOrNull { it.y } ?: page.h) - GAP) else from
            return if (bottom - top >= MIN_H) top to bottom else null
        }
        val options = mutableListOf<Box>()
        val fits = nextCell - GAP - label.x
        for (w in WIDTHS.map { if (above) it else min(it, fits) }.filter { it >= 70f }.distinct()) {
            val x = label.x.coerceIn(GAP, max(GAP, page.w - w - GAP))
            if (above) {
                span(x, w, min(label.y, rowTop) - 1f, up = true, down = false)?.let { (t, b) ->
                    val h = min(MAX_H, b - t)
                    options += Box(label.page, x, b - h, w, h)
                }
            } else {
                span(x, w, label.bottom + 1f, up = false, down = true)?.let { (t, b) ->
                    options += Box(label.page, x, t, w, min(MAX_H, b - t))
                }
            }
            val right = label.right + 2 * GAP
            if (right + w <= page.w - GAP) span(right, w, label.cy, up = true, down = true)?.let { (t, b) ->
                val h = min(MAX_H, b - t)
                options += Box(label.page, right, (label.cy - h / 2f).coerceIn(t, b - h), w, h)
            }
        }
        // A igualdad, en la vertical de la etiqueta.
        return options.maxByOrNull { it.w * it.h * (if (it.x > label.right) 1f else 1.3f) }
    }

    private fun shared(a: Box, b: Box): Float =
        if (a.page != b.page) 0f
        else max(0f, min(a.right, b.right) - max(a.x, b.x)) * max(0f, min(a.bottom, b.bottom) - max(a.y, b.y))

    private fun clash(a: Box, b: Box) = shared(a, b) > 0.2f * min(a.w * a.h, b.w * b.h)

    /**
     * Deja los huecos que valen: fuera los que caen sobre un campo que se rellena y los que se pisan
     * entre sí (queda el más fiable: el que trae el PDF, luego el del texto, luego el de la IA).
     */
    fun clean(spots: List<SignSpot>, fields: List<FormField>): List<SignSpot> {
        val out = mutableListOf<SignSpot>()
        for (s in spots.sortedBy { it.source.ordinal }) {
            val covered = fields.sumOf { f -> shared(s.box, f.box).toDouble() }
            val isField = fields.any { f -> shared(s.box, f.box) > 0.6f * s.box.w * s.box.h }
            val fromPdf = s.source == SpotSource.ACROFORM_SIG && s.box.h >= MIN_H
            if (!fromPdf && (isField || covered > 0.35 * s.box.w * s.box.h)) continue
            if (out.any { clash(it.box, s.box) }) continue
            out += s.copy(other = s.other || isOther(s.label))
        }
        // Si todas parecieran de otra persona, no se sabe: se ofrecen como siempre.
        return if (out.isNotEmpty() && out.all { it.other }) out.map { it.copy(other = false) } else out
    }
}
