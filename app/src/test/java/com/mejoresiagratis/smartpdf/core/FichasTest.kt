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

    @Test fun `la documentacion de las fichas usa preguntas que existen y no repite nombres`() {
        for (f in Fichas.all.filter { it.papers.isNotEmpty() }) {
            val ids = (f.questions + f.paperQuestions).map { it.id }
            assertEquals(f.name, ids.size, ids.toSet().size)
            assertEquals(f.name, f.papers.size, f.papers.map { it.name }.toSet().size)
            assertTrue(f.name, f.papers.all { p -> (p.anyOf + p.andAnyOf).all { it in ids } && (p.anyOf.isNotEmpty() || p.andAnyOf.isEmpty()) })
            assertTrue(f.name, f.paperQuestions.all { it.id.startsWith(DocRules.EXTRA_ID) })
            // No debe salir «¿Con qué documento te identificas?» por papeles de otra persona.
            assertTrue(f.name, DocKinds.idChoices(f.profileFor(null).requiredDocs).isEmpty())
        }
    }

    @Test fun `la documentacion cambia con las respuestas, tambien sin IA`() {
        val s = Fichas.apply(schema(hashOf("EX-03")))
        fun shown(vararg yes: String): List<String> {
            var a = s.asked!!.questions.filter { it.group.isEmpty() }.associate { it.id to Answer.NO }
            for (id in yes) a = Relevance.answer(s.asked!!, a, id, Answer.YES)
            return s.profile!!.requiredDocs.map { it.name }.filter { Relevance.docNeed(it, s.docRules, s.guide, a) != Need.NOT_NEEDED }
        }
        val home = shown("inicial", "doc:hogar")
        assertTrue(home.any { it.startsWith("Última declaración de la renta") })
        assertTrue(home.none { it.startsWith("Escritura") || it.startsWith("Resolución") })
        // En una renovación no se pide nada de la empresa, aunque se dejara contestado.
        assertEquals(listOf("Pasaporte", "Resolución"), shown("renovacion", "doc:sociedad", "doc:prestacion").map { it.substringBefore(' ') })
    }

    @Test fun `la ficha conserva lo que la IA dijo del documento`() {
        val s = Fichas.apply(Fichas.apply(schema(hashOf("EX-11")).copy(profile = DocProfile(title = "Larga duración", purpose = "Para…", tips = listOf("Plazo")))))
        assertEquals("Larga duración", s.profile!!.title)
        assertEquals("Para…", s.profile!!.purpose)
        assertEquals(1, s.profile!!.tips.count { it == "Plazo" })
    }
}
