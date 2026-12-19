package com.mejoresiagratis.smartpdf.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NormalizeTest {

    @Test fun fechasEnVariosFormatos() {
        assertEquals("05/03/2024", Normalize.date("5/3/2024"))
        assertEquals("05/03/2024", Normalize.date("2024-03-05"))
        assertEquals("05/03/2024", Normalize.date("5 de marzo de 2024"))
        assertEquals("29/02/2024", Normalize.date("29-02-24"))
        assertNull(Normalize.date("30/02/2024"))
        assertNull(Normalize.date("mañana"))
    }

    @Test fun nombreInvertidoCuentaComoElMismo() {
        assertEquals("JUAN GARCIA LOPEZ", Normalize.value("name", "GARCIA LOPEZ, JUAN"))
        assertEquals(Normalize.key("name", "García López, Juan"), Normalize.key("name", "JUAN GARCIA LOPEZ"))
    }

    @Test fun nifEIban() {
        assertEquals("12345678Z", Normalize.value("nif", "12.345.678-z"))
        assertEquals(true, Normalize.validate("nif", "12345678Z"))
        assertEquals(false, Normalize.validate("nif", "12345678A"))
        assertEquals("ES9121000418450200051332", Normalize.value("iban", "ES91 2100 0418 4502 0005 1332"))
        assertEquals(true, Normalize.validate("iban", "ES9121000418450200051332"))
        assertEquals(false, Normalize.validate("iban", "ES9121000418450200051333"))
    }

    @Test fun direccionConAbreviaturas() {
        assertEquals(Normalize.key("address", "C/ Mayor nº 5"), Normalize.key("address", "Calle Mayor 5"))
    }

    @Test fun telefonoYCodigoPostal() {
        assertEquals("612345678", Normalize.value("phone", "+34 612 34 56 78"))
        assertEquals("08001", Normalize.value("postal_code", "8001"))
        assertTrue(Normalize.validate("postal_code", "08001") == true)
        assertFalse(Normalize.validate("postal_code", "99001") == true)
    }

    @Test fun sinValidadorDevuelveNull() {
        assertNull(Normalize.validate("text", "lo que sea"))
    }
}
