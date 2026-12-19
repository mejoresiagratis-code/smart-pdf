package com.mejoresiagratis.smartpdf.core

import java.text.Normalizer

/**
 * Normalización y validación **por formato**, no por nombre de campo.
 *
 * En la v1 se decidía por el nombre del campo del contrato de Orange y con cualquier otro PDF
 * no casaba nada (el IBAN dejaba de compactarse sin avisar). Aquí el formato lo propone la IA al
 * etiquetar el campo, lo puede cambiar la persona, y todo lo demás sale de él.
 */
object Normalize {

    /** Formatos conocidos. Cualquier otro valor se trata como texto libre. */
    val FORMATS = listOf(
        "text", "name", "nif", "iban", "date", "phone", "email",
        "postal_code", "address", "number", "money",
    )

    val FORMAT_LABELS = mapOf(
        "text" to "Texto", "name" to "Nombre de persona", "nif" to "DNI / NIE / CIF",
        "iban" to "IBAN", "date" to "Fecha", "phone" to "Teléfono", "email" to "Email",
        "postal_code" to "Código postal", "address" to "Dirección", "number" to "Número",
        "money" to "Importe",
    )

    fun stripAccents(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    /** Valor listo para escribir en el PDF. */
    fun value(format: String, raw: String): String {
        val v = raw.trim().replace(Regex("\\s+"), " ")
        if (v.isEmpty()) return v
        return when (format) {
            "nif" -> v.uppercase().replace(Regex("[\\s.\\-]"), "")
            "iban" -> v.uppercase().replace(Regex("[^A-Z0-9]"), "")
            "postal_code" -> {
                val d = v.replace(Regex("\\D"), "")
                if (d.isNotEmpty() && d.length < 5) d.padStart(5, '0') else d.ifEmpty { v }
            }
            "phone" -> {
                val d = v.replace(Regex("[^0-9+]"), "")
                if (d.startsWith("+34") && d.length == 12) d.substring(3)
                else if (d.startsWith("0034") && d.length == 13) d.substring(4) else d
            }
            "email" -> v.lowercase().replace(" ", "")
            "date" -> date(v) ?: v
            "name" -> invertName(v)
            else -> v
        }
    }

    /**
     * Clave para decidir si dos valores son **el mismo dato con distinto formato**.
     * Dos valores con la misma clave cuentan como acuerdo entre documentos.
     */
    fun key(format: String, raw: String): String {
        val v = value(format, raw)
        val base = stripAccents(v).uppercase()
        return when (format) {
            "name" -> base.replace(Regex("[^A-Z ]"), " ").split(' ')
                .filter { it.isNotBlank() }.sorted().joinToString(" ")
            "address" -> addressKey(base)
            "money", "number" -> base.replace(Regex("[^0-9,.-]"), "").replace(".", "").replace(",", ".")
            else -> base.replace(Regex("[^A-Z0-9@]"), "")
        }
    }

    /**
     * true/false si hay un validador para el formato; null si no lo hay.
     * Solo da false cuando está seguro de que el valor está mal.
     */
    fun validate(format: String, value: String): Boolean? {
        if (value.isBlank()) return null
        return when (format) {
            "nif" -> SpanishValidators.validIdAny(value)
            "iban" -> SpanishValidators.validIBAN(value)
            "email" -> SpanishValidators.validEmail(value)
            "postal_code" -> Regex("^\\d{5}$").matches(value) && value.substring(0, 2).toInt() in 1..52
            "date" -> date(value) != null
            "phone" -> {
                val d = value.replace(Regex("\\D"), "")
                if (d.length == 9) SpanishValidators.validPhone(d) else null
            }
            else -> null
        }
    }

    /** Mensaje para la persona cuando [validate] da false. */
    fun invalidMessage(format: String): String = when (format) {
        "nif" -> "La letra de control no cuadra: revisa el DNI, NIE o CIF"
        "iban" -> "El IBAN no supera la comprobación de control"
        "email" -> "No parece un email válido"
        "postal_code" -> "El código postal debe tener 5 dígitos válidos"
        "date" -> "No es una fecha válida"
        "phone" -> "No parece un teléfono español válido"
        else -> "Valor no válido"
    }

    private val MONTHS = mapOf(
        "enero" to 1, "febrero" to 2, "marzo" to 3, "abril" to 4, "mayo" to 5, "junio" to 6,
        "julio" to 7, "agosto" to 8, "septiembre" to 9, "setiembre" to 9, "octubre" to 10,
        "noviembre" to 11, "diciembre" to 12,
        "ene" to 1, "feb" to 2, "mar" to 3, "abr" to 4, "may" to 5, "jun" to 6, "jul" to 7,
        "ago" to 8, "sep" to 9, "sept" to 9, "oct" to 10, "nov" to 11, "dic" to 12,
    )

    /** Cualquier fecha razonable → dd/mm/aaaa. null si no es una fecha válida. */
    fun date(raw: String): String? {
        val s = stripAccents(raw.trim().lowercase())
        var d: Int; var m: Int; var y: Int
        val iso = Regex("^(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})$").find(s)
        val eu = Regex("^(\\d{1,2})[-/. ](\\d{1,2})[-/. ](\\d{2,4})$").find(s)
        val txt = Regex("^(\\d{1,2})\\s*(?:de\\s+)?([a-z]+)\\.?\\s*(?:de\\s+|del\\s+)?(\\d{2,4})$").find(s)
        when {
            iso != null -> { y = iso.groupValues[1].toInt(); m = iso.groupValues[2].toInt(); d = iso.groupValues[3].toInt() }
            eu != null -> { d = eu.groupValues[1].toInt(); m = eu.groupValues[2].toInt(); y = eu.groupValues[3].toInt() }
            txt != null -> {
                d = txt.groupValues[1].toInt()
                m = MONTHS[txt.groupValues[2]] ?: return null
                y = txt.groupValues[3].toInt()
            }
            else -> return null
        }
        if (y < 100) y += if (y > 40) 1900 else 2000
        if (m !in 1..12 || y !in 1900..2100) return null
        val dim = when (m) { 2 -> if ((y % 4 == 0 && y % 100 != 0) || y % 400 == 0) 29 else 28; 4, 6, 9, 11 -> 30; else -> 31 }
        if (d !in 1..dim) return null
        return "%02d/%02d/%04d".format(d, m, y)
    }

    /**
     * «APELLIDOS, NOMBRE» → «NOMBRE APELLIDOS», partiendo por la **última** coma
     * (convención de la AEAT; el Modelo 036 usa «APELLIDO1, APELLIDO2, NOMBRE»).
     * Con 4 o más trozos no es un nombre en esa convención y se deja igual.
     */
    fun invertName(v: String): String {
        if (!v.contains(',')) return v
        val parts = v.split(",").map { it.trim() }
        if (parts.size !in 2..3 || parts.any { it.isEmpty() }) return v
        return parts.last() + " " + parts.dropLast(1).joinToString(" ")
    }

    private val ADDRESS_ABBR = listOf(
        "\\bC\\s*/\\s*" to "CALLE ", "\\bCL\\.?\\s" to "CALLE ", "\\bAVDA?\\.?\\s" to "AVENIDA ",
        "\\bAV\\.?\\s" to "AVENIDA ", "\\bPZA?\\.?\\s" to "PLAZA ", "\\bPS?O\\.?\\s" to "PASEO ",
        "\\bCTRA\\.?\\s" to "CARRETERA ", "\\bN[º°O]\\.?\\s*" to "", "\\bNUM\\.?\\s*" to "",
        "\\bNUMERO\\s*" to "", "\\bPISO\\s*" to "", "\\bPTA\\.?\\s*" to "", "\\bPUERTA\\s*" to "",
        "\\bESC\\.?\\s*" to "", "\\bESCALERA\\s*" to "",
    )

    private fun addressKey(upper: String): String {
        var s = " $upper "
        for ((re, rep) in ADDRESS_ABBR) s = s.replace(Regex(re), rep)
        return s.replace(Regex("[^A-Z0-9]"), "")
    }
}
