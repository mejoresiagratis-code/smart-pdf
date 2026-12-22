package com.mejoresiagratis.smartpdf.core

/** Cuánto hay que desplazar el PDF para que una celda quede centrada en la parte que se ve. */
object Framing {
    /**
     * [start] y [size]: dónde empieza la celda en el contenido y cuánto ocupa; [view]: lo que se ve.
     * Si la celda no cabe entera se enseña su principio, con [margin] de aire. El resultado puede
     * ser negativo cuando la celda está al principio del contenido.
     */
    fun offset(start: Float, size: Float, view: Int, margin: Float): Int =
        if (size + 2 * margin > view) (start - margin).toInt()
        else (start + size / 2f - view / 2f).toInt()
}
