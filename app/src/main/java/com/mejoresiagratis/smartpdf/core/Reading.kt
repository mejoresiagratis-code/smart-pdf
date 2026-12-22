package com.mejoresiagratis.smartpdf.core

/**
 * La IA nombra los campos con el PDF ya abierto, página a página, así que lo que llega se junta con lo
 * que la persona haya hecho mientras tanto. Lo suyo siempre gana.
 */
object Reading {

    /**
     * Pone en [current] lo que la IA ha leído de una página. [before] son los campos tal como se le
     * mandaron: el que ya no es igual lo ha tocado la persona y se deja como está.
     */
    fun put(current: List<FormField>, before: List<FormField>, read: List<FormField>): List<FormField> {
        val sent = before.associateBy { it.id }
        val named = read.associateBy { it.id }
        val out = current.map { f -> if (sent[f.id] == f) named[f.id] ?: f else f }
        val known = current.map { it.id }.toSet() + sent.keys
        val drawn = current.filter { it.source == FieldSource.USER && it.id !in sent }
        // Un hueco nuevo no se pone encima de otro que la persona ya ha dibujado ahí.
        val added = read.filter { r -> r.id !in known && drawn.none { covers(it.box, r.box) } }
        return out + added
    }

    /**
     * Lo escrito antes de saber qué era cada campo se comprueba con el formato que ha dicho la IA y se
     * copia a los campos vacíos que llevan el mismo dato, igual que si se hubiera escrito después.
     */
    fun values(before: List<FormField>, after: List<FormField>, values: Map<String, FieldValue>): Map<String, FieldValue> {
        val old = before.associateBy { it.id }
        val usable = after.filter { !it.hidden && !it.office }
        val out = values.toMutableMap()
        for (f in usable) {
            val prev = old[f.id] ?: continue
            val v = values[f.id] ?: continue
            if (prev == f || v.status != ValueStatus.MANUAL || v.value.isBlank()) continue
            for ((id, linked) in FormSmarts.setLinked(usable, values, f, v.value)) {
                if (id == f.id || (out[id]?.status ?: ValueStatus.EMPTY) == ValueStatus.EMPTY) out[id] = linked
            }
        }
        return out
    }

    private fun covers(a: Box, b: Box): Boolean {
        if (a.page != b.page) return false
        val w = minOf(a.right, b.right) - maxOf(a.x, b.x)
        val h = minOf(a.bottom, b.bottom) - maxOf(a.y, b.y)
        return w > 0 && h > 0 && w * h > 0.3f * minOf(a.w * a.h, b.w * b.h)
    }
}
