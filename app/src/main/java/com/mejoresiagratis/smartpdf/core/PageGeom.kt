package com.mejoresiagratis.smartpdf.core

/**
 * Conversión entre el espacio de usuario del PDF (origen abajo a la izquierda, sin rotar) y
 * el espacio «como se ve» que usa toda la app (origen arriba a la izquierda, con CropBox y
 * /Rotate aplicados, que es lo que pinta `PdfRenderer`).
 *
 * En la v1 se usaba el MediaBox y se ignoraba /Rotate: con un PDF girado o recortado, las cajas
 * salían desplazadas. Aquí todo pasa por esta clase.
 *
 * @param llx,lly esquina inferior izquierda del CropBox
 * @param w,h tamaño del CropBox sin rotar
 * @param rotation 0, 90, 180 o 270 (sentido horario, como /Rotate)
 */
data class PageGeom(
    val llx: Float,
    val lly: Float,
    val w: Float,
    val h: Float,
    val rotation: Int,
) {
    private val rot = ((rotation % 360) + 360) % 360

    /** Tamaño de la página tal como se ve. */
    val displayW get() = if (rot == 90 || rot == 270) h else w
    val displayH get() = if (rot == 90 || rot == 270) w else h

    /** Punto de usuario del PDF → punto «como se ve». */
    fun toDisplay(x: Float, y: Float): Pair<Float, Float> {
        val ux = x - llx
        val uy = h - (y - lly) // origen arriba, sin rotar
        return when (rot) {
            90 -> (h - uy) to ux
            180 -> (w - ux) to (h - uy)
            270 -> uy to (w - ux)
            else -> ux to uy
        }
    }

    /** Punto «como se ve» → punto de usuario del PDF. */
    fun toUser(dx: Float, dy: Float): Pair<Float, Float> {
        val (ux, uy) = when (rot) {
            90 -> dy to (h - dx)
            180 -> (w - dx) to (h - dy)
            270 -> (w - dy) to dx
            else -> dx to dy
        }
        return (ux + llx) to (h - uy + lly)
    }

    /** Rectángulo de usuario (llx,lly,urx,ury) → [Box] «como se ve». */
    fun rectToBox(page: Int, x0: Float, y0: Float, x1: Float, y1: Float): Box {
        val a = toDisplay(x0, y0)
        val b = toDisplay(x1, y1)
        val left = minOf(a.first, b.first)
        val top = minOf(a.second, b.second)
        return Box(page, left, top, kotlin.math.abs(a.first - b.first), kotlin.math.abs(a.second - b.second))
    }

    /** Ángulo (radianes, antihorario) para que algo dibujado en usuario se vea horizontal. */
    val textAngle: Double get() = Math.toRadians(rot.toDouble())
}
