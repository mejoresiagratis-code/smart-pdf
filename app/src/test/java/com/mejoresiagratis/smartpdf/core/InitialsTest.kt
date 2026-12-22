package com.mejoresiagratis.smartpdf.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InitialsTest {
    private val a4 = PageSize(595f, 842f)
    private fun put(box: Box, kind: SpotKind = SpotKind.INITIALS) = Placement("p${box.page}", box, kind)
    private fun run(
        pages: List<PageSize>,
        placements: List<Placement> = emptyList(),
        spots: List<SignSpot> = emptyList(),
        busy: List<Box> = emptyList(),
    ) = Initials.everyPage(pages, placements, spots, busy, 60f, 30f)

    @Test fun `una por pagina, abajo a la derecha`() {
        val r = run(listOf(a4, a4, a4))
        assertEquals(listOf(0, 1, 2), r.map { it.page })
        assertEquals(Box(0, 515f, 792f, 60f, 30f), r[0])
    }

    @Test fun `no repite en las paginas que ya las tienen y copia su sitio`() {
        val mine = Box(1, 40f, 700f, 80f, 40f)
        assertEquals(listOf(mine.copy(page = 0), mine.copy(page = 2)), run(listOf(a4, a4, a4), listOf(put(mine))))
        assertTrue(run(listOf(a4), listOf(put(mine.copy(page = 0)))).isEmpty())
    }

    @Test fun `en una hoja apaisada guarda la distancia al borde`() {
        val r = run(listOf(a4, PageSize(842f, 595f)), listOf(put(Box(0, 515f, 792f, 60f, 30f))))
        assertEquals(listOf(Box(1, 762f, 545f, 60f, 30f)), r)
    }

    @Test fun `no tapa casillas ni firmas si hay otro sitio`() {
        val field = Box(0, 450f, 780f, 120f, 40f)
        assertEquals(20f, run(listOf(a4), busy = listOf(field)).single().x)
        val sign = put(Box(0, 10f, 780f, 150f, 50f), SpotKind.SIGNATURE)
        assertEquals(267.5f, run(listOf(a4), listOf(sign), busy = listOf(field)).single().x)
    }

    @Test fun `si no hay sitio libre la pone igual`() {
        assertEquals(515f, run(listOf(a4), busy = listOf(Box(0, 0f, 0f, 595f, 842f))).single().x)
    }

    @Test fun `usa el hueco de iniciales detectado, salvo que sea de otra persona`() {
        val spot = SignSpot("s", Box(0, 100f, 100f, 50f, 20f), SpotKind.INITIALS)
        assertEquals(spot.box, run(listOf(a4), spots = listOf(spot)).single())
        assertEquals(515f, run(listOf(a4), spots = listOf(spot.copy(other = true))).single().x)
    }
}
