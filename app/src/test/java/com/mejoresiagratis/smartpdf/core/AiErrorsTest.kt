package com.mejoresiagratis.smartpdf.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiErrorsTest {
    @Test fun `clave mal pegada`() {
        assertTrue(AiErrors.explain("Error: La clave de la API no es válida").startsWith("La clave no es válida"))
    }

    @Test fun `sin saldo se distingue de una clave mala`() {
        assertTrue(AiErrors.explain("Error: Claude respondió 400: Your credit balance is too low to access the API").contains("saldo"))
        assertTrue(AiErrors.explain("Error: ChatGPT respondió 429: You exceeded your current quota").contains("saldo"))
    }

    @Test fun `sin red`() {
        assertTrue(AiErrors.explain("Error: Sin conexión con Claude: Unable to resolve host").contains("internet"))
    }

    @Test fun `lo desconocido se enseña tal cual`() {
        assertEquals("Claude devolvió una respuesta vacía", AiErrors.explain("Error: Claude devolvió una respuesta vacía"))
    }
}
