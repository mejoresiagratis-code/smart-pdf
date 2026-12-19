package com.mejoresiagratis.smartpdf.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PageGeomTest {

    private fun near(a: Pair<Float, Float>, b: Pair<Float, Float>) {
        assertEquals(b.first, a.first, 0.01f)
        assertEquals(b.second, a.second, 0.01f)
    }

    @Test fun sinRotacionInvierteY() {
        val g = PageGeom(0f, 0f, 600f, 800f, 0)
        near(g.toDisplay(0f, 800f), 0f to 0f)
        near(g.toDisplay(100f, 700f), 100f to 100f)
    }

    @Test fun cropBoxDesplazado() {
        val g = PageGeom(50f, 20f, 500f, 700f, 0)
        near(g.toDisplay(50f, 720f), 0f to 0f)
    }

    @Test fun idaYVueltaEnTodasLasRotaciones() {
        for (r in listOf(0, 90, 180, 270)) {
            val g = PageGeom(10f, 30f, 600f, 800f, r)
            val (dx, dy) = g.toDisplay(123f, 456f)
            near(g.toUser(dx, dy), 123f to 456f)
        }
    }

    @Test fun rotacion90CambiaTamanoYEsquinas() {
        val g = PageGeom(0f, 0f, 600f, 800f, 90)
        assertEquals(800f, g.displayW)
        assertEquals(600f, g.displayH)
        // La esquina inferior izquierda sin rotar queda arriba a la izquierda al girar 90° horario
        near(g.toDisplay(0f, 0f), 0f to 0f)
    }

    @Test fun rectAcaja() {
        val g = PageGeom(0f, 0f, 600f, 800f, 0)
        val b = g.rectToBox(2, 100f, 700f, 200f, 720f)
        assertEquals(Box(2, 100f, 80f, 100f, 20f), b)
    }
}
