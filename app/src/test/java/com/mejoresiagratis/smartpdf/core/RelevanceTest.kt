package com.mejoresiagratis.smartpdf.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RelevanceTest {
    private val pdf = "Datos de los hijos o descendientes menores de 25 años que conviven\ncon el perceptor. Causa de la baja"
    private val real = "hijos o descendientes MENORES de 25 anos que conviven con el perceptor"

    private fun guide(quote: String = real, anyOf: List<String> = listOf("hijos")) = Relevance.verify(
        FormGuide(listOf(Question("hijos", "¿Hijos?"), Question("otra", "¿Otra?")), listOf(Rule(listOf("h1"), anyOf, quote))), pdf
    )

    private fun need(g: FormGuide, vararg a: Pair<String, Answer>) = Relevance.needOf("h1", g, mapOf(*a))

    @Test fun `la frase se busca sin acentos ni saltos de linea`() {
        assertTrue(Relevance.quoteInText(real, pdf))
        assertFalse(Relevance.quoteInText("hijos o descendientes menores de 2", pdf))
        assertFalse(Relevance.quoteInText("no hace falta rellenar este apartado", pdf))
        assertFalse(Relevance.quoteInText("de los hijos", pdf))
    }

    @Test fun `con frase real el no descarta y el si exige`() {
        assertEquals(Need.NOT_NEEDED, need(guide(), "hijos" to Answer.NO))
        assertEquals(Need.NEEDED, need(guide(), "hijos" to Answer.YES))
    }

    @Test fun `sin frase real se ve en gris pero avisando`() {
        assertEquals(Need.LIKELY_NOT, need(guide("solo si tienes hijos a tu cargo"), "hijos" to Answer.NO))
    }

    @Test fun `la IA no puede declararse respaldada por el PDF`() {
        val g = Relevance.verify(FormGuide(listOf(Question("hijos", "")), listOf(Rule(listOf("h1"), listOf("hijos"), "frase que no esta aqui", RuleSource.PDF))), pdf)
        assertEquals(Need.LIKELY_NOT, need(g, "hijos" to Answer.NO))
    }

    @Test fun `no lo se, sin contestar o pregunta inexistente quedan en duda`() {
        assertEquals(Need.DOUBT, need(guide()))
        assertEquals(Need.DOUBT, need(guide(), "hijos" to Answer.UNKNOWN))
        assertEquals(Need.DOUBT, need(guide(anyOf = listOf("fantasma")), "fantasma" to Answer.NO))
        assertEquals(Need.DOUBT, need(guide(anyOf = emptyList())))
        assertEquals(Need.DOUBT, need(guide(anyOf = listOf("hijos", "otra")), "hijos" to Answer.NO))
    }

    @Test fun `sin reglas el campo se trata como siempre`() =
        assertEquals(Need.NORMAL, Relevance.needOf("x", guide(), emptyMap()))

    @Test fun `entre dos reglas gana la mas prudente`() {
        val g = guide().let { it.copy(rules = it.rules + Rule(listOf("h1"), listOf("otra"), source = RuleSource.REVIEWED)) }
        assertEquals(Need.NEEDED, need(g, "hijos" to Answer.NO, "otra" to Answer.YES))
        assertEquals(Need.DOUBT, need(g, "hijos" to Answer.NO))
        assertEquals(Need.NOT_NEEDED, need(g, "hijos" to Answer.NO, "otra" to Answer.NO))
    }

    @Test fun `elegir un tramite descarta los otros y quitarlo los deja en duda`() {
        val g = FormGuide(listOf(Question("alta", "", "t"), Question("baja", "", "t"), Question("hijos", "")))
        val a = Relevance.answer(g, mapOf("hijos" to Answer.YES), "alta", Answer.YES)
        assertEquals(mapOf("hijos" to Answer.YES, "alta" to Answer.YES, "baja" to Answer.NO), a)
        val b = Relevance.answer(g, a, "baja", Answer.YES)
        assertEquals(Answer.NO, b["alta"])
        assertEquals(Answer.UNKNOWN, Relevance.answer(g, b, "baja", Answer.UNKNOWN)["alta"])
    }

    @Test fun `el progreso no cuenta lo que no aplica salvo que tenga valor`() {
        val fields = listOf("n", "h1").map { FormField(id = it, box = Box(0, 0f, 0f, 9f, 9f)) }
        val no = mapOf("hijos" to Answer.NO)
        assertEquals(1, Progress.of(Relevance.counted(fields, emptyMap(), guide(), no), emptyMap()).empty)
        val v = mapOf("h1" to Merger.manual(fields[1], "2010", null))
        assertEquals(2, Relevance.counted(fields, v, guide(), no).size)
        assertEquals(2, Relevance.counted(fields, emptyMap(), guide(), emptyMap()).size)
    }

    private fun field(id: String) = FormField(id = id, box = Box(0, 0f, 0f, 9f, 9f))

    @Test fun `lo que contesta la IA se pasa por numero y se comprueba`() {
        val g = Relevance.build(
            listOf(RawQuestion("Alta", true), RawQuestion("Baja", true), RawQuestion("¿Hijos?", false), RawQuestion("¿Sobra?", false)),
            listOf(RawRule(listOf(1, 99), listOf(3), real), RawRule(listOf(2), listOf(2), "causa que no sale en el papel")),
            listOf("a", "b"), pdf,
        )
        assertEquals(listOf("q1", "q2", "q3"), g.questions.map { it.id })
        assertEquals(listOf(listOf("a"), listOf("b")), g.rules.map { it.fieldIds })
        assertEquals(listOf(RuleSource.PDF, RuleSource.AI), g.rules.map { it.source })
        assertEquals(Need.NOT_NEEDED, Relevance.needOf("a", g, mapOf("q3" to Answer.NO)))
        assertEquals(Need.LIKELY_NOT, Relevance.needOf("b", g, mapOf("q2" to Answer.NO)))
    }

    @Test fun `una pregunta que no existe deja el campo en duda`() {
        val g = Relevance.build(listOf(RawQuestion("¿Hijos?", false)), listOf(RawRule(listOf(1), listOf(1, 7), real)), listOf("a"), pdf)
        assertEquals(Need.DOUBT, Relevance.needOf("a", g, mapOf("q1" to Answer.NO)))
    }

    @Test fun `sin reglas no se pregunta nada`() {
        val g = Relevance.build(listOf(RawQuestion("Alta", true), RawQuestion("Baja", true)), emptyList(), listOf("a"), pdf)
        assertEquals(FormGuide(), g)
    }

    @Test fun `lo de la oficina no cuenta, tampoco sin guia`() {
        val fields = listOf(field("n"), field("o").copy(office = true))
        assertEquals(listOf("n"), Relevance.counted(fields, emptyMap(), null, emptyMap()).map { it.id })
        assertTrue(Relevance.explain(fields[1], null, emptyMap())!!.contains("oficina"))
    }

    @Test fun `se explica quien dice que no hace falta`() {
        val f = field("h1")
        assertTrue(Relevance.explain(f, guide(), mapOf("hijos" to Answer.NO))!!.contains("Lo dice el formulario: «$real»"))
        assertTrue(Relevance.explain(f, guide(), emptyMap())!!.contains("¿Hijos?"))
        assertTrue(Relevance.explain(f, guide("no esta en el papel"), mapOf("hijos" to Answer.NO))!!.contains("No se ha podido comprobar"))
        assertTrue(Relevance.explain(f, guide(anyOf = emptyList()), emptyMap())!!.isNotBlank())
        assertEquals(null, Relevance.explain(f, guide(), mapOf("hijos" to Answer.YES)))
        assertEquals(null, Relevance.explain(field("x"), guide(), emptyMap()))
    }

    @Test fun `la frase vale aunque el PDF parta las palabras, pero no a medias en una cifra`() {
        val roto = "Rellenar só lo en el caso de ser per-sona distinta. Menores de 25 años"
        assertTrue(Relevance.quoteInText("Rellenar sólo en el caso de ser persona distinta", roto))
        assertFalse(Relevance.quoteInText("distinta. Menores de 2", roto))
    }

    @Test fun `un documento se oculta solo si todas sus preguntas son que no`() {
        val g = guide()
        val r = DocRules(g.questions, listOf(DocRule("Libro", listOf("hijos")), DocRule("Certificado", listOf("hijos", "otra")), DocRule("Raro", listOf("hijos", "?"))))
        fun need(doc: String, vararg a: Pair<String, Answer>) = Relevance.docNeed(doc, r, g, mapOf(*a))
        assertEquals(Need.NOT_NEEDED, need("Libro", "hijos" to Answer.NO))
        assertEquals(Need.NEEDED, need("Libro", "hijos" to Answer.YES))
        assertEquals(Need.DOUBT, need("Libro", "hijos" to Answer.UNKNOWN))
        assertEquals(Need.DOUBT, need("Certificado", "hijos" to Answer.NO))
        assertEquals(Need.DOUBT, need("Raro", "hijos" to Answer.NO))
        assertEquals(Need.NORMAL, need("DNI", "hijos" to Answer.NO))
        val otras = g.copy(questions = g.questions.take(1))
        assertEquals(Need.NORMAL, Relevance.docNeed("Libro", r, otras, mapOf("hijos" to Answer.NO)))
    }

    @Test fun `las preguntas de la documentacion se suman a las del formulario`() {
        val g = guide()
        val dis = Question("doc:1", "¿Discapacidad?")
        val r = DocRules(g.questions, listOf(DocRule("Certificado", listOf("doc:1"))), listOf(dis))
        val s = FormSchema("x", emptyList(), emptyList(), true, guide = g, docRules = r)
        assertEquals(g.questions + dis, s.asked!!.questions)
        assertEquals(g.questions, s.copy(docRules = r.copy(questions = emptyList())).asked!!.questions)
        val no = Relevance.answer(s.asked!!, emptyMap(), "doc:1", Answer.NO)
        assertEquals(Need.NOT_NEEDED, Relevance.docNeed("Certificado", r, g, no))
        assertEquals(Need.DOUBT, Relevance.docNeed("Certificado", r, g, emptyMap()))
    }
}
