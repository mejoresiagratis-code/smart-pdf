package com.mejoresiagratis.smartpdf.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RelevanceTest {
    private val pdf = "Datos de los hijos o descendientes menores de 25 años que conviven\ncon el perceptor. Causa de la baja"
    private val real = "hijos o descendientes MENORES de 25 anos que conviven con el perceptor"

    private fun guide(quote: String = real, anyOf: List<String> = listOf("hijos")) = Relevance.verify(
        Guide(listOf(Question("hijos", "¿Hijos?"), Question("otra", "¿Otra?")), listOf(Rule(listOf("h1"), anyOf, quote))), pdf
    )

    private fun need(g: Guide, vararg a: Pair<String, Answer>) = Relevance.needOf("h1", g, mapOf(*a))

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

    @Test fun `sin frase real nunca se descarta`() {
        assertEquals(Need.DOUBT, need(guide("solo si tienes hijos a tu cargo"), "hijos" to Answer.NO))
    }

    @Test fun `la IA no puede declararse respaldada por el PDF`() {
        val g = Relevance.verify(Guide(listOf(Question("hijos", "")), listOf(Rule(listOf("h1"), listOf("hijos"), "frase que no esta aqui", RuleSource.PDF))), pdf)
        assertEquals(Need.DOUBT, need(g, "hijos" to Answer.NO))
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
        val g = Guide(listOf(Question("alta", "", "t"), Question("baja", "", "t"), Question("hijos", "")))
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
}
