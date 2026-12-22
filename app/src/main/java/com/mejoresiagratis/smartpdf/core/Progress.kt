package com.mejoresiagratis.smartpdf.core

/**
 * Cuánto falta para terminar un formulario.
 *
 * Una casilla sin marcar es una respuesta válida, así que no cuenta ni como hecha ni como
 * pendiente. Un campo que la persona dejó en blanco a propósito cuenta como hecho.
 */
data class Progress(val ready: Int, val review: Int, val empty: Int) {
    val total get() = ready + review + empty
    val pending get() = review + empty

    companion object {
        fun of(fields: List<FormField>, values: Map<String, FieldValue>): Progress {
            var ready = 0; var review = 0; var empty = 0
            for (f in fields) {
                val v = values[f.id] ?: FieldValue(f.id)
                when {
                    isUnmarkedBox(f, v) -> Unit
                    !isPending(f, v) -> ready++
                    v.status == ValueStatus.EMPTY -> empty++
                    else -> review++
                }
            }
            return Progress(ready, review, empty)
        }

        fun isBox(f: FormField) = f.type == FieldType.CHECKBOX || f.type == FieldType.RADIO

        private fun isUnmarkedBox(f: FormField, v: FieldValue) =
            isBox(f) && (v.status == ValueStatus.EMPTY || (v.status == ValueStatus.MANUAL && !Merger.truthy(v.value)))

        /** Hay que mirarlo: está vacío o es un dato propuesto sin confirmar. */
        fun isPending(f: FormField, v: FieldValue): Boolean = when (v.status) {
            ValueStatus.CONFIRMED, ValueStatus.MANUAL -> false
            ValueStatus.EMPTY -> !isBox(f)
            else -> true
        }

        /** La persona decidió dejarlo sin rellenar. */
        fun isLeftBlank(v: FieldValue) = v.status == ValueStatus.MANUAL && v.value.isBlank()

        /** Lo escribió la persona, pero no pasa la comprobación (letra del DNI, IBAN…). */
        fun isInvalidManual(v: FieldValue) = v.status == ValueStatus.MANUAL && v.value.isNotBlank() && v.message != null
    }
}
