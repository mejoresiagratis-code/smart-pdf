package com.mejoresiagratis.smartpdf.core

import org.junit.Assert.assertEquals
import org.junit.Test

class FramingTest {
    @Test fun `la celda queda en el centro de lo que se ve`() {
        val off = Framing.offset(start = 1000f, size = 40f, view = 600, margin = 20f)
        assertEquals(300, 1020 - off)
    }

    @Test fun `una celda del principio pide un desplazamiento negativo`() {
        assertEquals(-250, Framing.offset(start = 30f, size = 40f, view = 600, margin = 20f))
    }

    @Test fun `si no cabe entera se ve desde el principio`() {
        assertEquals(80, Framing.offset(start = 100f, size = 900f, view = 600, margin = 20f))
    }
}
