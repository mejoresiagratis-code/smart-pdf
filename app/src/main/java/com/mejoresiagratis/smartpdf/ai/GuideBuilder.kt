package com.mejoresiagratis.smartpdf.ai

import com.mejoresiagratis.smartpdf.core.DocProfile
import com.mejoresiagratis.smartpdf.core.DocRule
import com.mejoresiagratis.smartpdf.core.DocRules
import com.mejoresiagratis.smartpdf.core.FieldType
import com.mejoresiagratis.smartpdf.core.FormField
import com.mejoresiagratis.smartpdf.core.FormGuide
import com.mejoresiagratis.smartpdf.core.Question
import com.mejoresiagratis.smartpdf.core.RawQuestion
import com.mejoresiagratis.smartpdf.core.RawRule
import com.mejoresiagratis.smartpdf.core.Relevance
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File

/**
 * Una llamada por formulario: qué trámites permite y qué campos hacen falta solo en algunos casos.
 *
 * La IA propone y el código comprueba: una regla solo sirve para decir «no te hace falta» si la
 * frase en la que se apoya está de verdad en el texto del PDF ([Relevance.verify]). Si no, el campo
 * queda en duda y sigue pendiente.
 */
class GuideBuilder(private val proxy: ClaudeProxy, private val loader: DocExtractor) {

    suspend fun build(pdf: File, fields: List<FormField>, pdfText: String): FormGuide {
        if (fields.isEmpty()) return FormGuide()
        val blocks = loader.loadPdf(pdf)
        if (blocks.isEmpty()) throw ClaudeException("No se pudo leer el PDF")
        val list = fields.mapIndexed { i, f ->
            buildString {
                append("${i + 1}. p. ${f.box.page + 1} · ")
                append(if (f.type == FieldType.CHECKBOX || f.type == FieldType.RADIO) "casilla" else "texto")
                append(" · ${f.label.ifBlank { "sin nombre" }}")
                if (f.group.isNotBlank() && f.group != f.acroName) append(" · apartado: ${f.group}")
                if (f.owner.isNotBlank()) append(" · de: ${f.owner}")
                if (f.meaning.isNotBlank()) append(" · ${f.meaning.take(120)}")
            }
        }
        val out = proxy.call(
            task = "guide_doc",
            system = SYSTEM,
            content = blocks + Block.Text("Campos del formulario:\n${list.joinToString("\n")}"),
            schema = SCHEMA,
        )
        return Relevance.build(
            questions = out.list("questions").map { RawQuestion(it.s("text"), it.b("procedure")) },
            rules = out.list("rules").map { RawRule(it.ints("fields"), it.ints("only_if"), it.s("quote")) },
            fieldIds = fields.map { it.id },
            pdfText = pdfText,
        )
    }

    /** Qué documentos dependen de las respuestas. Solo se mandan la lista y las preguntas, no el PDF. */
    suspend fun docRules(profile: DocProfile, questions: List<Question>): DocRules {
        val docs = profile.requiredDocs
        val out = proxy.call(
            task = "guide_doc",
            system = DOCS_SYSTEM,
            content = listOf(Block.Text(buildString {
                append("Formulario: ${profile.title}\n${profile.purpose}\n\nPreguntas:\n")
                questions.forEachIndexed { i, q -> append("${i + 1}. ${when (q.group) { "" -> ""; FormGuide.PROCEDURE -> "Trámite: "; else -> "${q.group} " }}${q.text}\n") }
                append("\nDocumentos:\n")
                docs.forEachIndexed { i, d -> append("${i + 1}. ${d.name}. ${d.why}${if (d.mandatory) "" else " (solo en algunos casos)"}\n") }
            })),
            schema = DOCS_SCHEMA,
            step = "doc_rules",
        )
        val extra = out.list("new_questions").mapIndexed { i, q -> Question("${DocRules.EXTRA_ID}${i + 1}", q.s("text").trim()) }
        val all = questions + extra
        val rules = out.list("rules").mapNotNull { r ->
            val doc = docs.getOrNull(r.i("doc") - 1) ?: return@mapNotNull null
            // Un número que no existe se conserva: así el documento se sigue pidiendo.
            DocRule(doc.name, r.ints("only_if").map { n -> all.getOrNull(n - 1)?.takeIf { it.text.isNotBlank() }?.id ?: "?" })
        }.filter { it.anyOf.isNotEmpty() }
        val used = rules.flatMap { it.anyOf }.toSet()
        return DocRules(questions, rules, extra.filter { it.id in used })
    }

    private fun JsonObject.ints(key: String): List<Int> = (this[key] as? JsonArray).orEmpty()
        .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt() }

    companion object {
        private val SYSTEM = """
            Eres un gestor administrativo experto en trámites españoles. Recibes un formulario en PDF y la
            lista numerada de sus campos. Tienes que decir qué campos hacen falta SOLO en algunos casos.

            Devuelve:
            - questions: preguntas para saber el caso de la persona, numeradas por su orden desde 1.
              - procedure = true: uno de los trámites que permite este mismo formulario («Alta», «Baja»,
                «Variación de datos»). Pon uno por cada opción, con su nombre corto, sin signos de
                interrogación. Si el formulario sirve para un solo trámite, no pongas ninguno.
              - procedure = false: pregunta de sí o no, corta y sencilla, sobre su situación («¿Actúas con
                representante?», «¿Tienes hijos a tu cargo?»).
              Solo las que cambien qué campos hay que rellenar. Máximo 8 sin contar los trámites.
            - rules: cada regla dice que unos campos solo hacen falta si la respuesta a alguna de las
              preguntas de only_if es «sí».
              - fields: números de los campos.
              - only_if: números de las preguntas.
              - quote: la frase del PDF que lo dice, copiada letra por letra, seguida y entera, de al menos
                cuatro palabras («SÓLO EN CASO DE ARRAIGO FAMILIAR»). Si el PDF no lo dice con palabras,
                déjala vacía: no la inventes, no la resumas y no juntes trozos separados.

            Decir que un campo no hace falta cuando sí hace falta es un error grave. Ante la duda, no pongas
            la regla. No pongas reglas para los campos que se rellenan siempre, ni para las casillas con las
            que se elige el trámite. Si un campo hace falta en varios casos, ponlos todos en only_if.
            Si no hay nada condicionado, devuelve las dos listas vacías. Escribe en español.
        """.trimIndent()

        private val DOCS_SYSTEM = """
            Eres un gestor administrativo experto en trámites españoles. Recibes las preguntas que se le hacen a
            una persona sobre su caso y los documentos que podría tener que aportar con un formulario.

            En rules pon los documentos que SOLO hacen falta si la respuesta a alguna de las preguntas de only_if
            es «sí» («Libro de familia» si tiene hijos a su cargo). doc y only_if son los números de las listas.
            Los documentos que no pongas se piden siempre.

            Si con esas preguntas no se puede saber si un documento hace falta, añade en new_questions la que
            falte, de sí o no, corta, sencilla y que cubra todos los casos en los que se pide. Para un
            certificado de discapacidad que puede ser de la persona o de su familia: «¿Tú o alguien de tu familia
            que pongas en el formulario tenéis una discapacidad reconocida?». Se numeran a continuación de las que
            ya hay. No repitas una que ya esté. Máximo 4, y ninguna para lo que se pide siempre, como el DNI.

            Si un documento sirve para varios casos, pon todas las preguntas en only_if. Ocultar un documento que sí hace falta es un error
            grave: ante la duda, no lo pongas.
        """.trimIndent()

        private val DOCS_SCHEMA: JsonObject = obj(
            "new_questions" to arr(obj("text" to str())),
            "rules" to arr(obj("doc" to int(), "only_if" to arr(int()))),
        )

        private val SCHEMA: JsonObject = obj(
            "questions" to arr(obj("text" to str(), "procedure" to bool())),
            "rules" to arr(obj("fields" to arr(int()), "only_if" to arr(int()), "quote" to str())),
        )
    }
}
