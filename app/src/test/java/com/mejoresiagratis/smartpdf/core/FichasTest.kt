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
            assertTrue(f.name, f.rules.all { r -> r.anyOf.isNotEmpty() && r.anyOf.all { it in ids } && r.quote.isNotBlank() == r.stated })
            assertTrue(f.name, f.questions.all { q -> q.group.isNotEmpty() || f.rules.any { q.id in it.anyOf } })
            if (f.hash.isEmpty()) assertTrue(f.name, f.title.isNotEmpty() && f.rules.all { it.between != null })
            else assertTrue(f.name, f.hash.matches(Regex("[0-9a-f]{64}")) && f.rules.all { it.bands.isNotEmpty() })
        }
        val hashes = Fichas.all.map { it.hash }.filter { it.isNotEmpty() }
        assertEquals(hashes.size, hashes.toSet().size)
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

    /** Un impreso con el texto del 145, una frase por línea cada 20 puntos. */
    private fun printed145(skip: String = "\u0000"): List<Printed> {
        val f = Fichas.all.first { it.name == "Modelo 145" }
        val phrases = f.title + f.rules.flatMap { listOf(it.between!!.from, it.quote, it.between!!.to) }
        return phrases.filter { skip !in it }.flatMapIndexed { i, p ->
            p.split(" ").mapIndexed { k, w -> Printed(w, Box(0, 40f + k * 30f, 100f + i * 20f, 28f, 8f)) }
        }
    }

    @Test fun `el 145 se reconoce por su texto y cada apartado por su frase`() {
        val words = printed145()
        fun rowOf(phrase: String) = PrintedText(words).find(phrase)!!.y
        val spouse = FormField(id = "conyuge", box = Box(0, 400f, rowOf("NIF del cónyuge") - 2f, 90f, 12f))
        val pension = FormField(id = "pension", box = Box(0, 400f, rowOf("Importe anual que está Vd.") - 2f, 90f, 12f))
        val s = FormSchema("otra copia", listOf(PageSize(595f, 842f)), listOf(name.copy(box = Box(0, 50f, 60f, 90f, 12f)), spouse, pension), isAcroForm = true)
        val g = Fichas.apply(s, words).guide!!
        val answers = g.questions.associate { it.id to Answer.NO } + ("pensiones" to Answer.YES)
        assertEquals(Need.NOT_NEEDED, Relevance.needOf(spouse, g, answers))
        assertEquals(Need.NEEDED, Relevance.needOf(pension, g, answers))
        assertEquals(Need.NORMAL, Relevance.needOf(name, g, answers))
    }

    @Test fun `si falta una frase del 145 no se aplica`() {
        val s = schema("otra copia")
        assertNull(Fichas.apply(s, printed145("ascendientes")).guide)
        assertNull(Fichas.apply(s).guide)
    }

    @Test fun `lo que rellena la oficina queda marcado`() {
        val office = FormField(id = "o", box = Box(0, 420f, 230f, 40f, 12f))
        val s = schema(hashOf("Subsidio")).copy(fields = listOf(name, office))
        assertEquals(listOf(false, true), Fichas.apply(s).fields.map { it.office })
    }
}
