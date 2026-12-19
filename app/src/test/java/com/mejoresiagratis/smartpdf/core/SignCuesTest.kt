package com.mejoresiagratis.smartpdf.core

import com.mejoresiagratis.smartpdf.core.SignCues.TextWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignCuesTest {

    /** Una línea de texto a partir de [x0], palabras de 6 pt por letra. */
    private fun line(y: Float, text: String, x0: Float = 80f): List<TextWord> {
        var x = x0
        return text.split(" ").map { t -> TextWord(t, x, y, t.length * 6f, 10f).also { x += t.length * 6f + 4f } }
    }

    private val isSig: (String) -> Boolean = { it in setOf("firma", "fdo", "firmado") }

    @Test fun firma_dentro_de_un_parrafo_no_es_etiqueta() {
        val l = line(100f, "Este contrato entrará en vigor en la fecha de su firma y permanecerá vigente durante el plazo")
        assertFalse(l.indices.any { SignCues.isLabel(l, it, isSig) })
    }

    @Test fun etiquetas_de_firma() {
        val a = line(100f, "Firma del solicitante")
        assertTrue(SignCues.isLabel(a, 0, isSig))
        val b = line(100f, "Fdo.: Nombre y apellidos")
        assertTrue(SignCues.isLabel(b, 0, isSig))
        val c = line(100f, "Firmado por: CN=EMPRESA")
        assertFalse(SignCues.isLabel(c, 0, isSig))
    }

    @Test fun firma_bajo_cada_parte_tras_la_formula_de_conformidad() {
        val words = line(283f, "Y como prueba de conformidad con todo lo que antecede, firman el presente documento") +
            line(296f, "por duplicado y a un solo efecto en Madrid, a 19 de diciembre de 2026.") +
            line(333f, "XFERA MÓVILES, S.A.U.") + line(333f, "ORANGE ESPAGNE, S.A.", 346f) +
            line(353f, "Sergio Arroyo") + line(353f, "Sergio Arroyo", 346f) +
            line(624f, "EL DISTRIBUIDOR")
        val spots = SignCues.conformitySpots(0, words, 595f, 842f)
        assertEquals(3, spots.size)
        assertTrue(spots.take(2).all { it.y > 363f && it.y < 380f })
        assertTrue(spots[2].y > 634f)
    }
}
