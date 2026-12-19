package com.mejoresiagratis.smartpdf.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import java.io.Closeable
import java.io.File

/**
 * Renderiza páginas de un PDF bajo demanda (una a una), no todas de golpe.
 * Mantiene el PdfRenderer abierto sobre un File y cachea las últimas páginas.
 * Pensado para PDFs largos sin agotar memoria.
 */
class PdfPageRenderer(private val file: File) : Closeable {

    private val pfd: ParcelFileDescriptor =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = PdfRenderer(pfd)

    val pageCount: Int get() = renderer.pageCount

    private val cache = object : LinkedHashMap<Int, Bitmap>(6, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Bitmap>?): Boolean {
            val over = size > 4
            if (over) eldest?.value?.recycle()
            return over
        }
    }

    /** Relación alto/ancho de una página (para dimensionar el contenedor). */
    fun aspectRatio(index: Int): Float {
        renderer.openPage(index).use { p ->
            return if (p.width > 0) p.height.toFloat() / p.width.toFloat() else 1.414f
        }
    }

    /**
     * Tamaño de la página **en puntos** (1/72"), que es la unidad de `PdfRenderer.Page`.
     *
     * Hace falta para convertir un `FieldRect` (que viene de PDFBox, también en puntos) a
     * porcentaje de página, que es lo que `FieldLabeler` le manda al motor de visión.
     *
     * ⚠️ Con páginas que declaran `/Rotate`, `PdfRenderer` devuelve el tamaño **ya rotado** y el
     * `mediaBox` de PDFBox **no**, así que los porcentajes saldrían girados. Ninguno de los PDFs
     * de Aire ni el Modelo 145 tienen rotación (verificado), pero si algún día aparece uno, esto
     * es lo primero que hay que mirar.
     */
    fun pageSize(index: Int): Pair<Int, Int> {
        renderer.openPage(index).use { p ->
            return p.width to p.height
        }
    }

    /**
     * Renderiza la página [index] a un ancho objetivo en px (alto proporcional).
     * El bitmap es del caché y puede reciclarse: quien lo guarde debe copiarlo.
     * No es seguro entre hilos: sincroniza sobre esta instancia.
     */
    fun render(index: Int, targetWidthPx: Int): Bitmap {
        val key = index * 100_000 + targetWidthPx
        cache[key]?.let { if (!it.isRecycled) return it }
        renderer.openPage(index).use { page ->
            val scale = targetWidthPx.toFloat() / page.width
            val w = targetWidthPx.coerceAtLeast(1)
            val h = (page.height * scale).toInt().coerceAtLeast(1)
            val bmp = createBitmap(w, h)
            bmp.eraseColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            cache[key] = bmp
            return bmp
        }
    }

    override fun close() {
        cache.values.forEach { if (!it.isRecycled) it.recycle() }
        cache.clear()
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }
}
