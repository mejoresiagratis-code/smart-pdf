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
    /**
     * Las preguntas con el mismo grupo son alternativas (alta, baja o variación): solo una es «sí».
     * Salvo en [FormGuide.PROCEDURE], el grupo es la pregunta que se enseña encima («¿Cuántos hijos tienes?»).
     */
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
data class FormGuide(
    val questions: List<Question> = emptyList(),
    val rules: List<Rule> = emptyList(),
    /** Día en que una persona revisó la ficha («3-1-2027»). Vacío: no viene de una ficha revisada. */
    val reviewedOn: String = "",
    /** El texto del PDF no se puede leer (o es una imagen), así que no se ha comprobado ninguna frase. */
    val unreadable: Boolean = false,
) {
    companion object {
        /** Grupo de las preguntas que son el trámite que se quiere hacer. */
        const val PROCEDURE = "tramite"
    }
}

/**
 * El documento [doc] solo hay que aportarlo si alguna de las preguntas [anyOf] es «sí» y, cuando hay
 * [andAnyOf], también alguna de esas.
 */
@Serializable
data class DocRule(val doc: String, val anyOf: List<String>, val andAnyOf: List<String> = emptyList())

/** Qué documentación depende de las respuestas. Solo vale para las preguntas con las que se hizo. */
@Serializable
data class DocRules(
    val questions: List<Question>,
    val rules: List<DocRule> = emptyList(),
    /** Preguntas de más, que solo sirven para saber qué documentación aportar. */
    val extra: List<Question> = emptyList(),
) {
    companion object {
        /** Con este prefijo no se confunden con las preguntas del formulario. */
        const val EXTRA_ID = "doc:"
    }
}

/** Pregunta tal como la propone la IA. [procedure]: es uno de los trámites que permite el formulario. */
data class RawQuestion(val text: String, val procedure: Boolean)

/** Regla tal como la propone la IA: números de campo y de pregunta, y la frase en la que se apoya. */
data class RawRule(val fields: List<Int>, val onlyIf: List<Int>, val quote: String)

enum class Need {
    /** No hay ninguna regla sobre el campo: se trata como hasta ahora. */
    NORMAL,
    /** Hace falta según las respuestas. */
    NEEDED,
    /** No se sabe: sigue pendiente. */
    DOUBT,
    /** Las respuestas dicen que no hace falta, pero la regla es de la IA y no se ha podido comprobar. */
    LIKELY_NOT,
    /** Una regla respaldada dice que no hace falta. */
    NOT_NEEDED;

    /** Se ve en gris y no cuenta como pendiente. */
    val skip get() = this == LIKELY_NOT || this == NOT_NEEDED
}

/**
 * Qué campos hacen falta según las respuestas. Lo que no hace falta sale en gris y deja de contar,
 * pero nunca se borra, y si no se ha podido comprobar en el PDF se avisa en la ficha.
 * Sin una respuesta clara, el campo sigue pendiente.
 */
object Relevance {

    private const val MIN_QUOTE_WORDS = 4

    private fun words(t: String): List<String> =
        Normalize.stripAccents(t).lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }

    /** La frase está, palabra por palabra y seguida, en el texto del PDF. */
    fun quoteInText(quote: String, pdfText: String): Boolean {
        val q = words(quote)
        if (q.size < MIN_QUOTE_WORDS) return false
        val text = words(pdfText)
        if (" ${text.joinToString(" ")} ".contains(" ${q.joinToString(" ")} ")) return true
        // Hay PDF que parten las palabras («re presentante», «repre-sentante»): se compara sin espacios,
        // sin dar por buena una cifra a medias («menores de 2» en «menores de 25»).
        val wanted = q.joinToString("")
        val all = text.joinToString("")
        var at = all.indexOf(wanted)
        while (at >= 0) {
            val cutBefore = wanted.first().isDigit() && all.getOrNull(at - 1)?.isDigit() == true
            val cutAfter = wanted.last().isDigit() && all.getOrNull(at + wanted.length)?.isDigit() == true
            if (!cutBefore && !cutAfter) return true
            at = all.indexOf(wanted, at + 1)
        }
        return false
    }

    /** Lo que propone la IA solo cuenta como «lo dice el PDF» si su frase está de verdad en él. */
    fun verify(guide: FormGuide, pdfText: String): FormGuide = guide.copy(
        unreadable = !TextRepair.legible(pdfText),
        rules = guide.rules.map { r ->
            if (r.source == RuleSource.REVIEWED) r
            else r.copy(source = if (quoteInText(r.quote, pdfText)) RuleSource.PDF else RuleSource.AI)
        }
    )

    /** Contesta una pregunta. Un «sí» descarta las demás de su grupo; quitarlo las deja sin contestar. */
    fun answer(guide: FormGuide, answers: Map<String, Answer>, id: String, value: Answer): Map<String, Answer> {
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

    fun needOf(fieldId: String, guide: FormGuide, answers: Map<String, Answer>): Need {
        val rules = guide.rules.filter { fieldId in it.fieldIds }
        if (rules.isEmpty()) return Need.NORMAL
        val known = guide.questions.map { it.id }.toSet()
        val results = rules.map { r ->
            val a = r.anyOf.map { if (it in known) answers[it] ?: Answer.UNKNOWN else Answer.UNKNOWN }
            when {
                Answer.YES in a -> Need.NEEDED
                a.isEmpty() || Answer.UNKNOWN in a -> Need.DOUBT
                r.source == RuleSource.AI -> Need.LIKELY_NOT
                else -> Need.NOT_NEEDED
            }
        }
        return when {
            Need.NEEDED in results -> Need.NEEDED
            Need.DOUBT in results -> Need.DOUBT
            Need.LIKELY_NOT in results -> Need.LIKELY_NOT
            else -> Need.NOT_NEEDED
        }
    }

    /** Lo mismo para un campo entero: lo que rellena la oficina no le toca a la persona. */
    fun needOf(field: FormField, guide: FormGuide?, answers: Map<String, Answer>): Need = when {
        field.office -> Need.NOT_NEEDED
        guide == null -> Need.NORMAL
        else -> needOf(field.id, guide, answers)
    }

    /** Si hay que aportar un documento según las respuestas. Con una sola respuesta en el aire, se sigue pidiendo. */
    fun docNeed(doc: String, docRules: DocRules?, guide: FormGuide?, answers: Map<String, Answer>): Need {
        if (docRules == null || guide == null || docRules.questions != guide.questions) return Need.NORMAL
        val known = (guide.questions + docRules.extra).map { it.id }.toSet()
        fun need(ids: List<String>): Need = when {
            ids.any { it in known && answers[it] == Answer.YES } -> Need.NEEDED
            ids.all { it in known && answers[it] == Answer.NO } -> Need.NOT_NEEDED
            else -> Need.DOUBT
        }
        val needs = docRules.rules.filter { it.doc == doc }.map { r ->
            val both = listOf(r.anyOf, r.andAnyOf).filter { it.isNotEmpty() }.map(::need)
            when {
                Need.NOT_NEEDED in both -> Need.NOT_NEEDED
                Need.DOUBT in both -> Need.DOUBT
                else -> Need.NEEDED
            }
        }
        return when {
            needs.isEmpty() -> Need.NORMAL
            Need.NEEDED in needs -> Need.NEEDED
            Need.DOUBT in needs -> Need.DOUBT
            else -> Need.NOT_NEEDED
        }
    }

    /** Por qué un campo no hace falta o está en duda, y quién lo dice. null si no hay nada que explicar. */
    fun explain(field: FormField, guide: FormGuide?, answers: Map<String, Answer>): String? {
        if (field.office) return "Esto parece que lo rellena la oficina y no tú. Si no es así, puedes escribir igual."
        val need = needOf(field, guide, answers)
        if (guide == null || (need != Need.DOUBT && !need.skip)) return null
        val rules = guide.rules.filter { field.id in it.fieldIds }
        if (need == Need.NOT_NEEDED) return "Según tus respuestas, no te hace falta. " + backing(rules.first(), guide)
        if (need == Need.LIKELY_NOT) {
            return "Según tus respuestas, no parece que te haga falta. " +
                (if (guide.unreadable) "El texto de este PDF no se puede leer y no se ha podido comprobar" else "No se ha podido comprobar en el PDF") +
                ": míralo antes de presentarlo. " +
                backing(rules.first { it.source == RuleSource.AI }, guide)
        }
        val open = guide.questions.firstOrNull { q ->
            rules.any { q.id in it.anyOf } && (answers[q.id] ?: Answer.UNKNOWN) == Answer.UNKNOWN
        }
        if (open != null) {
            return if (open.group == FormGuide.PROCEDURE) "Depende del trámite que vayas a hacer. Elígelo arriba, en la tarjeta del trámite."
            else "Depende de tu caso: ${open.group.ifEmpty { open.text }}"
        }
        return "No se sabe si te hace falta: decide tú. " + backing(rules.first(), guide)
    }

    private fun backing(r: Rule, guide: FormGuide): String {
        val quote = r.quote.trim().trim('«', '»', '"')
        return when (r.source) {
            RuleSource.PDF -> "Lo dice el formulario: «$quote»."
            RuleSource.REVIEWED -> "Ficha revisada" + (if (guide.reviewedOn.isBlank()) "" else " el ${guide.reviewedOn}") + if (quote.isEmpty()) "." else ": «$quote»."
            RuleSource.AI -> if (quote.isEmpty()) "" else "Se apoya en «$quote»."
        }.trim()
    }

    /**
     * Pasa a guía lo que contesta la IA. Las preguntas y los campos llegan por número (desde 1).
     * Un número de pregunta que no existe se conserva como desconocido, para que la regla quede
     * en duda en vez de descartar de más.
     */
    fun build(questions: List<RawQuestion>, rules: List<RawRule>, fieldIds: List<String>, pdfText: String): FormGuide {
        fun qid(n: Int) = "q$n"
        val kept = rules.mapNotNull { r ->
            val ids = r.fields.mapNotNull { fieldIds.getOrNull(it - 1) }.distinct()
            if (ids.isEmpty() || r.onlyIf.isEmpty()) null else Rule(ids, r.onlyIf.map(::qid).distinct(), r.quote.trim())
        }
        val used = kept.flatMap { it.anyOf }.toSet()
        val procedures = questions.withIndex().filter { it.value.procedure }.map { qid(it.index + 1) }
        // Los trámites se enseñan todos si alguno cambia algo: elegir uno descarta los demás.
        val showProcedures = procedures.size > 1 && procedures.any { it in used }
        val qs = questions.mapIndexedNotNull { i, q ->
            val id = qid(i + 1)
            when {
                q.text.isBlank() -> null
                id in procedures && showProcedures -> Question(id, q.text.trim(), FormGuide.PROCEDURE)
                id in used -> Question(id, q.text.trim())
                else -> null
            }
        }
        return verify(FormGuide(qs, if (qs.isEmpty()) emptyList() else kept), pdfText)
    }

    /**
     * Campos que cuentan para el progreso. Uno que no hace falta pero ya tiene valor sigue
     * contando, para que la persona lo vea.
     */
    fun counted(
        fields: List<FormField>,
        values: Map<String, FieldValue>,
        guide: FormGuide?,
        answers: Map<String, Answer>,
    ): List<FormField> = fields.filter {
        !needOf(it, guide, answers).skip || !values[it.id]?.value.isNullOrBlank()
    }
}

fun Session.needOf(f: FormField): Need = Relevance.needOf(f, schema.guide, answers)

/** Campos visibles que cuentan para saber si el trámite está terminado. */
val Session.counted: List<FormField> get() = Relevance.counted(schema.visible, values, schema.guide, answers)
