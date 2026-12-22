package com.mejoresiagratis.smartpdf.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FillersTest {
    private fun filled(s: String) = Fillers.mask(s.map { it.toString() }).toList()
        .mapIndexedNotNull { i, on -> if (on) i else null }

    @Test fun puntos_seguidos_son_hueco() = assertEquals((7..12).toList(), filled("Nombre:......"))

    @Test fun puntos_sueltos_y_suspensivos_no() {
        assertTrue(filled("Fdo.").isEmpty())
        assertTrue(filled("C.P.").isEmpty())
        assertTrue(filled("etc...").isEmpty())
    }

    @Test fun guiones_bajos_siguen_contando() = assertEquals(listOf(2, 3, 4), filled("a:___"))

    @Test fun los_puntos_de_un_indice_no_son_hueco() {
        assertTrue(Fillers.isIndexLeader("……………", listOf("12")))
        assertFalse(Fillers.isIndexLeader("……………", emptyList()))
        assertFalse(Fillers.isIndexLeader("……………", listOf("DNI", "…………")))
        assertFalse(Fillers.isIndexLeader("_____", listOf("12")))
    }

    @Test fun el_origen_no_suma_paginas() {
        assertEquals("dni.pdf, p. 1", Evidence("d1", "dni.pdf", page = 1).where())
        assertEquals("dni.pdf", Evidence("d1", "dni.pdf", page = 0).where())
    }
}
