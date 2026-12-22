package com.mejoresiagratis.smartpdf.pdf

import android.graphics.Path
import android.graphics.PointF
import com.mejoresiagratis.smartpdf.core.Box
import com.mejoresiagratis.smartpdf.core.FieldSource
import com.mejoresiagratis.smartpdf.core.FieldType
import com.mejoresiagratis.smartpdf.core.Fillers
import com.mejoresiagratis.smartpdf.core.FormField
import com.mejoresiagratis.smartpdf.core.FormSchema
import com.mejoresiagratis.smartpdf.core.Normalize
import com.mejoresiagratis.smartpdf.core.PageGeom
import com.mejoresiagratis.smartpdf.core.PageSize
import com.mejoresiagratis.smartpdf.core.SignSpot
import com.mejoresiagratis.smartpdf.core.SignSpots
import com.mejoresiagratis.smartpdf.core.Printed
import com.mejoresiagratis.smartpdf.core.SignCues
import com.mejoresiagratis.smartpdf.core.SpotKind
import com.mejoresiagratis.smartpdf.core.SpotSource
import com.mejoresiagratis.smartpdf.core.TextRepair
import com.tom_roush.pdfbox.contentstream.PDFGraphicsStreamEngine
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDChoice
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDSignatureField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.security.MessageDigest
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Una palabra de la capa de texto, en coordenadas «como se ve». */
data class Word(val page: Int, val text: String, val x: Float, val y: Float, val w: Float, val h: Float) {
    val right get() = x + w
    val bottom get() = y + h
    val cy get() = y + h / 2f
    /** Falso si está en una fuente que no se puede leer: ocupa sitio, pero no se sabe qué dice. */
    val readable get() = TextRepair.UNKNOWN !in text
}

data class Analysis(
    val schema: FormSchema,
    val spots: List<SignSpot>,
    val words: List<Word>,
    /** Páginas sin capa de texto (probablemente escaneadas): necesitan la visión de Claude. */
    val pagesWithoutText: List<Int>,
    val isXfa: Boolean,
    val encrypted: Boolean,
    /**
     * El texto dos veces: ordenado como se ve y en el orden interno del PDF. Con columnas, una
     * frase puede quedar entera solo en uno de los dos.
     */
    val text: String = "",
) {
    val printed: List<Printed> get() = words.map { Printed(it.text, Box(it.page, it.x, it.y, it.w, it.h)) }
}

/**
 * Lee cualquier PDF y propone qué hay que rellenar **sin IA**: las posiciones salen siempre del
 * propio PDF. Claude solo interpreta después qué significa cada campo ([com.mejoresiagratis.smartpdf.ai.FieldLabeler]).
 *
 *  1. AcroForm: campos reales con su tipo, opciones, estados de casilla y tooltip.
 *  2. PDF plano: líneas «____», puntos «.....», rayas y cajas dibujadas, casillas vacías
 *     y etiquetas «Nombre:» seguidas de un hueco.
 *  3. Huecos de firma: campos /Sig y pistas de texto («Firma», «Fdo.»…).
 */
class PdfAnalyzer {

    fun analyze(file: File): Analysis {
        val hash = sha256(file)
        PDDocument.load(file).use { doc ->
            val encrypted = doc.isEncrypted
            if (encrypted) runCatching { doc.isAllSecurityToBeRemoved = true }
            val pages = doc.pages.toList()
            val geoms = pages.map { geomOf(it) }
            val fixes = fontFixes(doc)
            val words = extractWords(doc, fixes)
            val byPage = words.groupBy { it.page }
            val acro = doc.documentCatalog.acroForm
            val isXfa = acro?.cosObject?.getDictionaryObject(COSName.getPDFName("XFA")) != null

            val fields = mutableListOf<FormField>()
            val spots = mutableListOf<SignSpot>()

            // 1) AcroForm
            if (acro != null) readAcroForm(doc, pages, geoms, fields, spots)

            // 2) Huecos de firma por texto y detección en PDF plano
            val pageCount = pages.size
            // En un formulario con sus campos puestos, las hojas sin ninguno son instrucciones.
            val isForm = fields.size >= FORM_FIELDS
            for (p in 0 until pageCount) {
                val pw = byPage[p].orEmpty()
                val g = geoms[p]
                val vec = runCatching { VectorScan(pages[p], g, p).also { it.processPage(pages[p]) } }.getOrNull()
                val cues = signatureCues(p, pw, fields, vec?.rects.orEmpty(), g)
                for (c in cues) if (spots.none { overlaps(it.box, c.box, 0.3f) }) spots += c

                val pageHasAcroFields = fields.any { it.box.page == p && it.source == FieldSource.ACROFORM }
                if (!pageHasAcroFields) {
                    val flat = detectFlat(p, pw, vec, g, spots.filter { it.box.page == p }, isForm)
                    fields += flat
                }
            }

            // Texto cercano y etiqueta provisional para cada campo
            val withContext = fields.map { f ->
                val near = nearbyText(f.box, byPage[f.box.page].orEmpty())
                val provisional = f.label.ifBlank { provisionalLabel(near) }
                f.copy(nearbyText = (f.nearbyText + " " + near).trim(), label = provisional)
            }

            val ordered = withContext
                .sortedWith(compareBy<FormField> { it.box.page }.thenBy { (it.box.y / 6f).toInt() }.thenBy { it.box.x })
                .mapIndexed { i, f -> f.copy(id = "f%03d".format(i + 1)) }

            val sizes = geoms.map { PageSize(it.displayW, it.displayH) }
            val noText = (0 until pageCount).filter { (byPage[it]?.size ?: 0) < 5 }
            return Analysis(
                schema = FormSchema(
                    pdfHash = hash,
                    pageSizes = sizes,
                    fields = ordered,
                    isAcroForm = ordered.any { it.source == FieldSource.ACROFORM },
                ),
                spots = spots.mapIndexed { i, s -> s.copy(id = "s%02d".format(i + 1)) },
                words = words,
                pagesWithoutText = noText,
                isXfa = isXfa,
                encrypted = encrypted,
                text = words.joinToString(" ") { it.text } + "\n\n" +
                    runCatching { ReadableStripper(fixes).apply { setSortByPosition(false) }.getText(doc) }.getOrDefault(""),
            )
        }
    }

    // ------------------------------------------------------------------------------------
    // Geometría y texto
    // ------------------------------------------------------------------------------------

    private fun geomOf(page: PDPage): PageGeom {
        val cb = page.cropBox ?: page.mediaBox
        return PageGeom(cb.lowerLeftX, cb.lowerLeftY, cb.width, cb.height, page.rotation)
    }

    /** Lee el texto cambiando antes el de las fuentes que llevan mal la tabla de letras ([TextRepair]). */
    private open class ReadableStripper(private val fixes: Map<COSBase, (String) -> String>) : PDFTextStripper() {
        override fun processTextPosition(text: TextPosition) {
            val fix = fixes[text.font.cosObject]
            // Hay que cambiarlo aquí: después, PDFBox junta algunos símbolos con la letra de al lado como si fueran tildes.
            super.processTextPosition(if (fix == null) text else text.reading(fix(text.unicode ?: "")))
        }

        private fun TextPosition.reading(s: String) = TextPosition(
            rotation, pageWidth, pageHeight, textMatrix, endX, endY, height, individualWidths.sum(), widthOfSpace,
            s, characterCodes, font, fontSize, fontSizeInPt.toInt(),
        )
    }

    /** Las fuentes cuyo texto no se entiende, y cómo leerlas. Casi siempre, ninguna. */
    private fun fontFixes(doc: PDDocument): Map<COSBase, (String) -> String> {
        val samples = IdentityHashMap<COSBase, StringBuilder>()
        val reader = object : PDFTextStripper() {
            override fun processTextPosition(text: TextPosition) {
                samples.getOrPut(text.font.cosObject) { StringBuilder() }.append(text.unicode ?: "")
            }
        }
        runCatching { reader.getText(doc) }
        val out = IdentityHashMap<COSBase, (String) -> String>()
        for ((font, sample) in samples) TextRepair.fixFor(sample.toString())?.let { out[font] = it }
        return out
    }

    private fun extractWords(doc: PDDocument, fixes: Map<COSBase, (String) -> String>): List<Word> {
        val out = mutableListOf<Word>()
        val stripper = object : ReadableStripper(fixes) {
            override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                val tps = textPositions ?: return
                val page = currentPageNo - 1
                var cur = mutableListOf<TextPosition>()
                var curFiller = false
                val filler = Fillers.mask(tps.map { it.unicode ?: "" })
                fun flush() {
                    if (cur.isEmpty()) return
                    val raw = cur.joinToString("") { it.unicode ?: "" }
                    // Los puntos de relleno se guardan como «…»: así un «.» normal nunca se confunde con un hueco
                    val s = if (curFiller) raw.replace('.', '…') else raw
                    if (s.isNotBlank()) {
                        val x0 = cur.minOf { it.x }
                        val x1 = cur.maxOf { it.x + it.widthDirAdj }
                        val h = max(cur.maxOf { it.heightDir }, 4f)
                        val base = cur.maxOf { it.y }
                        out += Word(page, s, x0, base - h, x1 - x0, h + 1.5f)
                    }
                    cur = mutableListOf()
                }
                for ((i, tp) in tps.withIndex()) {
                    val u = tp.unicode ?: ""
                    if (u.isBlank()) { flush(); continue }
                    if (cur.isNotEmpty()) {
                        val prev = tps[i - 1]
                        val gap = tp.x - (prev.x + prev.widthDirAdj)
                        // Se corta la palabra al cambiar de «texto» a «relleno» (Nombre:_____)
                        if (gap > max(tp.widthDirAdj, 2f) * 0.8f || curFiller != filler[i]) flush()
                    }
                    curFiller = filler[i]
                    cur.add(tp)
                }
                flush()
            }
        }
        stripper.setSortByPosition(true)
        runCatching { stripper.getText(doc) }
        return out
    }

    // ------------------------------------------------------------------------------------
    // AcroForm
    // ------------------------------------------------------------------------------------

    private fun readAcroForm(
        doc: PDDocument,
        pages: List<PDPage>,
        geoms: List<PageGeom>,
        fields: MutableList<FormField>,
        spots: MutableList<SignSpot>,
    ) {
        val form = doc.documentCatalog.acroForm ?: return
        for (field in form.fieldTree) {
            val name = field.fullyQualifiedName ?: continue
            if (runCatching { field.isReadOnly }.getOrDefault(false)) continue
            val tooltip = runCatching { field.alternateFieldName }.getOrNull().orEmpty()
            for (widget in field.widgets) {
                val pageIdx = pageOf(widget, pages) ?: continue
                val r = widget.rectangle ?: continue
                if (r.width < 2f || r.height < 2f) continue
                val g = geoms[pageIdx]
                val box = g.rectToBox(pageIdx, r.lowerLeftX, r.lowerLeftY, r.upperRightX, r.upperRightY)

                if (field is PDSignatureField) {
                    spots += SignSpot("", box, SpotKind.SIGNATURE, SpotSource.ACROFORM_SIG, tooltip.ifBlank { "Campo de firma" }, 0.95f)
                    continue
                }
                val base = FormField(
                    id = "", box = box, source = FieldSource.ACROFORM, acroName = name,
                    nearbyText = if (tooltip.isNotBlank()) "Ayuda del PDF: $tooltip." else "",
                )
                val f: FormField? = when (field) {
                    is PDCheckBox -> base.copy(type = FieldType.CHECKBOX, onState = onStateOf(widget))
                    is PDButton -> when {
                        runCatching { field.isPushButton }.getOrDefault(false) -> null
                        runCatching { field.isRadioButton }.getOrDefault(false) ->
                            base.copy(type = FieldType.RADIO, onState = onStateOf(widget), group = name)
                        else -> base.copy(type = FieldType.CHECKBOX, onState = onStateOf(widget))
                    }
                    is PDChoice -> base.copy(
                        type = FieldType.CHOICE,
                        options = runCatching { field.optionsDisplayValues }.getOrNull().orEmpty(),
                    )
                    is PDTextField -> {
                        if (SignSpots.isSignatureBox(name, box)) {
                            spots += SignSpot("", box, SpotKind.SIGNATURE, SpotSource.ACROFORM_SIG, "Campo «$name»", 0.8f)
                            null
                        } else base.copy(
                            type = if (field.isMultiline) FieldType.MULTILINE else FieldType.TEXT,
                            maxLen = runCatching { field.maxLen }.getOrDefault(-1).coerceAtLeast(0),
                            comb = runCatching { field.isComb }.getOrDefault(false),
                        )
                    }
                    else -> base
                }
                if (f != null) fields += f
            }
        }
    }

    private fun pageOf(widget: PDAnnotationWidget, pages: List<PDPage>): Int? {
        widget.page?.let { p -> pages.indexOfFirst { it.cosObject == p.cosObject }.takeIf { it >= 0 }?.let { return it } }
        // Hay PDFs que no declaran /P en el widget: se busca en las anotaciones de cada página.
        for ((i, p) in pages.withIndex()) {
            val found = runCatching { p.annotations.any { it.cosObject == widget.cosObject } }.getOrDefault(false)
            if (found) return i
        }
        return null
    }

    /** Estado «marcado» real de este widget (clave de /AP /N distinta de Off). */
    private fun onStateOf(widget: PDAnnotationWidget): String? = runCatching {
        widget.appearance?.normalAppearance?.takeIf { it.isSubDictionary }?.subDictionary?.keys
            ?.map { it.name }?.firstOrNull { it != COSName.Off.name }
    }.getOrNull()

    // ------------------------------------------------------------------------------------
    // PDF plano
    // ------------------------------------------------------------------------------------

    /** Rayas y cajas dibujadas en la página (sin texto). */
    private class VectorScan(page: PDPage, val g: PageGeom, val pageIdx: Int) : PDFGraphicsStreamEngine(page) {
        val lines = mutableListOf<Box>()   // rayas horizontales
        val rects = mutableListOf<Box>()   // rectángulos
        private val path = mutableListOf<PointF>()
        private var start: PointF? = null
        private var current = PointF(0f, 0f)
        private val pending = mutableListOf<Pair<PointF, PointF>>()
        private val pendingRects = mutableListOf<List<PointF>>()

        override fun appendRectangle(p0: PointF, p1: PointF, p2: PointF, p3: PointF) {
            pendingRects += listOf(p0, p1, p2, p3)
            current = p0
        }
        override fun drawImage(pdImage: PDImage) {}
        override fun clip(windingRule: Path.FillType) {}
        override fun moveTo(x: Float, y: Float) { current = PointF(x, y); start = current }
        override fun lineTo(x: Float, y: Float) { val p = PointF(x, y); pending += current to p; current = p }
        override fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) { current = PointF(x3, y3) }
        override fun getCurrentPoint(): PointF = current
        override fun closePath() { start?.let { pending += current to it; current = it } }
        override fun endPath() { pending.clear(); pendingRects.clear() }
        override fun strokePath() = commit()
        override fun fillPath(windingRule: Path.FillType) = commit()
        override fun fillAndStrokePath(windingRule: Path.FillType) = commit()
        override fun shadingFill(shadingName: COSName) {}

        private fun commit() {
            for ((a, b) in pending) {
                val box = g.rectToBox(pageIdx, a.x, a.y, b.x, b.y)
                if (box.h <= 1.5f && box.w >= 30f) lines += box.copy(h = 1f)
            }
            for (r in pendingRects) {
                val xs = r.map { it.x }; val ys = r.map { it.y }
                val box = g.rectToBox(pageIdx, xs.min(), ys.min(), xs.max(), ys.max())
                when {
                    box.h <= 2f && box.w >= 30f -> lines += box.copy(h = 1f)
                    box.w >= 4f && box.h >= 4f -> rects += box
                }
            }
            pending.clear(); pendingRects.clear(); path.clear()
        }
    }

    private fun detectFlat(page: Int, words: List<Word>, vec: VectorScan?, g: PageGeom, pageSpots: List<SignSpot>, isForm: Boolean): List<FormField> {
        val out = mutableListOf<FormField>()
        val pageW = g.displayW
        fun inSpot(b: Box) = pageSpots.any { overlaps(it.box, b, 0.2f) || (abs(it.box.bottom - b.y) < 8f && b.x < it.box.right && b.right > it.box.x) }
        fun free(b: Box) = out.none { overlaps(it.box, b, 0.3f) } && !inSpot(b)
        fun emptyInside(b: Box) = words.none { w -> w.cy in b.y..b.bottom && w.x < b.right - 2f && w.right > b.x + 2f && w.text.none { it in FILLER_CHARS } }
        fun textJustAbove(line: Box) = words.any { w -> w.bottom in (line.y - 14f)..(line.y + 2f) && w.x < line.right && w.right > line.x && w.text.none { it in FILLER_CHARS } }

        // a) Cajas dibujadas vacías: casillas y recuadros de texto
        for (r in vec?.rects.orEmpty()) {
            val square = abs(r.w - r.h) < 2.5f && r.w in 5f..16f
            val textBox = r.w >= 40f && r.h in 11f..40f && r.w < pageW * 0.9f
            if (!(square || textBox) || !emptyInside(r) || !free(r)) continue
            out += FormField("", r, if (square) FieldType.CHECKBOX else FieldType.TEXT, source = FieldSource.DETECTED, confidence = if (square) 0.7f else 0.6f)
        }
        // b) Glifos de casilla (☐ □ ❏)
        for (w in words) if (w.text.trim().length == 1 && w.text.trim()[0] in BOX_CHARS) {
            val b = Box(page, w.x, w.y, max(w.w, 8f), max(w.h, 8f))
            if (free(b)) out += FormField("", b, FieldType.CHECKBOX, source = FieldSource.DETECTED, confidence = 0.75f)
        }
        val boxes = out.map { it.box }
        // c) Rayas «____» y puntos «.....» en el texto
        for (w in words) {
            val t = w.text
            val fillerRun = t.count { it in FILLER_CHARS }
            if (fillerRun >= 3 && fillerRun >= t.length * 0.8f) {
                val toTheRight = words.filter { abs(it.cy - w.cy) < 5f && it.x >= w.right - 1f }.map { it.text }
                if (Fillers.isIndexLeader(t, toTheRight)) continue
                // Los puntos que terminan en una casilla solo guían la vista hasta ella («Hijos ........ ☐»)
                if ('…' in t && boxes.any { abs(it.cy - w.cy) < 9f && it.x - w.right in -2f..16f }) continue
                val b = Box(page, w.x, w.bottom - 15f, w.w, 15f)
                if (b.w >= 18f && free(b)) out += FormField("", b, FieldType.TEXT, source = FieldSource.DETECTED, confidence = 0.8f)
            }
        }
        if (isForm) return out // lo que sigue son indicios más débiles
        // d) Rayas dibujadas sin texto encima
        for (l in vec?.lines.orEmpty()) {
            if (l.w > pageW * 0.85f) continue // bordes de tabla / separadores de página
            if (textJustAbove(l)) continue
            val b = Box(page, l.x, l.y - 15f, l.w, 15f)
            val labelNear = words.any { w -> abs(w.bottom - l.y) < 14f && w.right <= l.x + 4f && l.x - w.right < 160f }
            if (labelNear && free(b)) out += FormField("", b, FieldType.TEXT, source = FieldSource.DETECTED, confidence = 0.6f)
        }
        // e) «Etiqueta:» seguida de un hueco grande en la misma línea
        val rows = words.groupBy { (it.cy / 6f).toInt() }
        for (w in words) {
            if (!w.text.trimEnd().endsWith(":")) continue
            if (w.text.length < 3) continue
            val sameRow = (rows[(w.cy / 6f).toInt()].orEmpty() + rows[(w.cy / 6f).toInt() + 1].orEmpty())
                .filter { abs(it.cy - w.cy) < 5f && it.x > w.right + 1f }
            val next = sameRow.minByOrNull { it.x }
            val end = next?.x?.minus(6f) ?: (pageW - 30f)
            val gap = end - (w.right + 4f)
            if (gap < 60f) continue
            if (next != null && next.text.any { it in FILLER_CHARS }) continue // ya cubierto por c)
            val b = Box(page, w.right + 4f, w.y - 2f, min(gap, 320f), w.h + 4f)
            // «… en las siguientes direcciones Web:» y debajo los enlaces: no hay nada que escribir.
            if (words.any { it.y - w.y in 6f..18f && it.text.startsWith("http") }) continue
            if (free(b)) out += FormField("", b, FieldType.TEXT, source = FieldSource.DETECTED, confidence = 0.5f)
        }
        return out
    }

    // ------------------------------------------------------------------------------------
    // Huecos de firma por texto
    // ------------------------------------------------------------------------------------

    private fun signatureCues(page: Int, words: List<Word>, fields: MutableList<FormField>, frames: List<Box>, g: PageGeom): List<SignSpot> {
        val out = mutableListOf<SignSpot>()
        // Sin las palabras escritas de lado («Firma (9)» en el margen): solo dan nombre al apartado.
        val level = words.filter { it.readable && (it.text.length < 3 || it.w >= it.text.length * it.h * 0.35f) }
        val tw = level.map { SignCues.TextWord(it.text, it.x, it.y, it.w, it.h) }
        val taken = words.map { Box(page, it.x, it.y, it.w, it.h) } + fields.map { it.box }.filter { it.page == page }
        val size = PageSize(g.displayW, g.displayH)
        val labels = SignCues.labels(tw) { it in SIG_WORDS }
        val (names, titles) = labels.partition { it.isName }
        for (l in titles + names) {
            val box = Box(page, l.x, l.y, l.right - l.x, l.bottom - l.y)
            // «Firma del solicitante» y, más abajo, «Fdo.:» son la misma firma.
            val same = l.isName && titles.any { t -> l.y > t.y && l.y - t.bottom < 120f && l.x < t.x + 120f && l.right > t.x - 20f }
            if (same) continue
            // «Firmas:» y debajo un recuadro por firmante, con quién es en el nombre del campo.
            if (l.text.trim().lowercase().startsWith("firmas")) for (f in SignSpots.boxesUnder(box, fields)) {
                fields -= f
                val who = f.acroName.orEmpty().substringAfterLast('.')
                out += SignSpot("", f.box, SpotKind.SIGNATURE, SpotSource.TEXT_CUE, "Firma: $who".take(80), 0.7f, other = SignSpots.isOther(who))
            }
            // El recuadro de la firma puede ser un campo de texto sin nombre: ahí se firma, no se escribe.
            val field = if (l.isName) null else SignSpots.boxUnder(box, fields)
            if (field != null) fields -= field
            val free = field?.box ?: SignSpots.freeBox(box, above = l.isName, taken + out.map { it.box }, size, frames) ?: continue
            val reach = if (l.isName) 120f else 60f
            val heading = level.filter { it.bottom <= l.y && l.y - it.bottom < reach && it.x < l.x + 130f && it.right > l.x - 20f }.joinToString(" ") { it.text }
            out += SignSpot("", free, SpotKind.SIGNATURE, SpotSource.TEXT_CUE, l.text.take(80), 0.7f, other = SignSpots.isOther(l.text, heading))
        }
        // Cierre de contrato: «… en prueba de conformidad, firman…» y una columna por parte.
        for (b in SignCues.conformitySpots(page, tw, g.displayW, g.displayH)) {
            if (out.none { overlaps(it.box, b, 0.2f) }) out += SignSpot("", b, SpotKind.SIGNATURE, SpotSource.TEXT_CUE, "Firma de una de las partes", 0.6f)
        }
        return out
    }

    // ------------------------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------------------------

    private fun nearbyText(b: Box, allWords: List<Word>): String {
        val words = allWords.filter { it.readable }
        val left = words.filter { w -> abs(w.cy - b.cy) < max(6f, b.h / 2f) && w.right <= b.x + 3f && b.x - w.right < 220f && w.text.none { it in FILLER_CHARS } }
            .sortedBy { it.x }.takeLast(7).joinToString(" ") { it.text }
        val above = words.filter { w -> w.bottom in (b.y - 26f)..(b.y + 2f) && w.x < b.right && w.right > b.x - 10f && w.text.none { it in FILLER_CHARS } }
            .sortedBy { it.x }.take(8).joinToString(" ") { it.text }
        val right = words.filter { w -> abs(w.cy - b.cy) < 5f && w.x >= b.right - 1f && w.x - b.right < 80f }
            .sortedBy { it.x }.take(4).joinToString(" ") { it.text }
        return buildList {
            if (left.isNotBlank()) add("izquierda: «$left»")
            if (above.isNotBlank()) add("encima: «$above»")
            if (right.isNotBlank()) add("derecha: «$right»")
        }.joinToString("; ")
    }

    private fun provisionalLabel(near: String): String {
        val m = Regex("izquierda: «([^»]*)»").find(near)?.groupValues?.get(1)
            ?: Regex("encima: «([^»]*)»").find(near)?.groupValues?.get(1)
            ?: return ""
        return m.trim().trimEnd(':', '.', ' ').take(40)
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = input.read(buf); if (n <= 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val FILLER_CHARS = Fillers.CHARS
        private const val FORM_FIELDS = 20
        const val BOX_CHARS = "☐□❏❑▢◻"
        private val SIG_WORDS = setOf("firma", "firmas", "fdo", "fdo.", "firmado", "signature", "signed", "firma:", "rubrica")

        fun overlaps(a: Box, b: Box, minIou: Float): Boolean {
            if (a.page != b.page) return false
            val ix = max(0f, min(a.right, b.right) - max(a.x, b.x))
            val iy = max(0f, min(a.bottom, b.bottom) - max(a.y, b.y))
            val inter = ix * iy
            if (inter <= 0f) return false
            val smaller = min(a.w * a.h, b.w * b.h).coerceAtLeast(1f)
            return inter / smaller >= minIou
        }
    }
}
