package com.mejoresiagratis.smartpdf.core

import kotlinx.serialization.Serializable

/**
 * Modelo de datos de SmartPDF v2. Kotlin puro (sin Android) para poder probarlo en local.
 *
 * Reglas que vienen de los errores de la v1:
 *  - Cada campo tiene un [FormField.id] propio. El nombre del AcroForm ([FormField.acroName])
 *    es solo un dato: nunca se usa como clave (dobles espacios, «undefined», colisiones…).
 *  - No hay catálogo cerrado de significados: [FormField.meaning] es texto libre que propone
 *    la IA y edita el usuario.
 *  - Las posiciones salen del PDF (o del detector), nunca se inventan.
 */

/**
 * Rectángulo en **puntos PDF**, en el sistema de la página **tal como se ve**: origen arriba a
 * la izquierda, ya aplicados CropBox y /Rotate. Es el mismo sistema que pinta `PdfRenderer`,
 * así que la pantalla solo tiene que escalar.
 */
@Serializable
data class Box(val page: Int, val x: Float, val y: Float, val w: Float, val h: Float) {
    val right get() = x + w
    val bottom get() = y + h
    val cx get() = x + w / 2f
    val cy get() = y + h / 2f
    fun contains(px: Float, py: Float) = px in x..right && py in y..bottom
}

@Serializable
data class PageSize(val w: Float, val h: Float)

enum class FieldType { TEXT, MULTILINE, DATE, CHECKBOX, RADIO, CHOICE }

enum class FieldSource { ACROFORM, DETECTED, AI, USER }

@Serializable
data class FormField(
    val id: String,
    val box: Box,
    val type: FieldType = FieldType.TEXT,
    /** Etiqueta corta para la persona («Nombre del titular»). */
    val label: String = "",
    /** Qué dato va aquí, en texto libre («DNI o NIE de quien firma como titular»). */
    val meaning: String = "",
    /** Pista de formato: date, iban, nif, phone, email, postal_code, number, text… */
    val format: String = "text",
    /** A quién pertenece el dato (titular, cónyuge, empresa, representante…). */
    val owner: String = "",
    /** Sección o bloque del formulario. */
    val group: String = "",
    val source: FieldSource = FieldSource.DETECTED,
    /** 0..1. */
    val confidence: Float = 1f,
    /** Texto impreso cerca del campo, leído del PDF (ayuda a la IA y a la persona). */
    val nearbyText: String = "",
    // --- Solo AcroForm ---
    val acroName: String? = null,
    /** Estado «marcado» real de una casilla o una opción de radio (/Sí, /0, /Opción1…). */
    val onState: String? = null,
    val options: List<String> = emptyList(),
    val maxLen: Int = 0,
    val comb: Boolean = false,
    /** La persona lo ha quitado (falso positivo). Se guarda para no volver a proponerlo. */
    val hidden: Boolean = false,
    /** Lo rellena la oficina, no la persona. Se ve en gris y no cuenta como pendiente. */
    val office: Boolean = false,
    /**
     * Clave de enlace: los campos con la misma clave llevan el mismo dato (la fecha repetida en
     * cada página, el NIF en la cabecera…). Rellenar uno rellena todos. Vacía = sin enlace.
     */
    val linkKey: String = "",
    /**
     * Este hueco lleva la fecha de hoy (fecha de firma o de solicitud), o una parte de ella:
     * «full», «day», «month», «month_name», «year». Vacío = no.
     */
    val today: String = "",
    /** Formato de fecha que pide el formulario («dd/mm/aaaa», «d de mmmm de aaaa»…). */
    val dateFormat: String = "",
)

/** Documentación que pide el trámite. */
@Serializable
data class RequiredDoc(
    val name: String,
    /** Para qué hace falta, en una frase. */
    val why: String = "",
    /** true = obligatoria; false = solo en algunos casos. */
    val mandatory: Boolean = true,
)

/** Qué es el documento y qué hay que aportar, según Claude. */
@Serializable
data class DocProfile(
    /** «Modelo 790 – Tasa por expedición del DNI», «Contrato de arrendamiento de vivienda». */
    val title: String = "",
    /** Organismo o parte que lo emite. */
    val issuer: String = "",
    /** Para qué sirve, en una frase. */
    val purpose: String = "",
    val requiredDocs: List<RequiredDoc> = emptyList(),
    /** Avisos breves: plazos, número de copias, si hay que firmar todas las páginas… */
    val tips: List<String> = emptyList(),
)

@Serializable
data class FormSchema(
    /** SHA-256 del PDF original: permite reutilizar el esquema si se vuelve a subir. */
    val pdfHash: String,
    val pageSizes: List<PageSize>,
    val fields: List<FormField>,
    val isAcroForm: Boolean,
    /** Ya ha pasado por el etiquetado con IA. */
    val labeled: Boolean = false,
    /** Páginas (desde 0) que la IA no pudo leer cuando sí leyó las demás: solo hay que volver a pedir estas. */
    val unread: Set<Int> = emptySet(),
    /** Se guardó con cambios de la persona sin que la IA lo haya leído: puede pedirse más tarde. */
    val withoutAi: Boolean = false,
    /** Qué es el documento y qué documentación pide. null = aún no se ha analizado. */
    val profile: DocProfile? = null,
    /** Huecos de firma que propone la IA al ver las páginas. */
    val aiSpots: List<SignSpot> = emptyList(),
    /** Qué campos hacen falta según el trámite. null = no se sabe; sin preguntas = no hay nada que preguntar. */
    val guide: FormGuide? = null,
    /** Qué documentación depende de esas respuestas. null = aún no se sabe y se pide toda. */
    val docRules: DocRules? = null,
) {
    val visible get() = fields.filter { !it.hidden }
    /** La guía con todas las preguntas que se hacen: las del formulario y las de la documentación. */
    val asked: FormGuide? get() = guide?.let { g ->
        g.copy(questions = g.questions + docRules?.takeIf { it.questions == g.questions }?.extra.orEmpty())
    }
    /** Los que rellena la persona: en estos se proponen datos. */
    val fillable get() = visible.filter { !it.office }
}

// ------------------------------------------------------------------------------------------
// Documentos aportados y valores
// ------------------------------------------------------------------------------------------

enum class DocStatus {
    QUEUED, READING, DONE, ERROR,
    /** Guardado para consultarlo: sin IA nadie lo lee. */
    KEPT,
}

@Serializable
data class SourceDoc(
    val id: String,
    val name: String,
    /** Ruta de la copia privada dentro de la app. */
    val path: String,
    val mime: String,
    val status: DocStatus = DocStatus.QUEUED,
    /** Qué documento dice Claude que es («DNI», «Certificado bancario»…). */
    val docType: String = "",
    val found: Int = 0,
    val error: String? = null,
    /** Qué documento dijo la persona que es. null en los trámites de versiones anteriores. */
    val kind: DocKind? = null,
    /** Papel de la lista «qué necesitas» para el que se añadió; vacío si no fue para uno concreto. */
    val forNeed: String = "",
    /** La IA ve un documento de otro tipo que el elegido. */
    val kindWarning: String? = null,
)

/** Una aparición de un dato en un documento. */
@Serializable
data class Evidence(
    val docId: String,
    val docName: String,
    val page: Int = 0,
    /** Texto tal cual aparece en el documento. */
    val quote: String = "",
    /** Valor tal cual lo leyó Claude, antes de normalizar. */
    val raw: String = "",
    /** alta | media | baja, según Claude. */
    val confidence: String = "media",
) {
    /** «dni.pdf, p. 2». La IA ya cuenta las páginas desde 1; 0 es que no la dijo. */
    fun where(): String = docName.take(28) + if (page > 0) ", p. $page" else ""
}

/** Un valor posible para un campo, con todas las apariciones que lo respaldan. */
@Serializable
data class Candidate(
    val value: String,
    val evidences: List<Evidence>,
    /** null = no hay validador para ese formato; true/false = pasa o no el dígito de control. */
    val valid: Boolean? = null,
)

enum class ValueStatus {
    /** Sin valor. */
    EMPTY,
    /** Coincide en 2 o más documentos, o 1 documento + validación correcta. */
    CONFIRMED,
    /** Una sola fuente, sin validación que lo respalde: conviene mirarlo. */
    SINGLE,
    /** Varios documentos dicen cosas distintas: la persona elige. */
    CONFLICT,
    /** El valor no pasa la validación (DNI, IBAN…). */
    INVALID,
    /** Lo ha escrito o elegido la persona. */
    MANUAL,
}

@Serializable
data class FieldValue(
    val fieldId: String,
    val value: String = "",
    val status: ValueStatus = ValueStatus.EMPTY,
    val candidates: List<Candidate> = emptyList(),
    val message: String? = null,
)

// ------------------------------------------------------------------------------------------
// Firma
// ------------------------------------------------------------------------------------------

enum class SpotKind { SIGNATURE, INITIALS, DATE }

enum class SpotSource { ACROFORM_SIG, TEXT_CUE, AI, USER }

@Serializable
data class SignSpot(
    val id: String,
    val box: Box,
    val kind: SpotKind = SpotKind.SIGNATURE,
    val source: SpotSource = SpotSource.TEXT_CUE,
    val label: String = "",
    val confidence: Float = 0.7f,
    /** Parece que firma otra persona (la empresa, la oficina…): se enseña, pero no entra en «Firmar los N». */
    val other: Boolean = false,
)

/** Una firma (o fecha) ya colocada en la página. */
@Serializable
data class Placement(
    val id: String,
    val box: Box,
    val kind: SpotKind = SpotKind.SIGNATURE,
    /** Para [SpotKind.DATE]: el texto a estampar. */
    val text: String = "",
)

/** Todo lo que hace falta para retomar un trámite. Se guarda en disco tras cada cambio. */
@Serializable
data class Session(
    val id: String,
    val pdfName: String,
    val pdfPath: String,
    val schema: FormSchema,
    val docs: List<SourceDoc> = emptyList(),
    /** Con qué se identifica quien rellena (DNI, NIE o CIF): filtra la documentación que se pide. */
    val idKind: DocKind? = null,
    /** Trámite elegido y respuestas sobre el caso de la persona. */
    val answers: Map<String, Answer> = emptyMap(),
    val values: Map<String, FieldValue> = emptyMap(),
    val spots: List<SignSpot> = emptyList(),
    val placements: List<Placement> = emptyList(),
    val createdAt: Long = 0L,
)
