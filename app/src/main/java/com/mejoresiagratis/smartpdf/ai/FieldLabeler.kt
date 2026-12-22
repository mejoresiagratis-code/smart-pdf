package com.mejoresiagratis.smartpdf.ai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.Base64
import com.mejoresiagratis.smartpdf.core.Box
import com.mejoresiagratis.smartpdf.core.FieldSource
import com.mejoresiagratis.smartpdf.core.FieldType
import com.mejoresiagratis.smartpdf.core.FormField
import com.mejoresiagratis.smartpdf.core.FormSchema
import com.mejoresiagratis.smartpdf.core.Normalize
import com.mejoresiagratis.smartpdf.core.SignSpot
import com.mejoresiagratis.smartpdf.core.SpotKind
import com.mejoresiagratis.smartpdf.core.SpotSource
import com.mejoresiagratis.smartpdf.pdf.PdfAnalyzer
import com.mejoresiagratis.smartpdf.pdf.PdfPageRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ceil

/**
 * Etiquetado semántico con Claude, página a página y en paralelo.
 *
 * Técnica «set-of-marks»: se pinta la página nosotros, se enmarca cada campo detectado con un
 * número y se manda la imagen + la lista de campos con su texto cercano. Claude contesta por
 * número qué dato va en cada uno. **Nunca se le piden coordenadas de campos ya detectados**:
 * las posiciones salen del PDF, que es exacto. Solo propone cajas nuevas en páginas donde el
 * detector no ve nada (escaneos), en píxeles de la imagen que nosotros controlamos.
 *
 * En la v1 se etiquetaban «piezas sueltas» por tandas de 24 y el orden se desplazaba
 * (0.10.26/0.10.27). Aquí cada página va entera en una sola petición.
 */
class FieldLabeler(private val proxy: ClaudeProxy) {

    /**
     * Una página ya leída ([page], desde 0): sus campos con nombre, los que faltaban y sus huecos de firma.
     * Si falló, [fields] es null.
     */
    class PageRead(val page: Int, val fields: List<FormField>?, val spots: List<SignSpot>, val done: Int, val total: Int)

    /** [failedPages]: páginas (desde 0) que la IA no pudo leer; sus campos quedan como estaban. */
    data class Result(val schema: FormSchema, val failedPages: Set<Int>)

    /** [only]: páginas que hay que leer; null, todas. */
    suspend fun label(
        pdf: File,
        schema: FormSchema,
        pagesWithoutText: List<Int>,
        docContext: String,
        only: Set<Int>? = null,
        onPage: suspend (PageRead) -> Unit,
    ): Result {
        val pages = (schema.fields.map { it.box.page } + pagesWithoutText).distinct().sorted()
            .filter { only == null || it in only }
        if (pages.isEmpty()) return Result(schema.copy(labeled = true, unread = emptySet()), emptySet())
        val sem = Semaphore(PARALLEL_PAGES)
        val done = AtomicInteger()
        val results: List<Pair<Int, PageResult?>> = PdfPageRenderer(pdf).use { renderer ->
            coroutineScope {
                pages.map { p ->
                    async {
                        val r = sem.withPermit {
                            runCatching { labelPage(renderer, p, schema, p in pagesWithoutText, docContext) }.getOrNull()
                        }
                        val fields = r?.let { schema.fields.filter { f -> f.box.page == p }.map { f -> r.updates[f.id]?.invoke(f) ?: f } + r.added }
                        onPage(PageRead(p, fields, r?.spots.orEmpty(), done.incrementAndGet(), pages.size))
                        p to r
                    }
                }.awaitAll()
            }
        }
        val failedPages = results.filter { it.second == null }.map { it.first }.toSet()
        var fields = schema.fields
        val spots = mutableListOf<SignSpot>()
        for ((_, r) in results) {
            if (r == null) continue
            fields = fields.map { f -> r.updates[f.id]?.invoke(f) ?: f }
            fields = fields + r.added
            spots += r.spots
        }
        if (failedPages.isNotEmpty() && failedPages.size == pages.size) {
            throw ClaudeException("No se pudo etiquetar ninguna página")
        }
        // Con páginas fallidas no se da por etiquetado: al volver a abrir el PDF se reintenta.
        return Result(schema.copy(fields = fields, labeled = failedPages.isEmpty(), unread = failedPages, aiSpots = spots), failedPages)
    }

    private class PageResult(
        val updates: Map<String, (FormField) -> FormField>,
        val added: List<FormField>,
        val spots: List<SignSpot>,
    )

    private suspend fun labelPage(
        renderer: PdfPageRenderer,
        page: Int,
        schema: FormSchema,
        scanned: Boolean,
        docContext: String,
    ): PageResult {
        val size = schema.pageSizes[page]
        val (wPx, hPx) = visionSize(size.w, size.h)
        val scale = wPx / size.w
        val onPage = schema.fields.filter { it.box.page == page && !it.hidden }
        // Fuera del hilo de la pantalla, y de una en una: PdfRenderer no admite dos páginas abiertas a la
        // vez y así solo hay una imagen grande en memoria aunque se pidan muchas páginas a la IA.
        val jpg = withContext(Dispatchers.Default) {
            synchronized(renderer) {
                val img = renderer.render(page, wPx).copy(Bitmap.Config.ARGB_8888, true)
                drawMarks(img, onPage, scale)
                val out = ByteArrayOutputStream().also { img.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
                img.recycle()
                out
            }
        }

        val list = onPage.mapIndexed { i, f ->
            buildString {
                append("${i + 1}. tipo: ${typeName(f.type)}")
                if (f.nearbyText.isNotBlank()) append(" · texto cercano: ${f.nearbyText}")
                f.acroName?.let { append(" · nombre interno del PDF: \"$it\"") }
                if (f.options.isNotEmpty()) append(" · opciones: ${f.options.joinToString(" | ")}")
                if (f.maxLen > 0) append(" · máx. ${f.maxLen} caracteres")
            }
        }
        val user = buildString {
            append("Página ${page + 1} de ${schema.pageSizes.size}. ")
            append("La imagen mide $wPx × $hPx píxeles.\n")
            if (docContext.isNotBlank()) append("Contexto del documento (inicio de la primera página): «$docContext»\n")
            if (onPage.isEmpty()) append("No se ha detectado ningún campo en esta página.\n")
            else append("Campos detectados (enmarcados en rojo con su número):\n${list.joinToString("\n")}\n")
            if (scanned) append("Esta página parece escaneada (sin capa de texto): busca con cuidado los huecos para escribir y añádelos en «missing».\n")
        }

        val out = proxy.call(
            task = "label_page",
            system = SYSTEM,
            content = listOf(Block.Image("image/jpeg", Base64.encodeToString(jpg, Base64.NO_WRAP)), Block.Text(user)),
            schema = SCHEMA,
        )

        val updates = HashMap<String, (FormField) -> FormField>()
        for (r in out.list("fields")) {
            val idx = r.i("n") - 1
            val f = onPage.getOrNull(idx) ?: continue
            val format = r.s("format").takeIf { it in Normalize.FORMATS } ?: "text"
            val hide = r.b("false_positive")
            updates[f.id] = { cur ->
                cur.copy(
                    label = r.s("label").ifBlank { cur.label },
                    meaning = r.s("meaning"),
                    format = format,
                    owner = r.s("owner"),
                    group = r.s("section").ifBlank { cur.group },
                    confidence = confidence(r.s("confidence")),
                    type = if (cur.type == FieldType.TEXT && format == "date") FieldType.DATE else cur.type,
                    hidden = hide,
                    office = r.b("not_for_user"),
                    linkKey = r.s("link_key"),
                    today = todayOf(r.s("today")),
                    dateFormat = r.s("date_format"),
                )
            }
        }
        val added = mutableListOf<FormField>()
        for ((k, m) in out.list("missing").withIndex()) {
            val b = Box(page, m.i("x") / scale, m.i("y") / scale, m.i("w") / scale, m.i("h") / scale)
            if (b.w < 6f || b.h < 4f || b.right > size.w + 2f || b.bottom > size.h + 2f) continue
            if (onPage.any { PdfAnalyzer.overlaps(it.box, b, 0.3f) }) continue
            val format = m.s("format").takeIf { it in Normalize.FORMATS } ?: "text"
            added += FormField(
                id = "a%02d_%02d".format(page + 1, k + 1),
                box = b,
                type = if (m.s("kind") == "checkbox") FieldType.CHECKBOX else if (format == "date") FieldType.DATE else FieldType.TEXT,
                label = m.s("label"),
                meaning = m.s("meaning"),
                format = format,
                owner = m.s("owner"),
                group = m.s("section"),
                source = FieldSource.AI,
                confidence = 0.5f,
                linkKey = m.s("link_key"),
                today = todayOf(m.s("today")),
                dateFormat = m.s("date_format"),
            )
        }
        val spots = mutableListOf<SignSpot>()
        for ((k, g) in out.list("signatures").withIndex()) {
            val b = Box(page, g.i("x") / scale, g.i("y") / scale, g.i("w") / scale, g.i("h") / scale)
            if (b.w < 20f || b.h < 8f || b.right > size.w + 2f || b.bottom > size.h + 2f) continue
            spots += SignSpot(
                id = "ai%02d_%02d".format(page + 1, k + 1),
                box = b,
                kind = if (g.s("kind") == "initials") SpotKind.INITIALS else SpotKind.SIGNATURE,
                source = SpotSource.AI,
                label = g.s("label").ifBlank { "Firma" },
                confidence = 0.6f,
            )
        }
        return PageResult(updates, added, spots)
    }

    private fun drawMarks(img: Bitmap, fields: List<FormField>, scale: Float) {
        val c = Canvas(img)
        val stroke = Paint().apply { color = Color.rgb(220, 20, 60); style = Paint.Style.STROKE; strokeWidth = 2.5f; isAntiAlias = true }
        val tagBg = Paint().apply { color = Color.rgb(220, 20, 60); style = Paint.Style.FILL }
        val tagText = Paint().apply {
            color = Color.WHITE; textSize = 17f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true
        }
        for ((i, f) in fields.withIndex()) {
            val r = RectF(f.box.x * scale, f.box.y * scale, f.box.right * scale, f.box.bottom * scale)
            c.drawRect(r, stroke)
            val label = "${i + 1}"
            val tw = tagText.measureText(label) + 8f
            val top = if (r.top - 20f >= 0f) r.top - 20f else r.top
            c.drawRect(r.left, top, r.left + tw, top + 20f, tagBg)
            c.drawText(label, r.left + 4f, top + 16f, tagText)
        }
    }

    private fun typeName(t: FieldType) = when (t) {
        FieldType.CHECKBOX -> "casilla"
        FieldType.RADIO -> "opción de un grupo"
        FieldType.CHOICE -> "desplegable"
        FieldType.MULTILINE -> "texto de varias líneas"
        FieldType.DATE -> "fecha"
        FieldType.TEXT -> "texto"
    }

    private fun todayOf(s: String) = if (s in TODAY_PARTS) s else ""

    private fun confidence(s: String) = when (s) { "alta" -> 0.9f; "media" -> 0.7f; else -> 0.45f }

    companion object {
        /** Páginas que se piden a la vez. Es la misma cantidad de llamadas, solo que esperan menos turno. */
        private const val PARALLEL_PAGES = 8

        /**
         * Tamaño de imagen que Claude no reescala (modelos 4.7+: lado ≤ 2576 px y ≤ 4784
         * «tokens visuales» de 28×28 px). Así las coordenadas que devuelve son las nuestras.
         */
        fun visionSize(wPt: Float, hPt: Float): Pair<Int, Int> {
            val ratio = hPt / wPt
            var w = 1900
            while (w > 200) {
                val h = (w * ratio).toInt()
                val tokens = ceil(w / 28.0) * ceil(h / 28.0)
                if (ceil(w / 28.0) * 28 <= 2576 && ceil(h / 28.0) * 28 <= 2576 && tokens <= 4784) return w to h
                w -= 28
            }
            return 200 to (200 * ratio).toInt()
        }

        private val SYSTEM = """
            Eres un experto en formularios administrativos y contratos, sobre todo españoles.
            Recibes la imagen de UNA página de un PDF. Los huecos que hay que rellenar que ya se han
            detectado están enmarcados en rojo con un número, y además tienes su lista con el texto
            impreso que tienen cerca.

            Para cada número devuelve en «fields»:
            - label: nombre corto para la persona que rellena, en español («Nombre del titular», «IBAN»).
            - meaning: qué dato exacto va ahí, en una frase, sin ambigüedad. Distingue bien de quién es
              el dato y de qué tipo (domicilio fiscal frente a domicilio del inmueble, titular frente a
              cónyuge o representante, fecha de nacimiento frente a fecha de firma).
            - format: uno de text, name, nif, iban, date, phone, email, postal_code, address, number, money.
            - owner: a quién pertenece el dato («titular», «cónyuge», «empresa», «representante»,
              «arrendador»…), o cadena vacía si no aplica.
            - section: el bloque o sección del formulario donde está.
            - not_for_user: true si el hueco lo rellena la oficina o la administración («a rellenar por
              la Administración», «uso interno», nº de registro…), no la persona.
            - false_positive: true si el recuadro no es un hueco para escribir (una tabla decorativa,
              un logotipo, texto ya impreso).
            - confidence: alta, media o baja.
            - link_key: clave corta en snake_case que identifica EL DATO, igual en todas las páginas
              («nif_titular», «nombre_titular», «fecha_firma», «localidad_firma», «iban»). Los huecos que
              llevan exactamente el mismo dato (repetidos en varias páginas o copias del ejemplar) deben
              tener la misma clave; datos distintos, claves distintas. Usa siempre «fecha_firma» para la
              fecha de firma o de solicitud y «localidad_firma» para el lugar de firma.
            - today: si el hueco es la fecha de hoy (fecha de firma, de solicitud, «en … a … de … de …»):
              «full» si es la fecha entera; «day», «month», «month_name» o «year» si el formulario la parte
              en huecos separados. Cadena vacía si no es la fecha de hoy (nacimiento, caducidad, inicio de
              contrato… NO son fecha de hoy).
            - date_format: si es una fecha, el formato que pide el hueco con dd, d, mm, mmmm, aa, aaaa
              («dd/mm/aaaa», «ddmmaaaa» para casillas sin separador, «d de mmmm de aaaa»). Si no se ve,
              «dd/mm/aaaa». Cadena vacía si no es fecha.
            Devuelve una entrada por cada número de la lista, en el mismo orden.

            En «missing» añade SOLO huecos claramente destinados a escribir que no tengan recuadro rojo
            (sobre todo en páginas escaneadas), con su caja en píxeles absolutos de la imagen
            (x, y de la esquina superior izquierda, w, h) cubriendo el espacio donde se escribe, no la
            etiqueta. kind es «text» o «checkbox». Si no falta ninguno, devuelve una lista vacía.
            No incluyas en «missing» huecos para firmar: van en «signatures».

            En «signatures» marca los sitios donde hay que firmar o poner iniciales («Firma», «Fdo.»,
            «El solicitante», «Firma del interesado», recuadro de firma…), con su caja en píxeles
            absolutos cubriendo el espacio libre donde va la firma, no el texto. Suelen estar junto a la
            fecha y el lugar de firma («En … a … de … de …»): mira ahí primero. kind es «signature» o
            «initials». En contratos suelen ir bajo el nombre de cada parte, tras «en prueba de
            conformidad, firman…». NO marques la palabra «firma» cuando va dentro de un párrafo («en la
            fecha de su firma», «antes de la firma del contrato»): eso no es un sitio para firmar.
            No marques firmas o sellos que ya están puestos. Si no hay ninguno, devuelve una lista vacía.
        """.trimIndent()

        private val TODAY_PARTS = setOf("full", "day", "month", "month_name", "year")

        private val SCHEMA: JsonObject = obj(
            "fields" to arr(obj(
                "n" to int(),
                "label" to str(),
                "meaning" to str(),
                "format" to enumOf(*Normalize.FORMATS.toTypedArray()),
                "owner" to str(),
                "section" to str(),
                "not_for_user" to bool(),
                "false_positive" to bool(),
                "confidence" to enumOf("alta", "media", "baja"),
                "link_key" to str(),
                "today" to enumOf("", "full", "day", "month", "month_name", "year"),
                "date_format" to str(),
            )),
            "missing" to arr(obj(
                "label" to str(),
                "meaning" to str(),
                "format" to enumOf(*Normalize.FORMATS.toTypedArray()),
                "owner" to str(),
                "section" to str(),
                "kind" to enumOf("text", "checkbox"),
                "x" to int(), "y" to int(), "w" to int(), "h" to int(),
                "link_key" to str(),
                "today" to enumOf("", "full", "day", "month", "month_name", "year"),
                "date_format" to str(),
            )),
            "signatures" to arr(obj(
                "label" to str(),
                "kind" to enumOf("signature", "initials"),
                "x" to int(), "y" to int(), "w" to int(), "h" to int(),
            )),
        )
    }
}
