package com.mejoresiagratis.smartpdf.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mejoresiagratis.smartpdf.core.Answer
import com.mejoresiagratis.smartpdf.core.FormGuide
import com.mejoresiagratis.smartpdf.core.RuleSource

/** En el lienzo: qué trámite se ha elegido y cuántas casillas quedan fuera. Se toca para contestar. */
@Composable
fun GuideCard(guide: FormGuide, answers: Map<String, Answer>, skipped: Int, doubts: Int, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val chosen = guide.questions.firstOrNull { it.group == FormGuide.PROCEDURE && answers[it.id] == Answer.YES }
    val left = openQuestions(guide, answers)
    Card(
        onClick = onOpen,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        chosen?.text ?: "¿Qué casillas te tocan?",
                        style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    BetaTag()
                }
                val parts = listOfNotNull(
                    skipped.takeIf { it > 0 }?.let { skippedText(it) },
                    left.takeIf { it > 0 }?.let { if (it == 1) "Queda 1 pregunta" else "Quedan $it preguntas" },
                    // Con todo contestado, lo que sigue en duda es lo que no se pudo comprobar.
                    doubts.takeIf { it > 0 && left == 0 }?.let { if (it == 1) "1 en duda" else "$it en duda" },
                )
                Text(
                    parts.joinToString(" · ").ifEmpty { "Toca para cambiar tus respuestas" },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.Default.Edit, "Contestar", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Preguntas sobre el trámite. Contestar no borra ni esconde nada, y se puede cambiar cuando se quiera. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GuideSheet(
    guide: FormGuide,
    answers: Map<String, Answer>,
    skipped: Int,
    onAnswer: (String, Answer) -> Unit,
    onDone: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SheetTitle(
            "¿Qué casillas te tocan?",
            "Está en fase beta y puede equivocarse: revisa las casillas en gris antes de presentar el PDF. No se borra nada y puedes rellenarlas igual.",
            action = { BetaTag() },
        )
        if (guide.rules.any { it.source == RuleSource.AI }) {
            Notice(
                if (guide.unreadable) "El texto de este PDF no se puede leer, así que no se ha podido comprobar lo que propone la IA. También sale en gris: míralo antes de presentarlo."
                else "Una parte no se ha podido comprobar en el PDF. También sale en gris: míralo antes de presentarlo."
            )
        }
        guide.questions.filter { it.group.isNotEmpty() }.groupBy { it.group }.forEach { (group, options) ->
            Text(if (group == FormGuide.PROCEDURE) "¿Qué trámite vas a hacer?" else group, style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { q ->
                    val yes = answers[q.id] == Answer.YES
                    FilterChip(selected = yes, onClick = { onAnswer(q.id, if (yes) Answer.UNKNOWN else Answer.YES) }, label = { Text(q.text) })
                }
            }
        }
        guide.questions.filter { it.group.isEmpty() }.forEach { q ->
            Text(q.text, style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Answer.YES to "Sí", Answer.NO to "No", Answer.UNKNOWN to "No lo sé").forEach { (a, name) ->
                    FilterChip(selected = answers[q.id] == a, onClick = { onAnswer(q.id, a) }, label = { Text(name) })
                }
            }
        }
        if (skipped > 0) Text(skippedText(skipped), style = MaterialTheme.typography.bodyMedium)
        PrimaryButton("Listo", onClick = onDone, modifier = Modifier.fillMaxWidth())
    }
}

private fun skippedText(n: Int) = if (n == 1) "1 casilla no te hace falta" else "$n casillas no te hacen falta"

/** Preguntas sin contestar. Los trámites son una sola. «No lo sé» es una respuesta. */
private fun openQuestions(guide: FormGuide, answers: Map<String, Answer>): Int {
    val (single, grouped) = guide.questions.partition { it.group.isEmpty() }
    return single.count { it.id !in answers } + grouped.groupBy { it.group }.values.count { g -> g.none { answers[it.id] == Answer.YES } }
}
