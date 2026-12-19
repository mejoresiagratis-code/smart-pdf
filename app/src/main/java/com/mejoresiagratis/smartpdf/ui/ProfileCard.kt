package com.mejoresiagratis.smartpdf.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mejoresiagratis.smartpdf.core.DocProfile
import com.mejoresiagratis.smartpdf.core.Normalize
import com.mejoresiagratis.smartpdf.core.RequiredDoc
import com.mejoresiagratis.smartpdf.core.SourceDoc

/**
 * «Qué es y qué necesitas»: lo que Claude dice del documento al abrirlo y la documentación que
 * hay que aportar, marcando la que ya se ha añadido. Siempre a la vista en el lienzo (se
 * pliega tocando la cabecera), nunca escondida en un menú.
 */
@Composable
fun ProfileCard(profile: DocProfile, docs: List<SourceDoc>, onAddDocs: () -> Unit, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(docs.isEmpty()) }
    val needed = profile.requiredDocs
    val covered = needed.count { r -> covers(r, docs) }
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
                val about = listOf(profile.purpose, profile.issuer.takeIf { it.isNotBlank() }?.let { "Emite: $it" })
                    .filterNotNull().filter { it.isNotBlank() }
                if (about.isNotEmpty()) Text(about.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                if (needed.isNotEmpty()) {
                    Text("Qué necesitas tener a mano", style = MaterialTheme.typography.labelLarge)
                    needed.forEach { r -> NeededRow(r, covers(r, docs)) }
                }
                profile.tips.forEach { tip ->
                    Text("• $tip", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun NeededRow(r: RequiredDoc, done: Boolean) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            if (done) Icons.Default.CheckCircle else Icons.Outlined.Circle, null,
            Modifier.size(18.dp).padding(top = 2.dp),
            tint = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                r.name + if (r.mandatory) "" else " (si aplica)",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (done) FontWeight.Normal else FontWeight.Medium,
            )
            if (r.why.isNotBlank()) {
                Text(r.why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** ¿Algún documento añadido parece ser este? Compara palabras del nombre con lo que Claude dijo que es. */
private fun covers(r: RequiredDoc, docs: List<SourceDoc>): Boolean {
    fun words(t: String) = Normalize.stripAccents(t.lowercase()).split(Regex("[^a-z0-9]+"))
        .filter { it.length >= 3 && it !in STOP }.toSet()
    val need = words(r.name)
    if (need.isEmpty()) return false
    return docs.any { d -> (words(d.docType) + words(d.name)).any { it in need } }
}

private val STOP = setOf("del", "los", "las", "una", "uno", "con", "para", "por", "que", "copia", "original", "documento")
