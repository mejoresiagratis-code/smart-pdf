package com.mejoresiagratis.smartpdf.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Base64
import androidx.core.graphics.createBitmap
import androidx.exifinterface.media.ExifInterface
import com.mejoresiagratis.smartpdf.core.DocKind
import com.mejoresiagratis.smartpdf.core.FieldType
import com.mejoresiagratis.smartpdf.core.FormField
import com.mejoresiagratis.smartpdf.core.Match
import com.mejoresiagratis.smartpdf.core.SourceDoc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

/**
 * Busca, en UN documento aportado, el valor de todos los campos del formulario.
 *
 * Una llamada por documento (en paralelo desde el ViewModel): cada documento aparece en
 * pantalla en cuanto termina, se puede reintentar solo, y cada dato sabe de qué documento sale.
 * La lista de campos va en el texto de sistema, que es igual para todos los documentos del
 * trámite y por eso el proxy lo cachea. Cruzar los documentos lo hace después
 * [com.mejoresiagratis.smartpdf.core.Merger], en código.
 */
class DocExtractor(private val proxy: ClaudeProxy) {

    data class Result(val docType: String, val matches: List<Match>)

    suspend fun extract(doc: SourceDoc, fields: List<FormField>): Result {
        val blocks = withContext(Dispatchers.IO) { load(File(doc.path), doc.mime) }
        if (blocks.isEmpty()) throw ClaudeException("No se pudo leer «${doc.name}»")
        val out = proxy.call(
            task = "extract_doc",
            system = systemFor(fields),
            content = blocks + Block.Text("Documento: «${doc.name}».${declared(doc)} Devuelve todas las coincidencias con los campos."),
            schema = SCHEMA,
        )
        val ids = fields.map { it.id }.toSet()
        val matches = out.list("matches").mapNotNull { m ->
            val id = m.s("field_id")
            val v = m.s("value").trim()
            if (id !in ids || v.isEmpty()) null
            else Match(id, v, doc.id, doc.name, m.i("page"), m.s("quote").take(300), m.s("confidence").ifBlank { "media" })
        }
        return Result(out.s("doc_type"), matches)
    }

    // ------------------------------------------------------------------------------------

    /** Lo que la persona dijo al subirlo. Es una pista: la IA debe decir lo que ve de verdad. */
    private fun declared(doc: SourceDoc): String {
        val kind = doc.kind?.takeIf { it != DocKind.OTHER }?.label
        val need = doc.forNeed.takeIf { it.isNotBlank() }
        return buildString {
            if (kind != null) append(" Quien lo sube dice que es: $kind; si ves que es otro, dilo en doc_type.")
            if (need != null) append(" Lo aporta como «$need»: usa sus datos solo en los campos de esa persona o concepto.")
        }
    }

    private fun systemFor(fields: List<FormField>): String = buildString {
        append(SYSTEM)
        append("\n\nCAMPOS DEL FORMULARIO (id | etiqueta | qué dato va | formato | de quién | tipo):\n")
        for (f in fields) {
            append(f.id).append(" | ").append(f.label.ifBlank { "(sin etiqueta)" })
            append(" | ").append(f.meaning.ifBlank { f.nearbyText.take(120) })
            append(" | ").append(f.format)
            append(" | ").append(f.owner.ifBlank { "-" })
            append(" | ").append(
                when (f.type) {
                    FieldType.CHECKBOX -> "casilla (value: \"sí\" o \"no\")"
                    FieldType.RADIO -> "opción «${f.label}» de un grupo (value: \"sí\" si es la que corresponde)"
                    FieldType.CHOICE -> "desplegable, opciones: ${f.options.joinToString(" / ")}"
                    else -> "texto"
                }
            )
            append('\n')
        }
    }

    private fun load(file: File, mime: String): List<Block> = when {
        mime == "application/pdf" -> readPdf(file)
        mime.startsWith("image/") -> listOfNotNull(loadImage(file))
        else -> emptyList()
    }

    /** PDF pequeño: se manda tal cual (Claude lee su texto y sus imágenes). Grande: se rasteriza. */
    internal suspend fun loadPdf(file: File): List<Block> = withContext(Dispatchers.IO) { readPdf(file) }

    private fun readPdf(file: File): List<Block> {
        val pages = runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { PdfRenderer(it).use { r -> r.pageCount } }
        }.getOrDefault(0)
        if (proxy.acceptsPdf && pages in 1..MAX_PDF_PAGES && file.length() < 20L * 1024 * 1024) {
            return listOf(Block.Pdf(Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)))
        }
        val out = mutableListOf<Block>()
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { r ->
                for (i in 0 until minOf(r.pageCount, MAX_RASTER_PAGES)) r.openPage(i).use { page ->
                    val s = 1800f / max(page.width, page.height)
                    val bmp = createBitmap((page.width * s).toInt().coerceAtLeast(1), (page.height * s).toInt().coerceAtLeast(1))
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    out += Block.Image("image/jpeg", bmp.toB64())
                    bmp.recycle()
                }
            }
        }
        return out
    }

    /** Foto: se corrige la orientación EXIF y se reduce a un tamaño que Claude no reescala. */
    private fun loadImage(file: File): Block? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, opts)
        var sample = 1
        while (max(opts.outWidth, opts.outHeight) / (sample * 2) >= 2000) sample *= 2
        val raw = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val rotation = runCatching {
            when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        val longSide = max(raw.width, raw.height)
        val scale = if (longSide > 2000) 2000f / longSide else 1f
        val m = Matrix().apply { if (rotation != 0f) postRotate(rotation); if (scale != 1f) postScale(scale, scale) }
        val bmp = if (rotation != 0f || scale != 1f) Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true) else raw
        val b64 = bmp.toB64()
        if (bmp !== raw) bmp.recycle()
        raw.recycle()
        return Block.Image("image/jpeg", b64)
    }

    private fun Bitmap.toB64(): String =
        Base64.encodeToString(ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray(), Base64.NO_WRAP)

    companion object {
        private const val MAX_PDF_PAGES = 40
        private const val MAX_RASTER_PAGES = 20

        private val SYSTEM = """
            Eres un experto en documentación española (DNI, NIE, pasaporte, tarjeta CIF, Modelo 036/037,
            certificados bancarios, nóminas, escrituras, contratos de alquiler, recibos, certificados
            de empadronamiento, vida laboral…). Recibes UN documento y la lista de campos de un
            formulario. Tu trabajo es encontrar en ESE documento el valor de cada campo que aparezca.

            Reglas:
            - Devuelve TODAS las apariciones útiles, no solo la mejor. Si un dato aparece dos veces con
              formatos distintos, devuélvelo una vez con el formato más completo.
            - Copia en «quote» el fragmento literal del documento donde aparece (máx. 120 caracteres).
            - «page» es la página del documento (1 si es una foto).
            - No inventes ni deduzcas datos que no están. Si un campo no aparece, no lo incluyas.
            - Respeta de quién es cada dato: no uses el domicilio del DNI como domicilio fiscal de una
              empresa, ni el IBAN de un arrendador como el del titular, salvo que el campo lo pida.
            - En el reverso del DNI o en la zona MRZ de un pasaporte, prefiere los datos de la MRZ
              si el texto impreso se lee mal.
            - Fechas en dd/mm/aaaa. IBAN y NIF sin espacios. Nombres tal cual aparecen.
            - Para casillas devuelve "sí" o "no" solo si el documento lo deja claro.
            - «doc_type»: qué documento es, en pocas palabras («DNI (anverso y reverso)», «Certificado
              de titularidad bancaria»). «holder»: a quién pertenece el documento.
            - confidence: alta si se lee claro y encaja sin duda con el campo; media si hay que
              interpretar; baja si la imagen es mala o el encaje es dudoso.
        """.trimIndent()

        private val SCHEMA: JsonObject = obj(
            "doc_type" to str(),
            "holder" to str(),
            "matches" to arr(obj(
                "field_id" to str(),
                "value" to str(),
                "page" to int(),
                "quote" to str(),
                "confidence" to enumOf("alta", "media", "baja"),
            )),
        )
    }
}
