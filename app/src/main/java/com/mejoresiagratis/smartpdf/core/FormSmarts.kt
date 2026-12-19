package com.mejoresiagratis.smartpdf.core

/**
 * Ayudas que valen para cualquier formulario, en Kotlin puro:
 *  - campos enlazados: rellenar uno rellena todos los que llevan el mismo dato;
 *  - fecha de hoy en el formato que pide cada hueco;
 *  - huecos de firma cerca de la fecha de firma, que es donde suelen estar.
 */
object FormSmarts {

    /** Fecha sin java.time para que valga en cualquier JVM y en Android 26. */
    data class Ymd(val y: Int, val m: Int, val d: Int)

    private val MONTH_NAMES = listOf(
        "enero", "febrero", "marzo", "abril", "mayo", "junio",
        "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
    )

    const val DEFAULT_DATE_FORMAT = "dd/mm/aaaa"
    private const val TODAY_KEY = "_fecha_de_hoy"

    // --------------------------------------------------------------------------------------
    // Fechas
    // --------------------------------------------------------------------------------------

    /**
     * Escribe [date] con un patrón en español: dd, d, mm, m, mmmm (nombre del mes), mmm
     * (abreviado), aaaa, aa. También acepta y/yyyy. El resto del patrón se copia tal cual.
     */
    fun formatDate(date: Ymd, pattern: String): String {
        val p = pattern.trim().ifEmpty { DEFAULT_DATE_FORMAT }
        val out = StringBuilder()
        var i = 0
        while (i < p.length) {
            if (!p[i].isLetter()) { out.append(p[i]); i++; continue }
            // Una «palabra» es código solo si son letras de fecha repetidas (dd, mmmm, aaaa);
            // «de», «del» o «a» (de «Madrid, a …») se copian tal cual.
            var j = i
            while (j < p.length && p[j].isLetter()) j++
            val word = p.substring(i, j)
            // «ddmmaaaa» (casillas sin separador) son tres códigos seguidos.
            val runs = Regex("(.)\\1*").findAll(word.lowercase()).map { it.value }.toList()
            out.append(if (runs.all { isCode(it) }) runs.joinToString("") { code(it, date) } else word)
            i = j
        }
        return out.toString()
    }

    private fun isCode(run: String): Boolean {
        val c = run[0]
        return c == 'd' && run.length <= 2 || c == 'm' && run.length <= 4 || (c == 'a' || c == 'y') && run.length in 2..4
    }

    private fun code(run: String, date: Ymd): String {
        val n = run.length
        return when (run[0]) {
            'd' -> if (n >= 2) "%02d".format(date.d) else date.d.toString()
            'm' -> when {
                n >= 4 -> MONTH_NAMES[date.m - 1]
                n == 3 -> MONTH_NAMES[date.m - 1].take(3)
                n == 2 -> "%02d".format(date.m)
                else -> date.m.toString()
            }
            else -> if (n >= 3) "%04d".format(date.y) else "%02d".format(date.y % 100)
        }
    }

    /** Lee una fecha cualquiera (la que escribe la persona) a [Ymd]. */
    fun parseDate(raw: String): Ymd? {
        val dmy = Normalize.date(raw) ?: return null
        val (d, m, y) = dmy.split("/").map { it.toInt() }
        return Ymd(y, m, d)
    }

    /** El texto de hoy para un hueco, según lo que pide ([FormField.today]). null = no lleva fecha de hoy. */
    fun todayText(f: FormField, today: Ymd): String? = when (f.today) {
        "full" -> formatDate(today, f.dateFormat)
        "day" -> formatDate(today, f.dateFormat.ifBlank { "dd" })
        "month" -> formatDate(today, f.dateFormat.ifBlank { "mm" })
        "month_name" -> formatDate(today, f.dateFormat.ifBlank { "mmmm" })
        "year" -> formatDate(today, f.dateFormat.ifBlank { "aaaa" })
        else -> null
    }

    /**
     * Pone la fecha de hoy en los huecos vacíos que la piden. Lo que ya tiene valor (de la
     * persona o de los documentos) no se toca.
     */
    fun applyToday(fields: List<FormField>, values: Map<String, FieldValue>, today: Ymd): Map<String, FieldValue> {
        val out = values.toMutableMap()
        for (f in fields) {
            if (f.hidden) continue
            val text = todayText(f, today) ?: continue
            val cur = out[f.id]
            if (cur != null && cur.status != ValueStatus.EMPTY) continue
            out[f.id] = FieldValue(f.id, text, ValueStatus.CONFIRMED, cur?.candidates.orEmpty(), "Fecha de hoy")
        }
        return out
    }

    /**
     * Ajusta un valor al hueco: las fechas completas se escriben en el formato que pide el
     * formulario. Si no se entiende como fecha, se deja como está.
     */
    fun fitValue(f: FormField, value: String): String {
        if (value.isBlank() || f.dateFormat.isBlank()) return value
        if (f.format != "date" && f.today != "full") return value
        val d = parseDate(value) ?: return value
        return formatDate(d, f.dateFormat)
    }

    // --------------------------------------------------------------------------------------
    // Campos enlazados
    // --------------------------------------------------------------------------------------

    /** Clave de enlace efectiva: la de la IA o, para la fecha de hoy completa, una común. */
    fun linkOf(f: FormField): String {
        val k = f.linkKey.trim().lowercase()
            .let { Normalize.stripAccents(it) }
            .replace(Regex("[^a-z0-9]+"), "_").trim('_')
        if (k.isNotEmpty()) return k
        return if (f.today == "full") TODAY_KEY else ""
    }

    /** Los otros campos visibles que llevan el mismo dato que [f]. */
    fun linked(fields: List<FormField>, f: FormField): List<FormField> {
        val k = linkOf(f)
        if (k.isEmpty()) return emptyList()
        return fields.filter { it.id != f.id && !it.hidden && linkOf(it) == k && it.type == f.type }
    }

    /**
     * La persona escribe [value] en [f]: se guarda en él y en todos sus enlazados, cada uno
     * con su formato. Devuelve los valores nuevos.
     */
    fun setLinked(
        fields: List<FormField>,
        values: Map<String, FieldValue>,
        f: FormField,
        value: String,
    ): Map<String, FieldValue> {
        val out = values.toMutableMap()
        for (t in listOf(f) + linked(fields, f)) {
            val v = Merger.manual(t, value, out[t.id])
            out[t.id] = v.copy(value = fitValue(t, v.value))
        }
        return out
    }

    // --------------------------------------------------------------------------------------
    // Firma cerca de la fecha
    // --------------------------------------------------------------------------------------

    /**
     * En casi todos los formularios la firma va junto a «Lugar y fecha» o la fecha de firma.
     * Por cada fecha de firma sin ningún hueco de firma cerca en su página, propone uno justo
     * debajo. Devuelve solo los nuevos.
     */
    fun signSpotsNearDates(fields: List<FormField>, spots: List<SignSpot>, pageSizes: List<PageSize>): List<SignSpot> {
        val out = mutableListOf<SignSpot>()
        val dates = fields.filter { !it.hidden && it.today.isNotEmpty() }
        for ((k, f) in dates.withIndex()) {
            val size = pageSizes.getOrNull(f.box.page) ?: continue
            val all = spots + out
            val near = all.any { s ->
                s.box.page == f.box.page && s.kind == SpotKind.SIGNATURE &&
                    s.box.y < f.box.bottom + NEAR_PT && s.box.bottom > f.box.y - NEAR_PT
            }
            if (near) continue
            val w = SPOT_W.coerceAtMost(size.w - 8f)
            val x = f.box.x.coerceIn(4f, (size.w - w - 4f).coerceAtLeast(4f))
            var y = f.box.bottom + 8f
            if (y + SPOT_H > size.h - 4f) y = (f.box.y - SPOT_H - 8f).coerceAtLeast(4f)
            out += SignSpot(
                id = "fd%02d".format(k + 1),
                box = Box(f.box.page, x, y, w, SPOT_H),
                kind = SpotKind.SIGNATURE,
                source = SpotSource.AI,
                label = "Firma junto a la fecha",
                confidence = 0.5f,
            )
        }
        return out
    }

    private const val NEAR_PT = 140f
    private const val SPOT_W = 170f
    private const val SPOT_H = 48f
}
