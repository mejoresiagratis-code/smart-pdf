package com.mejoresiagratis.smartpdf.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocKindsTest {

    private fun need(name: String) = RequiredDoc(name, "", true)
    private fun doc(kind: DocKind?, type: String = "", forNeed: String = "", warning: String? = null, name: String = "foto.jpg") =
        SourceDoc("d1", name, "/x", "image/jpeg", docType = type, kind = kind, forNeed = forNeed, kindWarning = warning)

    private val modelo145 = listOf(
        "DNI/NIE", "NIF del cónyuge", "Libro de familia o datos de hijos", "Certificado de discapacidad",
        "Datos de ascendientes", "Sentencia o convenio judicial",
    ).map(::need)

    @Test fun kindsAreReadFromTheName() {
        assertEquals(setOf(DocKind.DNI, DocKind.NIE), DocKinds.kindsIn("DNI/NIE"))
        assertEquals(DocKinds.IDS.toSet(), DocKinds.kindsIn("NIF del solicitante"))
        assertEquals(setOf(DocKind.CIF), DocKinds.kindsIn("NIF de la empresa"))
        assertEquals(setOf(DocKind.BANK), DocKinds.kindsIn("Certificado de titularidad bancaria con NIF"))
        assertEquals(setOf(DocKind.DNI, DocKind.NIE, DocKind.PASSPORT), DocKinds.kindsIn("Documento de identidad"))
        assertTrue(DocKinds.kindsIn("Tarjeta de demanda de empleo").isEmpty())
    }

    @Test fun choosingShowsOnlyThatKind() {
        assertEquals(listOf(DocKind.DNI, DocKind.NIE), DocKinds.idChoices(modelo145))
        assertEquals("NIE", DocKinds.titleFor(modelo145[0], DocKind.NIE))
        // Los papeles de otras personas no dependen de con qué te identificas tú.
        assertEquals("NIF del cónyuge", DocKinds.titleFor(modelo145[1], DocKind.NIE))
        assertEquals(modelo145, DocKinds.relevant(modelo145, DocKind.DNI))

        val company = listOf(need("DNI o NIE del titular"), need("Tarjeta CIF"), need("DNI del representante"))
        assertEquals(DocKinds.IDS, DocKinds.idChoices(company))
        assertEquals(listOf("Tarjeta CIF", "DNI del representante"), DocKinds.relevant(company, DocKind.CIF).map { it.name })
        assertEquals(listOf("DNI o NIE del titular", "DNI del representante"), DocKinds.relevant(company, DocKind.DNI).map { it.name })
        assertEquals("DNI del titular", DocKinds.titleFor(company[0], DocKind.DNI))
    }

    @Test fun nothingToChooseWithASingleKind() {
        assertTrue(DocKinds.idChoices(listOf(need("DNI"), need("Nóminas"))).isEmpty())
    }

    @Test fun ownIdDoesNotCoverOthers() {
        val dni = listOf(doc(DocKind.DNI, "DNI"))
        assertTrue(DocKinds.covers(modelo145[0], dni))
        assertFalse(DocKinds.covers(modelo145[1], dni))
        assertFalse(DocKinds.covers(modelo145[0], dni, chosen = DocKind.NIE))
        assertTrue(DocKinds.covers(modelo145[1], listOf(doc(DocKind.DNI, forNeed = "NIF del cónyuge"))))
        assertFalse(DocKinds.covers(modelo145[0], listOf(doc(DocKind.DNI, forNeed = "NIF del cónyuge"))))
    }

    @Test fun sharedGenericWordsDoNotMatch() {
        val padron = listOf(doc(DocKind.OTHER, "Certificado de empadronamiento"))
        assertFalse(DocKinds.covers(modelo145[3], padron))
        assertTrue(DocKinds.covers(modelo145[3], listOf(doc(DocKind.OTHER, "Certificado de grado de discapacidad"))))
        // Los documentos guardados con versiones anteriores no tienen tipo: se usa el que dijo la IA.
        assertTrue(DocKinds.covers(modelo145[0], listOf(doc(null, "DNI (anverso y reverso)"))))
    }

    @Test fun warnsWhenTheDocumentIsAnotherKind() {
        assertNotNull(DocKinds.mismatch(DocKind.DNI, "NIE (tarjeta de residencia)"))
        assertNull(DocKinds.mismatch(DocKind.DNI, "DNI (anverso)"))
        assertNull(DocKinds.mismatch(DocKind.CIF, "Tarjeta de identificación fiscal (NIF)"))
        assertNull(DocKinds.mismatch(DocKind.DNI, "Documento ilegible"))
        assertNull(DocKinds.mismatch(DocKind.OTHER, "DNI"))
        assertFalse(DocKinds.covers(modelo145[0], listOf(doc(DocKind.DNI, "NIE", warning = "Dijiste DNI"))))
    }
}
