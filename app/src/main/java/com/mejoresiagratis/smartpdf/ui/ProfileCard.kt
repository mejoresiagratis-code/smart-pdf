package com.mejoresiagratis.smartpdf.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mejoresiagratis.smartpdf.core.DocKind
import com.mejoresiagratis.smartpdf.core.DocKinds
import com.mejoresiagratis.smartpdf.core.DocProfile
import com.mejoresiagratis.smartpdf.core.Need
import com.mejoresiagratis.smartpdf.core.RequiredDoc
import com.mejoresiagratis.smartpdf.core.SourceDoc

/**
 * «Qué es y qué necesitas»: lo que la IA dice del documento al abrirlo y la documentación que
 * hay que aportar, marcando la que ya se ha añadido. Siempre a la vista en el lienzo (se
 * pliega tocando la cabecera), nunca escondida en un menú.
 *
 * Si el formulario vale para varios documentos de identidad, pregunta con cuál se identifica la
 * persona y enseña solo lo de ese tipo.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileCard(
    profile: DocProfile,
    docs: List<SourceDoc>,
    idKind: DocKind?,
    onIdKind: (DocKind?) -> Unit,
    /** Si un papel hace falta según las respuestas sobre el trámite. */
    needOf: (RequiredDoc) -> Need,
    /** Añadir un papel concreto de la lista. */
    onAddFor: (RequiredDoc) -> Unit,
    onAddDocs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by rememberSaveable { mutableStateOf(docs.isEmpty()) }
    val choices = DocKinds.idChoices(profile.requiredDocs)
    val chosen = idKind?.takeIf { it in choices }
    // Lo que no aplica se oculta, salvo que ya se haya añadido; siempre se puede volver a enseñar.
    val (skipped, needed) = DocKinds.relevant(profile.requiredDocs, chosen)
        .partition { needOf(it) == Need.NOT_NEEDED && !DocKinds.covers(it, docs, chosen) }
    var showSkipped by rememberSaveable { mutableStateOf(false) }
    val covered = needed.count { r -> DocKinds.covers(r, docs, chosen) }
    Card(
        modifier.fillMaxWidth().animateContentSize(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        profile.title.ifBlank { "Documento" },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = if (open) 3 else 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (needed.isNotEmpty()) {
                        Text(
                            "Documentación: $covered de ${needed.size} añadida",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, if (open) "Plegar" else "Desplegar")
            }
            if (open) {
                // Con muchos papeles la lista se desplaza: ni tapa el PDF entero ni esconde el botón.
                Column(
                    Modifier.weight(1f, fill = false).heightIn(max = 280.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val about = listOf(profile.purpose, profile.issuer.takeIf { it.isNotBlank() }?.let { "Emite: $it" })
                        .filterNotNull().filter { it.isNotBlank() }
                    if (about.isNotEmpty()) Text(about.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    if (choices.isNotEmpty()) {
                        Text("¿Con qué documento te identificas?", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            choices.forEach { k ->
                                FilterChip(selected = chosen == k, onClick = { onIdKind(if (chosen == k) null else k) }, label = { Text(k.label) })
                            }
                        }
                    }
                    if (needed.isNotEmpty()) {
                        Text("Qué necesitas tener a mano", style = MaterialTheme.typography.labelLarge)
                        needed.forEach { r ->
                            NeededRow(r, DocKinds.titleFor(r, chosen), DocKinds.covers(r, docs, chosen), sure = needOf(r) == Need.NEEDED, onAdd = { onAddFor(r) })
                        }
                    }
                    if (skipped.isNotEmpty()) {
                        TextButton(onClick = { showSkipped = !showSkipped }) {
                            Text(
                                when {
                                    showSkipped -> "Ocultar lo que no te hace falta"
                                    skipped.size == 1 -> "Ver 1 documento que no te hace falta"
                                    else -> "Ver ${skipped.size} documentos que no te hacen falta"
                                }
                            )
                        }
                        if (showSkipped) skipped.forEach { r ->
                            NeededRow(r, DocKinds.titleFor(r, chosen), done = false, sure = false, onAdd = { onAddFor(r) })
                        }
                    }
                    profile.tips.forEach { tip ->
                        Text("• $tip", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                TonalButton(
                    text = if (docs.isEmpty()) "Añadir documentos" else "Añadir más documentos",
                    icon = Icons.Default.Description,
                    onClick = onAddDocs,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun NeededRow(r: RequiredDoc, title: String, done: Boolean, sure: Boolean, onAdd: () -> Unit) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            if (done) Icons.Default.CheckCircle else Icons.Outlined.Circle, if (done) "Añadido" else "Falta",
            Modifier.size(18.dp).padding(top = 2.dp),
            tint = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title + if (r.mandatory || sure) "" else " (si aplica)",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (done) FontWeight.Normal else FontWeight.Medium,
            )
            if (r.why.isNotBlank()) {
                Text(r.why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (!done) TextButton(onClick = onAdd) { Text("Añadir") }
    }
}

/** «¿Qué documento es?»: se pregunta antes de elegir el fichero y para corregir uno ya añadido. */
@Composable
fun DocKindSheet(title: String, options: List<DocKind>, onPick: (DocKind) -> Unit) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SheetTitle(title)
        options.forEach { k ->
            Surface(
                onClick = { onPick(k) },
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(k.label, style = MaterialTheme.typography.titleSmall)
                    Text(k.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
