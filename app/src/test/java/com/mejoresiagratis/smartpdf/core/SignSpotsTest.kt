package com.mejoresiagratis.smartpdf.core

import com.mejoresiagratis.smartpdf.core.SignCues.TextWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignSpotsTest {
    private val page = PageSize(595f, 842f)
    private val cue: (String) -> Boolean = { it in setOf("firma", "fdo") }

    private fun line(y: Float, text: String, x0: Float): List<TextWord> {
        var x = x0
        return text.split(" ").map { t -> TextWord(t, x, y, t.length * 4f, 6f).also { x += t.length * 4f + 3f } }
    }

    private fun spot(id: String, box: Box, source: SpotSource = SpotSource.AI, label: String = "Firma") =
        SignSpot(id, box, SpotKind.SIGNATURE, source, label)

    @Test fun `en Fecha y firma solo el recuadro grande es la firma`() {
        val small = Box(0, 30f, 720f, 120f, 10f)
        assertFalse(SignSpots.isSignatureBox("Fecha y firma", small))
        assertFalse(SignSpots.isSignatureBox("firma_localidad", small.copy(h = 30f)))
        assertFalse(SignSpots.isSignatureBox("firma.nombre", small.copy(h = 30f)))
        assertTrue(SignSpots.isSignatureBox("Firma", small.copy(h = 39f)))
    }

    @Test fun `la etiqueta sigue en las lineas de debajo y dice quien firma`() {
        val words = line(742f, "Firma del perceptor:", 32f) + line(742f, "Firma autorizada y sello", 309f) +
            line(749f, "de la empresa o entidad", 309f) + line(756f, "pagadora:", 309f)
        val labels = SignCues.labels(words, cue)
        assertEquals(listOf("Firma del perceptor:", "Firma autorizada y sello de la empresa o entidad pagadora:"), labels.map { it.text })
        assertEquals(listOf(false, true), labels.map { SignSpots.isOther(it.text) })
        assertTrue(SignSpots.isOther("FIRMA:", "DILIGENCIA DE NOTIFICACIÓN"))
        assertFalse(SignSpots.isOther("Firma del solicitante o representante"))
    }

    @Test fun `una etiqueta larga en mayusculas tambien vale`() {
        val l = SignCues.labels(line(538f, "FIRMA DEL SOLICITANTE ( o representante legal, en su caso)", 266f), cue).single()
        assertFalse(SignSpots.isOther(l.text))
    }

    @Test fun `un titulo numerado o una frase no son sitios para firmar`() {
        assertTrue(SignCues.labels(line(400f, "9. FIRMA DE LA SOLICITUD", 50f), cue).isEmpty())
        assertTrue(SignCues.labels(line(400f, "FIRMA del solicitante.", 50f), cue).isEmpty())
    }

    @Test fun `el hueco no pisa la fecha ni el nombre`() {
        val label = Box(0, 32f, 742f, 47f, 6f)
        val date = Box(0, 32f, 724f, 240f, 8f)
        val name = Box(0, 32f, 774f, 240f, 6f)
        val free = SignSpots.freeBox(label, above = false, listOf(date, name), page)!!
        assertTrue(free.y >= date.bottom && free.bottom <= name.y && free.h >= 18f)
        assertNull(SignSpots.freeBox(label, above = false, listOf(date, name.copy(y = 750f), Box(0, 80f, 700f, 500f, 80f)), page))
    }

    @Test fun `fuera los huecos sobre campos y los que se pisan`() {
        val day = FormField(id = "dia", box = Box(0, 150f, 724f, 20f, 10f))
        val out = SignSpots.clean(
            listOf(
                spot("sobre el campo", day.box),
                spot("ia", Box(0, 60f, 740f, 150f, 30f)),
                spot("texto", Box(0, 80f, 738f, 170f, 36f), SpotSource.TEXT_CUE),
                spot("empresa", Box(0, 370f, 738f, 170f, 36f), SpotSource.TEXT_CUE, "Firma y sello de la empresa"),
            ),
            listOf(day),
        )
        assertEquals(listOf("texto", "empresa"), out.map { it.id })
        assertEquals(listOf(false, true), out.map { it.other })
    }

    @Test fun `el campo grande bajo la etiqueta es la firma aunque no lo diga su nombre`() {
        val label = Box(0, 260f, 366f, 90f, 9f)
        val sign = FormField(id = "Texto90", box = Box(0, 260f, 377f, 250f, 50f), source = FieldSource.ACROFORM)
        val date = FormField(id = "dia", box = Box(0, 260f, 377f, 100f, 14f), source = FieldSource.ACROFORM)
        assertEquals("Texto90", SignSpots.boxUnder(label, listOf(date, sign))?.id)
        assertNull(SignSpots.boxUnder(label, listOf(date, sign.copy(box = sign.box.copy(y = 420f)))))
    }

    @Test fun `bajo Firmas hay un recuadro por firmante`() {
        val label = Box(0, 72f, 722f, 30f, 8f)
        val legal = FormField(id = "r", box = Box(0, 221f, 732f, 170f, 39f), type = FieldType.MULTILINE, source = FieldSource.ACROFORM)
        val date = FormField(id = "f", box = Box(0, 128f, 699f, 400f, 17f), source = FieldSource.ACROFORM)
        assertEquals(listOf("r"), SignSpots.boxesUnder(label, listOf(date, legal)).map { it.id })
        assertTrue(SignSpots.isOther("Representante legal si procede"))
    }
}
