package com.mejoresiagratis.smartpdf.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mejoresiagratis.smartpdf.core.ValueStatus
import com.mejoresiagratis.smartpdf.ui.theme.SmartPdf

/*
 * Piezas comunes del estilo «Papel, tinta y sello»: botones píldora de 52 dp, barra de progreso
 * por estados, aviso ámbar de IA y etiqueta de estado. Las pantallas usan estas piezas para que
 * todo se vea igual.
 */

val PillShape = RoundedCornerShape(50)
private val ButtonHeight = 52.dp
private val ButtonPadding = PaddingValues(horizontal = 22.dp)

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    trailingIcon: ImageVector? = null,
    /** Menos margen a los lados, para barras donde el texto debe caber entero. */
    compact: Boolean = false,
) {
    Button(
        onClick = onClick, enabled = enabled, shape = PillShape,
        contentPadding = if (compact) PaddingValues(horizontal = 10.dp) else ButtonPadding,
        modifier = modifier.heightIn(min = ButtonHeight),
    ) { ButtonContent(text, icon, trailingIcon) }
}

@Composable
fun TonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    /** Función en pruebas: lleva la etiqueta «BETA». */
    beta: Boolean = false,
) {
    FilledTonalButton(
        onClick = onClick, enabled = enabled, shape = PillShape, contentPadding = PaddingValues(horizontal = 18.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.primary,
        ),
        modifier = modifier.heightIn(min = ButtonHeight),
    ) { ButtonContent(text, icon, null, beta) }
}

/** Marca una función que todavía está en pruebas. */
@Composable
fun BetaTag(modifier: Modifier = Modifier) {
    val f = SmartPdf.fields
    Text(
        "BETA", style = MaterialTheme.typography.labelSmall, color = f.aiText, maxLines = 1,
        modifier = modifier.clip(PillShape).background(f.aiBg).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
private fun RowScope.ButtonContent(text: String, icon: ImageVector?, trailingIcon: ImageVector?, beta: Boolean = false) {
    if (icon != null) {
        Icon(icon, null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
    }
    Text(
        text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = if (beta) Modifier.weight(1f, fill = false) else Modifier,
    )
    if (beta) {
        Spacer(Modifier.width(8.dp))
        BetaTag()
    }
    if (trailingIcon != null) {
        Spacer(Modifier.width(6.dp))
        Icon(trailingIcon, null, Modifier.size(20.dp))
    }
}

/** Barra segmentada: listos (tinta), por revisar (ámbar), vacíos (gris cálido). */
@Composable
fun ProgressSegments(ready: Int, review: Int, empty: Int, modifier: Modifier = Modifier, height: Dp = 6.dp) {
    val f = SmartPdf.fields
    val track = MaterialTheme.colorScheme.surfaceVariant
    Row(
        modifier.fillMaxWidth().height(height).clip(PillShape).background(track),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (ready > 0) Box(Modifier.weight(ready.toFloat()).height(height).background(f.ready))
        if (review > 0) Box(Modifier.weight(review.toFloat()).height(height).background(f.review))
        if (empty > 0) Box(Modifier.weight(empty.toFloat()).height(height).background(track))
    }
}

/** Resumen «12 de 18 listos · 4 revisar · 2 vacíos» con su barra. */
@Composable
fun ProgressSummary(ready: Int, review: Int, empty: Int, modifier: Modifier = Modifier) {
    val total = ready + review + empty
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("$ready de $total listos", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            val rest = listOfNotNull(
                review.takeIf { it > 0 }?.let { "$it revisar" },
                empty.takeIf { it > 0 }?.let { "$it vacíos" },
            )
            if (rest.isNotEmpty()) Text(rest.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = SmartPdf.fields.reviewText)
        }
        ProgressSegments(ready, review, empty)
    }
}

/** Aviso ámbar: solo cuando la IA trabaja o algo pide atención. */
@Composable
fun AiBanner(text: String, modifier: Modifier = Modifier) {
    val f = SmartPdf.fields
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(f.aiBg).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(f.review))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = f.aiText)
    }
}

/** Etiqueta de estado de un campo. */
@Composable
fun StatusPill(s: ValueStatus, text: String = shortStatusText(s)) {
    val f = SmartPdf.fields
    val (bg, fg) = when (s) {
        ValueStatus.CONFIRMED, ValueStatus.MANUAL -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
        ValueStatus.EMPTY -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        else -> f.aiBg to f.aiText
    }
    Text(
        text, style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1,
        modifier = Modifier.clip(PillShape).background(bg).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** Marco de un hueco en el PDF: se distingue por forma además de por color. */
fun Modifier.fieldFrame(s: ValueStatus, color: Color, selected: Boolean): Modifier = drawBehind {
    val r = CornerRadius(3.dp.toPx())
    val fill = when (s) {
        ValueStatus.EMPTY, ValueStatus.MANUAL -> if (selected) 0.18f else 0f
        ValueStatus.CONFIRMED -> if (selected) 0.30f else 0.12f
        else -> if (selected) 0.35f else 0.20f
    }
    if (selected) {
        // Halo alrededor de la celda que se revisa: se distingue aunque esté entre muchas iguales.
        val halo = 4.dp.toPx()
        drawRoundRect(
            color.copy(alpha = 0.28f),
            topLeft = Offset(-halo, -halo), size = Size(size.width + 2 * halo, size.height + 2 * halo),
            cornerRadius = CornerRadius(r.x + halo),
        )
    }
    if (fill > 0f) drawRoundRect(color.copy(alpha = fill), cornerRadius = r)
    val w = when {
        selected -> 2.5.dp.toPx()
        s == ValueStatus.SINGLE || s == ValueStatus.CONFLICT || s == ValueStatus.INVALID -> 2.dp.toPx()
        else -> 1.5.dp.toPx()
    }
    val dash = if (s == ValueStatus.EMPTY && !selected) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx())) else null
    drawRoundRect(color, cornerRadius = r, style = Stroke(width = w, pathEffect = dash))
}

/** Texto corto para la etiqueta de estado: nunca parte la cabecera de una ficha. */
fun shortStatusText(s: ValueStatus): String = when (s) {
    ValueStatus.EMPTY -> "Vacío"
    ValueStatus.CONFIRMED -> "Listo"
    ValueStatus.MANUAL -> "Escrito por ti"
    ValueStatus.SINGLE, ValueStatus.CONFLICT, ValueStatus.INVALID -> "Revisar"
}

/** Por qué hay que revisar un valor, en una frase. */
fun statusReason(s: ValueStatus): String? = when (s) {
    ValueStatus.SINGLE -> "Solo aparece en un documento. Compruébalo antes de firmar."
    ValueStatus.CONFLICT -> "Tus documentos dicen cosas distintas. Elige el valor correcto."
    ValueStatus.INVALID -> "El valor no tiene el formato esperado."
    else -> null
}

/** Cabecera común de las hojas inferiores: título, ayuda opcional y acción a la derecha. */
@Composable
fun SheetTitle(title: String, help: String? = null, action: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (action != null) action()
        }
        if (help != null) Text(help, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Título pequeño de sección dentro de una hoja. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

/** Aviso dentro de una hoja: ámbar para revisar, neutro para información. */
@Composable
fun Notice(text: String, warn: Boolean = true, modifier: Modifier = Modifier) {
    val f = SmartPdf.fields
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (warn) f.aiText else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (warn) f.aiBg else MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}
