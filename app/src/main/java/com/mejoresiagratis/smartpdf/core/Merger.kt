package com.mejoresiagratis.smartpdf.core

/**
 * Una coincidencia que Claude encontró en UN documento para UN campo.
 * Es la salida cruda de la extracción; la fusión la hace [Merger], en código.
 */
data class Match(
    val fieldId: String,
    val raw: String,
    val docId: String,
    val docName: String,
    val page: Int = 0,
    val quote: String = "",
    val confidence: String = "media",
)

/**
 * Fusión **determinista** de lo que Claude encontró en todos los documentos.
 *
 * Por qué en código y no con la IA: así se puede probar, no cambia de una ejecución a otra y
 * nunca «resuelve» un conflicto a escondidas. Reglas:
 *  - Valores iguales tras normalizar (mismo dato con distinto formato) cuentan como acuerdo.
 *  - Lo que no pasa la validación (DNI, IBAN…) nunca gana a algo que sí la pasa.
 *  - Si quedan dos o más valores válidos distintos → [ValueStatus.CONFLICT]: decide la persona.
 *  - Una sola fuente sin validación que la respalde → [ValueStatus.SINGLE] (se marca para mirar).
 *  - Lo que escribió la persona ([ValueStatus.MANUAL]) nunca se pisa.
 */
object Merger {

    private val TRUTHY = setOf("1", "true", "si", "sí", "x", "yes", "on", "marcado", "marcada", "checked")
    private val FALSY = setOf("0", "false", "no", "off", "", "desmarcado", "desmarcada", "unchecked")

    fun merge(
        fields: List<FormField>,
        matches: List<Match>,
        previous: Map<String, FieldValue>,
    ): Map<String, FieldValue> {
        val byField = matches.groupBy { it.fieldId }
        val out = LinkedHashMap<String, FieldValue>()
        for (f in fields) {
            val ms = byField[f.id].orEmpty().filter { it.raw.isNotBlank() }
            val candidates = candidatesFor(f, ms)
            out[f.id] = decide(f, candidates, previous[f.id])
        }
        return propagateTwins(fields, out)
    }

    fun candidatesFor(f: FormField, ms: List<Match>): List<Candidate> {
        if (ms.isEmpty()) return emptyList()
        val fmt = f.format
        val groups = ms.groupBy { keyFor(f, it.raw) }.filterKeys { it.isNotEmpty() }
        return groups.values.map { group ->
            val best = group.maxBy { confRank(it.confidence) }
            val value = valueFor(f, best.raw)
            Candidate(
                value = value,
                evidences = group.map {
                    Evidence(it.docId, it.docName, it.page, it.quote, it.raw, it.confidence)
                },
                valid = if (isChoice(f)) null else Normalize.validate(fmt, value),
            )
        }.sortedWith(
            compareByDescending<Candidate> { it.valid != false }
                .thenByDescending { c -> c.evidences.map { it.docId }.distinct().size }
                .thenByDescending { c -> c.evidences.maxOf { confRank(it.confidence) } }
        )
    }

    fun decide(f: FormField, candidates: List<Candidate>, prev: FieldValue?): FieldValue {
        if (prev != null && prev.status == ValueStatus.MANUAL) {
            return prev.copy(candidates = candidates)
        }
        if (candidates.isEmpty()) return FieldValue(f.id, "", ValueStatus.EMPTY)

        val plausible = candidates.filter { it.valid != false }
        val top = plausible.firstOrNull() ?: candidates.first()

        if (plausible.isEmpty()) {
            return FieldValue(f.id, top.value, ValueStatus.INVALID, candidates, Normalize.invalidMessage(f.format))
        }
        if (plausible.size >= 2) {
            val n = plausible.size
            return FieldValue(
                f.id, top.value, ValueStatus.CONFLICT, candidates,
                "Los documentos no coinciden: hay $n valores distintos",
            )
        }
        val docs = top.evidences.map { it.docId }.distinct().size
        val lowOnly = top.evidences.all { it.confidence == "baja" }
        val status = when {
            lowOnly -> ValueStatus.SINGLE
            docs >= 2 -> ValueStatus.CONFIRMED
            top.valid == true -> ValueStatus.CONFIRMED
            else -> ValueStatus.SINGLE
        }
        val msg = if (candidates.size > plausible.size) "Se descartó un valor que no pasa la validación" else null
        return FieldValue(f.id, top.value, status, candidates, msg)
    }

    /** Lo que elige o escribe la persona. */
    fun manual(f: FormField, value: String, prev: FieldValue?): FieldValue {
        val v = if (isChoice(f)) value else Normalize.value(f.format, value)
        val valid = if (isChoice(f)) null else Normalize.validate(f.format, v)
        return FieldValue(
            fieldId = f.id,
            value = v,
            // Desmarcar una casilla también es una respuesta: los documentos no deben volver a marcarla.
            status = if (v.isBlank() && !Progress.isBox(f)) ValueStatus.EMPTY else ValueStatus.MANUAL,
            candidates = prev?.candidates.orEmpty(),
            message = if (valid == false) Normalize.invalidMessage(f.format) else null,
        )
    }

    /** La persona decide que este campo se queda vacío: deja de estar pendiente y no se rellena solo. */
    fun leaveBlank(f: FormField, prev: FieldValue?): FieldValue =
        FieldValue(f.id, "", ValueStatus.MANUAL, prev?.candidates.orEmpty())

    /**
     * Campos «gemelos»: mismo significado y mismo titular (p. ej. el nombre repetido en la
     * cabecera de cada página). Si uno no tiene valor y su gemelo sí, hereda las candidatas.
     */
    private fun propagateTwins(fields: List<FormField>, values: MutableMap<String, FieldValue>): Map<String, FieldValue> {
        val twins = fields.filter { it.meaning.isNotBlank() && !isChoice(it) }
            .groupBy { twinKey(it) }
            .filterValues { it.size > 1 }
        for ((_, group) in twins) {
            val donor = group.mapNotNull { values[it.id] }
                .filter { it.candidates.isNotEmpty() && it.status != ValueStatus.EMPTY }
                .maxByOrNull { it.candidates.sumOf { c -> c.evidences.size } } ?: continue
            for (f in group) {
                val cur = values[f.id]
                if (cur == null || (cur.status == ValueStatus.EMPTY && cur.candidates.isEmpty())) {
                    values[f.id] = decide(f, donor.candidates, cur)
                }
            }
        }
        return values
    }

    fun twinKey(f: FormField): String =
        Normalize.stripAccents(f.meaning.lowercase()).replace(Regex("[^a-z0-9]"), "") + "|" +
            Normalize.stripAccents(f.owner.lowercase()).replace(Regex("[^a-z0-9]"), "") + "|" + f.format

    fun isChoice(f: FormField) =
        f.type == FieldType.CHECKBOX || f.type == FieldType.RADIO || f.type == FieldType.CHOICE

    private fun keyFor(f: FormField, raw: String): String = when (f.type) {
        FieldType.CHECKBOX, FieldType.RADIO -> if (truthy(raw)) "1" else "0"
        FieldType.CHOICE -> Normalize.stripAccents(raw.trim().uppercase())
        else -> Normalize.key(f.format, raw)
    }

    private fun valueFor(f: FormField, raw: String): String = when (f.type) {
        FieldType.CHECKBOX, FieldType.RADIO -> if (truthy(raw)) CHECKED else ""
        FieldType.CHOICE -> matchOption(f, raw)
        else -> Normalize.value(f.format, raw)
    }

    /** Para radios y desplegables: la opción real que más se parece a lo que dijo Claude. */
    private fun matchOption(f: FormField, raw: String): String {
        val k = Normalize.stripAccents(raw.trim().lowercase())
        return f.options.firstOrNull { Normalize.stripAccents(it.lowercase()) == k }
            ?: f.options.firstOrNull { Normalize.stripAccents(it.lowercase()).contains(k) || k.contains(Normalize.stripAccents(it.lowercase())) }
            ?: raw.trim()
    }

    fun truthy(raw: String): Boolean {
        val k = raw.trim().lowercase()
        return k in TRUTHY || (k !in FALSY && k.isNotEmpty())
    }

    /** Valor guardado para una casilla marcada. El estado real del PDF lo pone PdfFiller. */
    const val CHECKED = "Sí"

    private fun confRank(c: String) = when (c) { "alta" -> 3; "media" -> 2; else -> 1 }
}
