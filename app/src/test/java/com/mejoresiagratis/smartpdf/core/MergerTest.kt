package com.mejoresiagratis.smartpdf.core

import org.junit.Assert.assertEquals
import org.junit.Test

class MergerTest {

    private fun f(id: String, format: String = "text", type: FieldType = FieldType.TEXT, meaning: String = "", owner: String = "") =
        FormField(id = id, box = Box(0, 0f, 0f, 10f, 10f), type = type, format = format, meaning = meaning, owner = owner)

    private fun m(field: String, raw: String, doc: String, conf: String = "alta") =
        Match(field, raw, doc, "doc-$doc", 0, raw, conf)

    @Test fun dosDocumentosQueCoincidenConfirman() {
        val fields = listOf(f("a", "name"))
        val out = Merger.merge(fields, listOf(m("a", "GARCIA LOPEZ, JUAN", "1"), m("a", "Juan García López", "2")), emptyMap())
        assertEquals(ValueStatus.CONFIRMED, out.getValue("a").status)
        assertEquals(1, out.getValue("a").candidates.size)
    }

    @Test fun unaFuenteSinValidarQuedaParaRevisar() {
        val out = Merger.merge(listOf(f("a")), listOf(m("a", "algo", "1")), emptyMap())
        assertEquals(ValueStatus.SINGLE, out.getValue("a").status)
    }

    @Test fun unaFuenteValidadaConfirma() {
        val out = Merger.merge(listOf(f("a", "nif")), listOf(m("a", "12345678Z", "1")), emptyMap())
        assertEquals(ValueStatus.CONFIRMED, out.getValue("a").status)
    }

    @Test fun valoresDistintosSonConflicto() {
        val out = Merger.merge(listOf(f("a", "iban")), listOf(
            m("a", "ES9121000418450200051332", "1"),
            m("a", "ES7620770024003102575766", "2"),
        ), emptyMap())
        assertEquals(ValueStatus.CONFLICT, out.getValue("a").status)
    }

    @Test fun loInvalidoNoGanaAloValido() {
        val out = Merger.merge(listOf(f("a", "nif")), listOf(m("a", "12345678A", "1"), m("a", "12345678Z", "2")), emptyMap())
        assertEquals("12345678Z", out.getValue("a").value)
    }

    @Test fun soloInvalidoSeMarca() {
        val out = Merger.merge(listOf(f("a", "nif")), listOf(m("a", "12345678A", "1")), emptyMap())
        assertEquals(ValueStatus.INVALID, out.getValue("a").status)
    }

    @Test fun loManualNuncaSePisa() {
        val field = f("a")
        val prev = mapOf("a" to Merger.manual(field, "mío", null))
        val out = Merger.merge(listOf(field), listOf(m("a", "otro", "1")), prev)
        assertEquals("mío", out.getValue("a").value)
        assertEquals(ValueStatus.MANUAL, out.getValue("a").status)
        assertEquals(1, out.getValue("a").candidates.size)
    }

    @Test fun gemelosHeredanElValor() {
        val fields = listOf(f("a", "nif", meaning = "DNI", owner = "titular"), f("b", "nif", meaning = "DNI", owner = "titular"))
        val out = Merger.merge(fields, listOf(m("a", "12345678Z", "1")), emptyMap())
        assertEquals("12345678Z", out.getValue("b").value)
    }

    @Test fun casillasYRadios() {
        val fields = listOf(f("c", type = FieldType.CHECKBOX), f("r", type = FieldType.RADIO))
        val out = Merger.merge(fields, listOf(m("c", "sí", "1"), m("r", "no", "1")), emptyMap())
        assertEquals(Merger.CHECKED, out.getValue("c").value)
        assertEquals("", out.getValue("r").value)
    }
}
