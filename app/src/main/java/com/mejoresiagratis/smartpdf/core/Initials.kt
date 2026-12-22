package com.mejoresiagratis.smartpdf.core

/** Dónde poner las iniciales cuando se piden en todas las páginas de una vez. */
object Initials {
    /** Distancia al borde de la hoja, en puntos. */
    private const val MARGIN = 20f

    /**
     * Una caja por cada página que aún no tenga iniciales. En cada una se usa, por orden: el hueco de
     * iniciales detectado; el mismo sitio donde la persona ya las puso en otra página; o una esquina de
     * abajo. Se evita tapar [busy] (casillas y firmas); si no hay sitio libre, va al primero igualmente,
     * porque luego se puede mover.
     */
    fun everyPage(
        pages: List<PageSize>,
        placements: List<Placement>,
        spots: List<SignSpot>,
        busy: List<Box>,
        w: Float,
        h: Float,
    ): List<Box> {
        val model = placements.lastOrNull { it.kind == SpotKind.INITIALS && it.box.page in pages.indices }?.box
        return pages.indices.filter { p -> placements.none { it.kind == SpotKind.INITIALS && it.box.page == p } }.map { p ->
            spots.firstOrNull { it.box.page == p && it.kind == SpotKind.INITIALS && !it.other }?.box ?: run {
                val size = pages[p]
                val taken = (busy + placements.map { it.box }).filter { it.page == p }
                val options = listOfNotNull(model?.let { sameCorner(it, pages[it.page], size, p) }) + corners(size, p, w, h)
                options.firstOrNull { o -> taken.none { touches(o, it) } } ?: options.first()
            }
        }
    }

    private fun corners(s: PageSize, page: Int, w: Float, h: Float): List<Box> {
        val y = (s.h - MARGIN - h).coerceAtLeast(0f)
        val right = (s.w - MARGIN - w).coerceAtLeast(0f)
        return listOf(
            Box(page, right, y, w, h),
            Box(page, MARGIN, y, w, h),
            Box(page, ((s.w - w) / 2f).coerceAtLeast(0f), y, w, h),
            Box(page, right, MARGIN, w, h),
            Box(page, MARGIN, MARGIN, w, h),
        )
    }

    /** El mismo sitio en una hoja de otro tamaño: se guarda la distancia al borde más cercano. */
    private fun sameCorner(b: Box, from: PageSize, to: PageSize, page: Int): Box {
        val x = if (b.cx > from.w / 2f) to.w - (from.w - b.x) else b.x
        val y = if (b.cy > from.h / 2f) to.h - (from.h - b.y) else b.y
        return b.copy(
            page = page,
            x = x.coerceIn(0f, (to.w - b.w).coerceAtLeast(0f)),
            y = y.coerceIn(0f, (to.h - b.h).coerceAtLeast(0f)),
        )
    }

    private fun touches(a: Box, b: Box) = a.x < b.right && b.x < a.right && a.y < b.bottom && b.y < a.bottom
}
