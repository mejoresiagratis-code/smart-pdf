package com.mejoresiagratis.smartpdf.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ReadingTest {

    private fun f(id: String, label: String = "", x: Float = 0f, format: String = "text", link: String = "", source: FieldSource = FieldSource.DETECTED) =
        FormField(id = id, box = Box(0, x, 0f, 50f, 10f), label = label, format = format, linkKey = link, source = source)

    @Test fun poneLosNombresQueLleganDeUnaPagina() {
        val sent = listOf(f("a"), f("b", x = 100f))
        val out = Reading.put(sent, sent, listOf(f("a", "Nombre")))
        assertEquals(listOf("Nombre", ""), out.map { it.label })
    }

    @Test fun loQueCorrigioLaPersonaMientrasTantoGana() {
        val sent = listOf(f("a"), f("b", x = 100f))
        val now = listOf(sent[0].copy(label = "Mi nombre"), sent[1].copy(hidden = true))
        val out = Reading.put(now, sent, listOf(f("a", "Nombre"), f("b", "Apellido", x = 100f)))
        assertEquals("Mi nombre", out[0].label)
        assertEquals(true, out[1].hidden)
    }

    @Test fun losHuecosNuevosSeAnadenUnaVezYNoSobreLosDibujados() {
        val sent = listOf(f("a"))
        val now = sent + f("u1", "Mío", x = 200f, source = FieldSource.USER)
        val read = listOf(f("a01_01", x = 205f, source = FieldSource.AI), f("a01_02", x = 400f, source = FieldSource.AI))
        val once = Reading.put(now, sent, read)
        assertEquals(listOf("a", "u1", "a01_02"), once.map { it.id })
        assertEquals(once, Reading.put(once, sent, read))
    }

    @Test fun loEscritoAntesDeSaberElFormatoSeCompruebaYSeCopia() {
        val before = listOf(f("a"), f("b", x = 100f), f("c", x = 200f))
        val after = before.map { it.copy(format = "nif", linkKey = "nif_titular") }
        val typed = mapOf("a" to Merger.manual(before[0], "12345678A", null), "c" to Merger.manual(before[2], "12345678Z", null))
        val out = Reading.values(before, after, typed)
        assertNotNull(out.getValue("a").message)
        assertEquals("12345678A", out.getValue("b").value)
        assertEquals("12345678Z", out.getValue("c").value)
        assertNull(out.getValue("c").message)
    }

    @Test fun soloSeRepiteLoQueSeRechazoSinAtender() {
        assertEquals(3000L, Retry.waitMs(429, "3", "", 1))
        assertNull(Retry.waitMs(429, null, "", 1))
        assertNull(Retry.waitMs(429, "3", "insufficient_quota", 1))
        assertNull(Retry.waitMs(429, "600", "", 1))
        assertEquals(2000L, Retry.waitMs(529, null, "", 2))
        assertNull(Retry.waitMs(529, null, "", Retry.MAX_TRIES))
        assertNull(Retry.waitMs(200, null, "", 1))
        assertNull(Retry.waitMs(400, "1", "", 1))
    }

    @Test fun elResumenSeparaVersionesYNoCuentaLosFallosComoTiempo() {
        val all = listOf(
            AiTime("label_page", 4000, version = "a13"), AiTime("label_page", 8000, version = "a13"),
            AiTime("label_page", 90, version = "a13", ok = false), AiTime("label_page", 5000, version = "a14"),
            AiTime(AiTimes.SHOWN, 1200, version = "a13"), AiTime("ping", 10),
        )
        val s = AiTimes.summary(all)
        assertEquals(3, s.size)
        assertEquals("Ver el PDF: 1,2 s", AiTimes.text(s[0]))
        assertEquals("Nombrar los campos de una página: 6,0 s (2 veces, la más lenta 8,0 s) · 1 con fallo", AiTimes.text(s[1]))
    }

    @Test fun elResumenDiceCuantoSeTardaEnSubir() {
        val all = listOf(AiTime("label_page", 4000, sendMs = 1500), AiTime("label_page", 90, sendMs = 80, ok = false))
        assertEquals("Nombrar los campos de una página: 4,0 s · subir 1,5 s · 1 con fallo", AiTimes.text(AiTimes.summary(all).single()))
    }
}
