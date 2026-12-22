package com.mejoresiagratis.smartpdf.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressTest {

    private fun f(id: String, type: FieldType = FieldType.TEXT, format: String = "text") =
        FormField(id = id, box = Box(0, 0f, 0f, 10f, 10f), type = type, label = id, format = format)

    @Test fun unmarkedBoxesAreNotPending() {
        val fields = listOf(f("a"), f("b"), f("c1", FieldType.CHECKBOX), f("c2", FieldType.CHECKBOX), f("r", FieldType.RADIO))
        val values = mapOf(
            "a" to Merger.manual(fields[0], "Hola", null),
            "c1" to Merger.manual(fields[2], Merger.CHECKED, null),
        )
        val p = Progress.of(fields, values)
        assertEquals(Progress(ready = 2, review = 0, empty = 1), p)
        assertEquals(3, p.total)
    }

    @Test fun proposedBoxesStillNeedReview() {
        val c = f("c", FieldType.CHECKBOX)
        assertTrue(Progress.isPending(c, FieldValue("c", Merger.CHECKED, ValueStatus.SINGLE)))
    }

    @Test fun leftBlankOnPurposeIsDoneAndSurvivesNewDocuments() {
        val a = f("a")
        val blank = Merger.leaveBlank(a, null)
        assertTrue(Progress.isLeftBlank(blank))
        assertFalse(Progress.isPending(a, blank))
        val merged = Merger.merge(listOf(a), listOf(Match("a", "Dato", "d1", "dni.pdf", confidence = "alta")), mapOf("a" to blank))
        assertEquals("", merged.getValue("a").value)
        assertEquals(1, merged.getValue("a").candidates.size)
    }

    @Test fun uncheckedByHandIsNotCheckedAgain() {
        val c = f("c", FieldType.CHECKBOX)
        val off = Merger.manual(c, "", null)
        val merged = Merger.merge(listOf(c), listOf(Match("c", "sí", "d1", "a.pdf"), Match("c", "sí", "d2", "b.pdf")), mapOf("c" to off))
        assertFalse(Merger.truthy(merged.getValue("c").value))
        assertEquals(0, Progress.of(listOf(c), merged).total)
    }

    @Test fun invalidManualValuesAreDetected() {
        val nif = f("n", format = "nif")
        assertTrue(Progress.isInvalidManual(Merger.manual(nif, "12345678A", null)))
        assertFalse(Progress.isInvalidManual(Merger.manual(nif, "12345678Z", null)))
    }
}
