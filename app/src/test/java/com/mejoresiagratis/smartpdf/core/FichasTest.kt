package com.mejoresiagratis.smartpdf.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FichasTest {
    private val representative = FormField(id = "rep", box = Box(0, 50f, 440f, 90f, 12f))
    private val name = FormField(id = "nombre", box = Box(0, 50f, 200f, 90f, 12f))

    private fun schema(hash: String) = FormSchema(hash, listOf(PageSize(595f, 842f)), listOf(name, representative), isAcroForm = true)
    private fun hashOf(name: String) = Fichas.all.first { it.name.startsWith(name) }.hash

    @Test fun `cada ficha usa solo sus propias preguntas y todas sirven para algo`() {
        for (f in Fichas.all) {
            val ids = f.questions.map { it.id }
            assertEquals(f.name, ids.size, ids.toSet().size)
            assertTrue(f.name, f.rules.all { r -> r.anyOf.isNotEmpty() && r.anyOf.all { it in ids } && r.quote.isNotBlank() })
            assertTrue(f.name, f.questions.all { q -> q.group.isNotEmpty() || f.rules.any { q.id in it.anyOf } })
            assertTrue(f.name, f.hash.matches(Regex("[0-9a-f]{64}")))
        }
        assertEquals(Fichas.all.size, Fichas.all.map { it.hash }.toSet().size)
    }

    @Test fun `solo se aplica a la version exacta del PDF`() {
        assertNull(Fichas.apply(schema("otro")).guide)
        val g = Fichas.apply(schema(hashOf("EX-17"))).guide!!
        val no = mapOf("representante" to Answer.NO)
        assertEquals(Need.NOT_NEEDED, Relevance.needOf(representative, g, no))
        assertEquals(Need.NORMAL, Relevance.needOf(name, g, no))
    }

    @Test fun `una ficha sin revisar ni frase comprobable avisa de que no se ha comprobado`() {
        val f = Fichas.all.first { it.name.startsWith("EX-17") }.copy(quotesInText = false)
        val no = mapOf("representante" to Answer.NO)
        fun need(f: Ficha) = Relevance.needOf(representative, f.guideFor(listOf(name, representative)), no)
        assertEquals(Need.LIKELY_NOT, need(f))
        assertEquals(Need.NOT_NEEDED, need(f.copy(reviewedOn = "3-1-2027")))
    }
}
