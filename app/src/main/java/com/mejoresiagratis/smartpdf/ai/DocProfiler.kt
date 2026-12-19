package com.mejoresiagratis.smartpdf.ai

import com.mejoresiagratis.smartpdf.core.DocProfile
import com.mejoresiagratis.smartpdf.core.RequiredDoc
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/**
 * Una llamada por formulario: qué documento es, para qué sirve y qué documentación hay que
 * aportar. Vale para cualquier PDF (formularios oficiales, contratos, solicitudes privadas…).
 * Va en paralelo al etiquetado de campos y su resultado se guarda con el esquema del PDF.
 */
class DocProfiler(private val proxy: ClaudeProxy, private val loader: DocExtractor) {

    suspend fun profile(pdf: File, firstPageText: String): DocProfile {
        val blocks = loader.loadPdf(pdf)
        if (blocks.isEmpty()) throw ClaudeException("No se pudo leer el PDF")
        val out = proxy.call(
            task = "profile_doc",
            system = SYSTEM,
            content = blocks + Block.Text(
                buildString {
                    append("Este es el formulario que la persona quiere rellenar.")
                    if (firstPageText.isNotBlank()) append(" Texto del inicio: «${firstPageText.take(600)}».")
                }
            ),
            schema = SCHEMA,
        )
        return DocProfile(
            title = out.s("title"),
            issuer = out.s("issuer"),
            purpose = out.s("purpose"),
            requiredDocs = out.list("required_docs").map {
                RequiredDoc(it.s("name"), it.s("why"), it.b("mandatory"))
            }.filter { it.name.isNotBlank() },
            tips = (out["tips"] as? JsonArray).orEmpty()
                .mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }
                .filter { it.isNotBlank() },
        )
    }

    companion object {
        private val SYSTEM = """
            Eres un gestor administrativo experto, sobre todo en trámites españoles, pero sabes leer
            cualquier formulario o contrato. Recibes un PDF que una persona tiene que rellenar y firmar.

            Devuelve:
            - title: qué documento es, con su nombre o número oficial si lo tiene («Modelo 790 código 012 –
              Tasa de expedición de DNI», «Solicitud de empadronamiento», «Contrato de arrendamiento»).
            - issuer: organismo, empresa o parte que lo emite. Vacío si no se sabe.
            - purpose: para qué sirve, en una frase sencilla.
            - required_docs: la documentación que normalmente hay que tener a mano o adjuntar para
              rellenarlo y presentarlo (DNI/NIE, certificado bancario, justificante de pago, escrituras,
              nóminas, libro de familia…). Primero lo que el propio PDF pide de forma expresa; después lo
              habitual para ese trámite. Para cada uno: name (corto), why (para qué, en una frase) y
              mandatory (false si solo hace falta en algunos casos). Máximo 8. No inventes requisitos
              raros; si no hay nada claro, devuelve solo lo que pida el PDF.
            - tips: hasta 3 avisos breves y útiles que salgan del PDF (plazos, número de ejemplares, firmar
              todas las páginas, presentar en sede electrónica…). Lista vacía si no hay nada.
            Escribe en español, frases cortas, sin tecnicismos.
        """.trimIndent()

        private val SCHEMA: JsonObject = obj(
            "title" to str(),
            "issuer" to str(),
            "purpose" to str(),
            "required_docs" to arr(obj(
                "name" to str(),
                "why" to str(),
                "mandatory" to bool(),
            )),
            "tips" to arr(str()),
        )
    }
}
