package com.mejoresiagratis.smartpdf.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextRepairTest {
    private val real = "Comunicación de datos al pagador. Año de nacimiento: 1 de enero. Situación familiar del perceptor"

    @Test fun `recupera el texto de una fuente con las letras del reves`() {
        val broken = TextRepair.mirror(real)
        assertTrue(broken.startsWith("Ý±³«²·½¿½·-²"))
        assertFalse(TextRepair.legible(broken))
        assertEquals(real, TextRepair.fixFor(broken)!!(broken))
    }

    @Test fun `no toca lo que ya se lee`() {
        assertTrue(TextRepair.legible(real))
        assertNull(TextRepair.fixFor(real))
        assertNull(TextRepair.fixFor("¿Dónde? «Aquí», 33 % · 1.º y 2.ª · 1.500 €, según el artículo 88 del Reglamento"))
        assertNull(TextRepair.fixFor("±²"))
    }

    @Test fun `lo que no tiene arreglo se marca y no pasa por palabras`() {
        val lost = "\uE012\uE013\uE014 \uE015\uE016".repeat(6)
        val out = TextRepair.fixFor(lost)!!(lost)
        assertTrue(out.all { it == TextRepair.UNKNOWN || it == ' ' })
        assertFalse(TextRepair.legible(out))
        assertFalse(TextRepair.legible(""))
    }
}
