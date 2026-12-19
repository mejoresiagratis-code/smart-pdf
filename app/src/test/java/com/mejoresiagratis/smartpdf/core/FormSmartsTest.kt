package com.mejoresiagratis.smartpdf.core

import com.mejoresiagratis.smartpdf.core.FormSmarts.Ymd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FormSmartsTest {

    private val today = Ymd(2026, 3, 5)

    private fun field(id: String, page: Int = 0, y: Float = 100f, link: String = "", today: String = "", fmt: String = "", format: String = "text") =
        FormField(id, Box(page, 50f, y, 120f, 16f), linkKey = link, today = today, dateFormat = fmt, format = format)

    @Test fun formatos_de_fecha() {
        assertEquals("05/03/2026", FormSmarts.formatDate(today, ""))
        assertEquals("05-03-26", FormSmarts.formatDate(today, "dd-mm-aa"))
        assertEquals("5 de marzo de 2026", FormSmarts.formatDate(today, "d de mmmm de aaaa"))
        assertEquals("Madrid, a 05 de mar de 2026", FormSmarts.formatDate(today, "Madrid, a dd de mmm de aaaa"))
        assertEquals("05032026", FormSmarts.formatDate(today, "ddmmaaaa"))
        assertEquals("2026-03-05", FormSmarts.formatDate(today, "yyyy-mm-dd"))
    }

    @Test fun fecha_de_hoy_solo_en_huecos_vacios() {
        val fields = listOf(
            field("a", today = "full", fmt = "dd/mm/aaaa"),
            field("b", today = "day"),
            field("c", today = "month_name"),
            field("d", today = "full"),
            field("e"),
        )
        val prev = mapOf("d" to FieldValue("d", "01/01/2020", ValueStatus.MANUAL))
        val out = FormSmarts.applyToday(fields, prev, today)
        assertEquals("05/03/2026", out["a"]!!.value)
        assertEquals("05", out["b"]!!.value)
        assertEquals("marzo", out["c"]!!.value)
        assertEquals("01/01/2020", out["d"]!!.value)
        assertTrue("e" !in out)
    }

    @Test fun rellenar_uno_rellena_los_enlazados_con_su_formato() {
        val fields = listOf(
            field("f1", today = "full", fmt = "dd/mm/aaaa"),
            field("f2", page = 2, today = "full", fmt = "d de mmmm de aaaa"),
            field("n1", link = "NIF titular"),
            field("n2", page = 1, link = "nif_titular"),
            field("x"),
        )
        var v = FormSmarts.setLinked(fields, emptyMap(), fields[0], "7/4/2026")
        assertEquals("07/04/2026", v["f1"]!!.value)
        assertEquals("7 de abril de 2026", v["f2"]!!.value)
        assertEquals(ValueStatus.MANUAL, v["f2"]!!.status)
        v = FormSmarts.setLinked(fields, v, fields[2], "12345678Z")
        assertEquals(v["n1"]!!.value, v["n2"]!!.value)
        assertTrue("x" !in v)
    }

    @Test fun firma_propuesta_bajo_la_fecha_si_no_hay_ninguna_cerca() {
        val sizes = listOf(PageSize(595f, 842f), PageSize(595f, 842f))
        val fields = listOf(field("f1", page = 0, y = 700f, today = "full"), field("f2", page = 1, y = 300f, today = "full"))
        val existing = listOf(SignSpot("s1", Box(1, 60f, 330f, 160f, 40f)))
        val out = FormSmarts.signSpotsNearDates(fields, existing, sizes)
        assertEquals(1, out.size)
        assertEquals(0, out[0].box.page)
        assertTrue(out[0].box.y > 716f && out[0].box.bottom <= 842f)
    }
}
