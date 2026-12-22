package com.mejoresiagratis.smartpdf.core

import kotlinx.serialization.Serializable
import java.util.Locale

/**
 * Cuánto ha tardado algo, para poder comparar versiones. Se guarda solo en el móvil y no lleva nombres de
 * ficheros, ni textos, ni datos de nadie: qué paso, con qué IA, cuánto y si funcionó.
 */
@Serializable
data class AiTime(
    /** Una tarea de la IA («label_page») o uno de los momentos [AiTimes.SHOWN], [AiTimes.NAMED] y [AiTimes.ALL]. */
    val step: String,
    val ms: Long,
    val at: Long = 0L,
    val version: String = "",
    val model: String = "",
    val ok: Boolean = true,
    /** Tamaño de lo enviado. */
    val kb: Int = 0,
    val tokensIn: Int = 0,
    val tokensOut: Int = 0,
    /** La respuesta se cobró a la tarifa rápida. */
    val fast: Boolean = false,
    val tries: Int = 1,
    /** De [ms], lo que se tardó en conectar y subir la petición. El resto es casi todo la IA. */
    val sendMs: Long = 0,
)

object AiTimes {
    /** Desde que se elige el PDF hasta cada momento. */
    const val SHOWN = "pdf_visible"
    const val NAMED = "campos_con_nombre"
    const val ALL = "todo_leido"

    const val MAX = 300

    private val NAMES = linkedMapOf(
        SHOWN to "Ver el PDF",
        NAMED to "Campos con nombre",
        ALL to "Todo leído",
        "label_page" to "Nombrar los campos de una página",
        "profile_doc" to "Reconocer el documento",
        "guide_doc" to "Qué casillas te tocan",
        "doc_rules" to "Qué documentación te toca",
        "extract_doc" to "Leer un documento tuyo",
    )

    data class Line(val name: String, val version: String, val model: String, val fast: Boolean, val count: Int, val medianMs: Long, val maxMs: Long, val failed: Int, val sendMs: Long = 0)

    /** Una línea por paso, versión, modelo y velocidad. La mediana aguanta mejor un caso raro que la media. */
    fun summary(all: List<AiTime>): List<Line> = all
        .filter { it.step in NAMES }
        .groupBy { listOf(it.step, it.version, it.model, it.fast) }
        .map { (_, group) ->
            val first = group.first()
            val good = group.filter { it.ok }.map { it.ms }.sorted()
            val sent = group.filter { it.ok }.map { it.sendMs }.sorted()
            Line(
                NAMES.getValue(first.step), first.version, first.model, first.fast, good.size,
                median(good), good.lastOrNull() ?: 0, group.size - good.size, median(sent),
            ) to NAMES.keys.indexOf(first.step)
        }
        .sortedWith(compareBy({ it.second }, { it.first.version }, { it.first.model }, { it.first.fast }))
        .map { it.first }

    private fun median(sorted: List<Long>): Long =
        if (sorted.isEmpty()) 0 else (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2

    fun seconds(ms: Long): String = String.format(Locale("es", "ES"), "%.1f s", ms / 1000.0)

    fun text(l: Line): String = buildString {
        append(l.name).append(": ")
        if (l.count == 0) append("sin respuesta")
        else {
            append(seconds(l.medianMs))
            if (l.count > 1) append(" (${l.count} veces, la más lenta ${seconds(l.maxMs)})")
        }
        if (l.sendMs > 0) append(" · subir ${seconds(l.sendMs)}")
        if (l.failed > 0) append(" · ${l.failed} con fallo")
        if (l.fast) append(" · rápida")
    }

    /** Para pegarlo en un mensaje: el resumen y cada medida. */
    fun export(all: List<AiTime>): String = buildString {
        append("SmartPDF, tiempos de la IA\n")
        summary(all).forEach { append("- ${text(it)} [${listOf(it.version, it.model).filter(String::isNotEmpty).joinToString(", ")}]\n") }
        append("\npaso;versión;modelo;ms;ms subir;KB;tokens entrada;tokens salida;rápida;intentos;bien\n")
        all.forEach { append("${it.step};${it.version};${it.model};${it.ms};${it.sendMs};${it.kb};${it.tokensIn};${it.tokensOut};${it.fast};${it.tries};${it.ok}\n") }
    }
}
