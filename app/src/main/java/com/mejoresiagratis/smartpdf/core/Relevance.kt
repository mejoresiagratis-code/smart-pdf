package com.mejoresiagratis.smartpdf.core

import kotlinx.serialization.Serializable

/** Respuesta de la persona. No contestar equivale a [UNKNOWN]. */
@Serializable
enum class Answer { YES, NO, UNKNOWN }

/** Una pregunta de sí o no sobre la situación de la persona o el trámite que quiere hacer. */
@Serializable
data class Question(
    val id: String,
    val text: String,
    /** Las preguntas con el mismo grupo son alternativas (alta, baja o variación): solo una es «sí». */
    val group: String = "",
)

/** De dónde sale una regla. */
@Serializable
enum class RuleSource { PDF, REVIEWED, AI }

/**
 * Los campos [fieldIds] solo hacen falta si alguna de las preguntas [anyOf] es «sí».
 * [quote] es la frase del formulario en la que se basa.
 */
@Serializable
data class Rule(
    val fieldIds: List<String>,
    val anyOf: List<String>,
    val quote: String = "",
    val source: RuleSource = RuleSource.AI,
)

/** Preguntas y reglas de un formulario concreto. */
@Serializable
data class Guide(val questions: List<Question> = emptyList(), val rules: List<Rule> = emptyList())

enum class Need {
    /** No hay ninguna regla sobre el campo: se trata como hasta ahora. */
    NORMAL,
    /** Hace falta según las respuestas. */
    NEEDED,
    /** No se sabe: sigue pendiente. */
    DOUBT,
    /** Una regla respaldada dice que no hace falta. */
    NOT_NEEDED,
}

/**
 * Qué campos hacen falta según las respuestas. Ante cualquier duda, el campo sigue pendiente:
 * decir que algo no hace falta cuando sí hace falta es el error caro.
 */
object Relevance {

    private const val MIN_QUOTE_WORDS = 4

    private fun words(t: String): List<String> =
        Normalize.stripAccents(t).lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }

    /** La frase está, palabra por palabra y seguida, en el texto del PDF. */
    fun quoteInText(quote: String, pdfText: String): Boolean {
        val q = words(quote)
        if (q.size < MIN_QUOTE_WORDS) return false
        return " ${words(pdfText).joinToString(" ")} ".contains(" ${q.joinToString(" ")} ")
    }

    /** Lo que propone la IA solo cuenta como «lo dice el PDF» si su frase está de verdad en él. */
    fun verify(guide: Guide, pdfText: String): Guide = guide.copy(
        rules = guide.rules.map { r ->
            if (r.source == RuleSource.REVIEWED) r
            else r.copy(source = if (quoteInText(r.quote, pdfText)) RuleSource.PDF else RuleSource.AI)
        }
    )

    /** Contesta una pregunta. Un «sí» descarta las demás de su grupo; quitarlo las deja sin contestar. */
    fun answer(guide: Guide, answers: Map<String, Answer>, id: String, value: Answer): Map<String, Answer> {
        val group = guide.questions.firstOrNull { it.id == id }?.group.orEmpty()
        val out = answers.toMutableMap()
        if (group.isNotEmpty()) {
            val others = guide.questions.filter { it.group == group && it.id != id }.map { it.id }
            if (value == Answer.YES) others.forEach { out[it] = Answer.NO }
            else if (answers[id] == Answer.YES) others.forEach { out[it] = Answer.UNKNOWN }
        }
        out[id] = value
        return out
    }

    fun needOf(fieldId: String, guide: Guide, answers: Map<String, Answer>): Need {
        val rules = guide.rules.filter { fieldId in it.fieldIds }
        if (rules.isEmpty()) return Need.NORMAL
        val known = guide.questions.map { it.id }.toSet()
        val results = rules.map { r ->
            val a = r.anyOf.map { if (it in known) answers[it] ?: Answer.UNKNOWN else Answer.UNKNOWN }
            when {
                Answer.YES in a -> Need.NEEDED
                a.isEmpty() || Answer.UNKNOWN in a -> Need.DOUBT
                r.source == RuleSource.AI -> Need.DOUBT
                else -> Need.NOT_NEEDED
            }
        }
        return when {
            Need.NEEDED in results -> Need.NEEDED
            Need.DOUBT in results -> Need.DOUBT
            else -> Need.NOT_NEEDED
        }
    }

    /**
     * Campos que cuentan para el progreso. Uno que no hace falta pero ya tiene valor sigue
     * contando, para que la persona lo vea.
     */
    fun counted(
        fields: List<FormField>,
        values: Map<String, FieldValue>,
        guide: Guide,
        answers: Map<String, Answer>,
    ): List<FormField> = fields.filter {
        needOf(it.id, guide, answers) != Need.NOT_NEEDED || !values[it.id]?.value.isNullOrBlank()
    }
}
