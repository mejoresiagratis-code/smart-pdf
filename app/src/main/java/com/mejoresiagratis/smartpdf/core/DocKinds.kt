package com.mejoresiagratis.smartpdf.core

import kotlinx.serialization.Serializable

/** Qué documento es, según la persona que lo sube. */
@Serializable
enum class DocKind(val label: String, val hint: String) {
    DNI("DNI", "Persona con nacionalidad española"),
    NIE("NIE", "Persona extranjera: tarjeta o certificado"),
    CIF("CIF", "NIF de una empresa, asociación o comunidad"),
    PASSPORT("Pasaporte", "Página con la foto y los datos"),
    BANK("Documento bancario", "Certificado de titularidad, recibo o extracto"),
    OTHER("Otro documento", "Nóminas, escrituras, certificados, contratos…");

    /** Para botones pequeños. */
    val shortLabel: String
        get() = when (this) {
            BANK -> "Banco"
            OTHER -> "Otro"
            else -> label
        }
}

/**
 * Relaciona la documentación que pide un formulario con la que se aporta, **por tipo** y no por
 * palabras sueltas: un NIE no cubre un DNI, y el DNI propio no cubre el del cónyuge.
 */
object DocKinds {

    /** Los tres documentos entre los que se elige con qué identificarse. */
    val IDS = listOf(DocKind.DNI, DocKind.NIE, DocKind.CIF)

    private val BANK = Regex("\\b(iban|banc\\w*|titularidad|cuenta)\\b")
    private val COMPANY = Regex("\\b(empresas?|sociedad(es)?|entidad(es)?|juridicas?|asociacion|comunidad)\\b")
    private val SOMEONE_ELSE = Regex(
        "\\b(conyuges?|pareja|hij[oa]s?|menor(es)?|padres?|madres?|abuel[oa]s?|descendientes?|ascendientes?|familiares|" +
            "representantes?|apoderad[oa]s?|administrador(es|a)?|arrendador(a|es)?|arrendatari[oa]s?|avalistas?|" +
            "compradora?|vendedora?|autorizad[oa]s?|beneficiari[oa]s?|convivientes?)\\b"
    )

    private fun plain(t: String) = Normalize.stripAccents(t).lowercase()

    /** Tipos que nombra un texto («DNI/NIE» son dos). Vacío si no nombra ninguno conocido. */
    fun kindsIn(text: String): Set<DocKind> {
        val t = plain(text)
        fun has(word: String) = Regex("\\b$word\\b").containsMatchIn(t)
        val out = linkedSetOf<DocKind>()
        if (has("dni")) out += DocKind.DNI
        if (has("nie")) out += DocKind.NIE
        if (has("cif")) out += DocKind.CIF
        if (has("nif")) out += if (COMPANY.containsMatchIn(t)) listOf(DocKind.CIF) else IDS
        if (has("pasaporte")) out += DocKind.PASSPORT
        if (out.isEmpty() && "documento" in t && "identidad" in t) out += listOf(DocKind.DNI, DocKind.NIE, DocKind.PASSPORT)
        // «Certificado bancario» o «IBAN»; el NIF que lleve dentro no lo convierte en un documento de identidad.
        if (BANK.containsMatchIn(t) && (out.isEmpty() || "certificado" in t)) return setOf(DocKind.BANK)
        return out
    }

    /** El papel es de otra persona (cónyuge, hijos, representante…), no de quien rellena. */
    fun isSomeoneElse(r: RequiredDoc) = SOMEONE_ELSE.containsMatchIn(plain(r.name))

    /** Es el documento con el que se identifica quien rellena: DNI, NIE o CIF. */
    fun isOwnId(r: RequiredDoc) = !isSomeoneElse(r) && kindsIn(r.name).any { it in IDS }

    /** Entre qué documentos hay que elegir para identificarse. Vacío si no hay nada que elegir. */
    fun idChoices(needed: List<RequiredDoc>): List<DocKind> {
        val all = needed.filter { isOwnId(it) }.flatMap { kindsIn(it.name) }.toSet()
        return IDS.filter { it in all }.takeIf { it.size > 1 }.orEmpty()
    }

    /** Lo que hay que enseñar una vez elegido [chosen]: se quita lo que es de otro tipo de identificación. */
    fun relevant(needed: List<RequiredDoc>, chosen: DocKind?): List<RequiredDoc> =
        if (chosen == null) needed else needed.filter { !isOwnId(it) || chosen in kindsIn(it.name) }

    private val ID_LIST = Regex(
        "\\b(DNI|NIE|NIF|CIF)\\b(\\s*(/|,|\\bo\\b|\\bu\\b)\\s*\\b(DNI|NIE|NIF|CIF|pasaporte)\\b)*",
        RegexOption.IGNORE_CASE,
    )

    /** «DNI/NIE del solicitante» se queda en «NIE del solicitante» si se ha elegido NIE. */
    fun titleFor(r: RequiredDoc, chosen: DocKind?): String =
        if (chosen == null || !isOwnId(r)) r.name else ID_LIST.replace(r.name, chosen.label)

    /** Tipos que puede tener el documento que se añada para [r]. */
    fun optionsFor(r: RequiredDoc, chosen: DocKind?): List<DocKind> {
        val kinds = kindsIn(r.name)
        return when {
            kinds.isEmpty() -> listOf(DocKind.OTHER)
            chosen != null && isOwnId(r) && chosen in kinds -> listOf(chosen)
            else -> DocKind.entries.filter { it in kinds }
        }
    }

    /** ¿Está ya aportado lo que pide [r]? */
    fun covers(r: RequiredDoc, docs: List<SourceDoc>, chosen: DocKind? = null): Boolean = docs.any { d ->
        when {
            d.kindWarning != null -> false
            // Se añadió desde la fila de un papel concreto: solo vale para ese.
            d.forNeed.isNotBlank() -> d.forNeed == r.name && (kindsIn(r.name).isEmpty() || d.kind in optionsFor(r, chosen))
            isSomeoneElse(r) && kindsIn(r.name).any { it in IDS } -> false
            kindsIn(r.name).isNotEmpty() -> (d.kind?.let { setOf(it) } ?: kindsIn(d.docType)).any { it in optionsFor(r, chosen) }
            d.kind != null && d.kind != DocKind.OTHER -> false
            else -> words(r.name).let { need -> (words(d.docType) + words(d.name)).any { it in need } }
        }
    }

    /** Aviso si la IA ve un documento de otro tipo que el que se dijo; null si cuadra o no se sabe. */
    fun mismatch(said: DocKind?, seen: String): String? {
        if (said == null || said == DocKind.OTHER) return null
        val kinds = kindsIn(seen)
        if (kinds.isEmpty() || said in kinds) return null
        return "Dijiste ${said.label}, pero parece: $seen"
    }

    private val STOP = setOf(
        "del", "los", "las", "una", "uno", "con", "para", "por", "que", "copia", "original", "documento",
        "documentos", "certificado", "justificante", "datos", "aplica", "fotocopia",
    )

    private fun words(t: String): Set<String> =
        plain(t).split(Regex("[^a-z0-9]+")).filter { it.length >= 3 && it !in STOP }.toSet()
}
