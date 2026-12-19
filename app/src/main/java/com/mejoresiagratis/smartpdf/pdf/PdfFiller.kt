package com.mejoresiagratis.smartpdf.pdf

import com.mejoresiagratis.smartpdf.core.Box
import com.mejoresiagratis.smartpdf.core.FieldType
import com.mejoresiagratis.smartpdf.core.FieldValue
import com.mejoresiagratis.smartpdf.core.FormField
import com.mejoresiagratis.smartpdf.core.FormSchema
import com.mejoresiagratis.smartpdf.core.Merger
import com.mejoresiagratis.smartpdf.core.PageGeom
import com.mejoresiagratis.smartpdf.core.Placement
import com.mejoresiagratis.smartpdf.core.SpotKind
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDChoice
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Genera el PDF final, de forma determinista:
 *  - AcroForm: escribe en los campos reales con una fuente incrustada que tiene ñ y tildes, y
 *    regenera sus apariencias (con NeedAppearances muchos visores enseñan los campos vacíos).
 *  - PDF plano: dibuja el texto dentro de la caja de cada campo.
 *  - Estampa firmas, iniciales y fechas donde las colocó la persona.
 *  - Aplana el formulario para que lo que se ve sea exactamente lo que se firma.
 *  - Opcional: añade una hoja de auditoría con la huella SHA-256 del original.
 */
class PdfFiller(private val fontStream: () -> InputStream) {

    data class Result(val filled: Int, val failed: List<String>, val sha256: String)

    fun generate(
        source: File,
        schema: FormSchema,
        values: Map<String, FieldValue>,
        signaturePng: ByteArray?,
        initialsPng: ByteArray?,
        placements: List<Placement>,
        output: File,
        flatten: Boolean = true,
        auditPage: Boolean = false,
    ): Result {
        var filled = 0
        val failed = mutableListOf<String>()
        PDDocument.load(source).use { doc ->
            if (doc.isEncrypted) runCatching { doc.isAllSecurityToBeRemoved = true }
            val font: PDFont = fontStream().use { PDType0Font.load(doc, it, false) }
            val pages = doc.pages.toList()
            val geoms = pages.map { geomOf(it) }
            val acro = doc.documentCatalog.acroForm
            val fields = schema.visible
            val drawLater = mutableListOf<Pair<FormField, String>>()

            if (acro != null) {
                val da = prepareFont(acro, font)
                // Radios: un solo valor por grupo
                val radios = fields.filter { it.type == FieldType.RADIO && it.acroName != null }.groupBy { it.acroName!! }
                for ((name, group) in radios) {
                    val chosen = group.firstOrNull { Merger.truthy(values[it.id]?.value.orEmpty()) } ?: continue
                    val f = acro.getField(name) as? PDButton ?: continue
                    runCatching { f.setValue(chosen.onState ?: "Off"); filled++ }.onFailure { failed += chosen.label.ifBlank { name } }
                }
                for (ff in fields) {
                    val name = ff.acroName ?: continue
                    if (ff.type == FieldType.RADIO) continue
                    val v = values[ff.id]?.value.orEmpty()
                    val field = acro.getField(name) ?: continue
                    if (v.isBlank() && ff.type != FieldType.CHECKBOX) continue
                    val ok = runCatching {
                        when (field) {
                            is PDCheckBox -> if (Merger.truthy(v)) field.check() else field.unCheck()
                            is PDButton -> field.setValue(if (Merger.truthy(v)) ff.onState ?: "Off" else "Off")
                            is PDChoice -> field.setValue(exportValueFor(field, v))
                            is PDTextField -> {
                                field.defaultAppearance = da
                                val max = field.maxLen
                                field.setValue(if (max > 0 && v.length > max) v.take(max) else v)
                            }
                            else -> field.setValue(v)
                        }
                    }.isSuccess
                    if (ok) { if (v.isNotBlank()) filled++ } else drawLater += ff to v
                }
                runCatching { acro.setNeedAppearances(false) }
                if (flatten) runCatching { acro.flatten() }.onFailure { failed += "No se pudo aplanar el formulario" }
            }

            // Campos sin AcroForm (o que no admitieron el valor): se dibujan
            for (ff in fields) {
                if (ff.acroName != null) continue
                val v = values[ff.id]?.value.orEmpty()
                if (v.isBlank()) continue
                drawLater += ff to v
            }
            for ((ff, v) in drawLater) {
                val p = ff.box.page
                if (p !in pages.indices) continue
                val text = if (ff.type == FieldType.CHECKBOX || ff.type == FieldType.RADIO) {
                    if (Merger.truthy(v)) "X" else continue
                } else v
                runCatching {
                    PDPageContentStream(doc, pages[p], PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        drawText(cs, geoms[p], ff.box, text, font, ff.type)
                    }
                    filled++
                }.onFailure { failed += ff.label.ifBlank { ff.id } }
            }

            // Firmas, iniciales y fechas
            val sig = signaturePng?.let { PDImageXObject.createFromByteArray(doc, it, "firma") }
            val ini = initialsPng?.let { PDImageXObject.createFromByteArray(doc, it, "iniciales") } ?: sig
            for (pl in placements) {
                val p = pl.box.page
                if (p !in pages.indices) continue
                runCatching {
                    PDPageContentStream(doc, pages[p], PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        when (pl.kind) {
                            SpotKind.DATE -> drawText(cs, geoms[p], pl.box, pl.text, font, FieldType.TEXT)
                            SpotKind.INITIALS -> ini?.let { drawImage(cs, geoms[p], pl.box, it) }
                            SpotKind.SIGNATURE -> sig?.let { drawImage(cs, geoms[p], pl.box, it) }
                        }
                    }
                }.onFailure { failed += "Firma en la página ${p + 1}" }
            }

            if (auditPage) addAuditPage(doc, font, sha256(source), filled, placements)
            doc.save(output)
        }
        return Result(filled, failed, sha256(output))
    }

    /** Registra la fuente en el formulario y devuelve el /DA que la usa (tamaño automático). */
    private fun prepareFont(acro: PDAcroForm, font: PDFont): String {
        val res = acro.defaultResources ?: PDResources().also { acro.defaultResources = it }
        val name = res.add(font)
        val da = "/${name.name} 0 Tf 0 g"
        acro.defaultAppearance = da
        return da
    }

    private fun exportValueFor(field: PDChoice, v: String): String {
        val display = runCatching { field.optionsDisplayValues }.getOrNull().orEmpty()
        val export = runCatching { field.optionsExportValues }.getOrNull().orEmpty()
        val i = display.indexOfFirst { it.equals(v, ignoreCase = true) }
        return if (i >= 0 && i < export.size) export[i] else v
    }

    private fun geomOf(page: PDPage): PageGeom {
        val cb = page.cropBox ?: page.mediaBox
        return PageGeom(cb.lowerLeftX, cb.lowerLeftY, cb.width, cb.height, page.rotation)
    }

    /** Dibuja texto horizontal (tal como se ve) dentro de [box], reduciendo la letra si no cabe. */
    private fun drawText(cs: PDPageContentStream, g: PageGeom, box: Box, text: String, font: PDFont, type: FieldType) {
        val clean = text.replace(Regex("[\\r\\t]"), " ")
        val pad = 2f
        val lines: List<String>
        var size: Float
        if (type == FieldType.MULTILINE && box.h > 24f) {
            size = min(10f, box.h / 2.4f)
            lines = wrap(clean, font, size, box.w - pad * 2)
            while (lines.size * size * 1.2f > box.h && size > 5f) size -= 0.5f
        } else {
            size = min(box.h * 0.72f, 11f).coerceAtLeast(5f)
            val one = clean.replace("\n", " ")
            while (width(font, one, size) > box.w - pad * 2 && size > 5f) size -= 0.25f
            lines = listOf(one)
        }
        cs.setNonStrokingColor(0.05f, 0.08f, 0.2f)
        val angle = g.textAngle
        for ((i, line) in lines.withIndex()) {
            val baselineY = if (lines.size == 1) {
                // Centrado vertical; si la caja es la de una raya, el texto apoya sobre ella
                box.bottom - max(pad, (box.h - size) / 2f) - size * 0.05f
            } else box.y + pad + size * (i + 1) * 1.15f - size * 0.2f
            val x = if (type == FieldType.CHECKBOX || type == FieldType.RADIO)
                box.cx - width(font, line, size) / 2f else box.x + pad
            val (ux, uy) = g.toUser(x, baselineY)
            cs.beginText()
            cs.setFont(font, size)
            cs.setTextMatrix(Matrix.getRotateInstance(angle, ux, uy))
            cs.showText(line)
            cs.endText()
        }
    }

    private fun drawImage(cs: PDPageContentStream, g: PageGeom, box: Box, img: PDImageXObject) {
        val ar = img.height.toFloat() / img.width.toFloat().coerceAtLeast(1f)
        var w = box.w
        var h = w * ar
        if (h > box.h) { h = box.h; w = h / ar }
        val x = box.cx - w / 2f
        val bottom = box.cy + h / 2f
        val (ux, uy) = g.toUser(x, bottom)
        val a = g.textAngle
        val m = Matrix(
            (w * cos(a)).toFloat(), (w * sin(a)).toFloat(),
            (-h * sin(a)).toFloat(), (h * cos(a)).toFloat(),
            ux, uy,
        )
        cs.drawImage(img, m)
    }

    private fun width(font: PDFont, s: String, size: Float): Float =
        runCatching { font.getStringWidth(s) / 1000f * size }.getOrDefault(s.length * size * 0.5f)

    private fun wrap(text: String, font: PDFont, size: Float, maxW: Float): List<String> {
        val out = mutableListOf<String>()
        for (para in text.split("\n")) {
            var line = ""
            for (word in para.split(" ")) {
                val t = if (line.isEmpty()) word else "$line $word"
                if (width(font, t, size) <= maxW || line.isEmpty()) line = t else { out += line; line = word }
            }
            out += line
        }
        return out
    }

    private fun addAuditPage(doc: PDDocument, font: PDFont, originalHash: String, filled: Int, placements: List<Placement>) {
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        val now = SimpleDateFormat("dd/MM/yyyy HH:mm:ss (z)", Locale("es", "ES")).format(Date())
        val sigPages = placements.filter { it.kind != SpotKind.DATE }.map { it.box.page + 1 }.distinct().sorted()
        val lines = listOf(
            "Hoja de auditoría — SmartPDF",
            "",
            "Fecha y hora de generación: $now",
            "Campos rellenados: $filled",
            "Firma estampada en páginas: ${sigPages.joinToString(", ").ifEmpty { "—" }}",
            "Tipo de firma: firma electrónica simple (imagen manuscrita capturada en el dispositivo).",
            "",
            "Huella SHA-256 del documento original:",
            originalHash.chunked(32).joinToString("\n"),
            "",
            "Cualquier cambio posterior en el documento original daría una huella distinta.",
        ).flatMap { it.split("\n") }
        PDPageContentStream(doc, page).use { cs ->
            cs.setNonStrokingColor(0.05f, 0.08f, 0.1f)
            var y = page.mediaBox.height - 72f
            for ((i, l) in lines.withIndex()) {
                cs.beginText()
                cs.setFont(font, if (i == 0) 16f else 10.5f)
                cs.newLineAtOffset(60f, y)
                cs.showText(l)
                cs.endText()
                y -= if (i == 0) 26f else 16f
            }
        }
    }

    companion object {
        /** Fuente con ñ y tildes que ya trae pdfbox-android en sus assets. */
        const val FONT_ASSET = "com/tom_roush/pdfbox/resources/ttf/LiberationSans-Regular.ttf"

        fun sha256(f: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            f.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) { val n = input.read(buf); if (n <= 0) break; md.update(buf, 0, n) }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
