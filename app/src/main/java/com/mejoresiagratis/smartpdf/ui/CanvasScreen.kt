package com.mejoresiagratis.smartpdf.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.Image
import androidx.compose.material3.Card
import androidx.compose.ui.res.painterResource
import com.mejoresiagratis.smartpdf.R
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mejoresiagratis.smartpdf.core.Box as PdfBox
import com.mejoresiagratis.smartpdf.core.Candidate
import com.mejoresiagratis.smartpdf.core.DocStatus
import com.mejoresiagratis.smartpdf.core.FieldSource
import com.mejoresiagratis.smartpdf.core.FieldType
import com.mejoresiagratis.smartpdf.core.FieldValue
import com.mejoresiagratis.smartpdf.core.FormField
import com.mejoresiagratis.smartpdf.core.Merger
import com.mejoresiagratis.smartpdf.core.Normalize
import com.mejoresiagratis.smartpdf.core.Session
import com.mejoresiagratis.smartpdf.core.SourceDoc
import com.mejoresiagratis.smartpdf.core.ValueStatus
import com.mejoresiagratis.smartpdf.ui.theme.AiAmber
import com.mejoresiagratis.smartpdf.ui.theme.EmptyRed
import com.mejoresiagratis.smartpdf.ui.theme.ManualBlue
import com.mejoresiagratis.smartpdf.ui.theme.OkGreen
import com.mejoresiagratis.smartpdf.ui.theme.Review
import kotlinx.coroutines.launch
import java.io.File

fun statusColor(s: ValueStatus): Color = when (s) {
    ValueStatus.EMPTY -> EmptyRed
    ValueStatus.CONFIRMED -> OkGreen
    ValueStatus.MANUAL -> ManualBlue
    ValueStatus.SINGLE, ValueStatus.CONFLICT, ValueStatus.INVALID -> Review
}

fun statusText(s: ValueStatus): String = when (s) {
    ValueStatus.EMPTY -> "Vacío"
    ValueStatus.CONFIRMED -> "Confirmado"
    ValueStatus.SINGLE -> "Revisar: una sola fuente"
    ValueStatus.CONFLICT -> "Revisar: los documentos no coinciden"
    ValueStatus.INVALID -> "Revisar: no pasa la validación"
    ValueStatus.MANUAL -> "Escrito por ti"
}

/** Lo que falta por mirar: vacío o pendiente de revisión. */
fun needsAttention(v: FieldValue) = v.status != ValueStatus.CONFIRMED && v.status != ValueStatus.MANUAL

/**
 * «Lienzo vivo»: el PDF es la pantalla. Cada hueco se pinta con el color de su estado, se toca
 * para ver y corregir qué es y qué lleva, y los documentos se van añadiendo desde la bandeja.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CanvasScreen(vm: MainViewModel, state: UiState) {
    val s = state.session ?: return
    val fields = s.schema.visible
    var selected by remember { mutableStateOf<String?>(null) }
    var showDocs by remember { mutableStateOf(false) }
    var showList by remember { mutableStateOf(false) }
    var showConsent by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val pickDocs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        vm.addDocs(uris)
        if (uris.isNotEmpty()) showDocs = true
    }
    fun launchDocs() {
        if (!vm.settings.consentAccepted) showConsent = true
        else pickDocs.launch(arrayOf("application/pdf", "image/*"))
    }

    val values = fields.associate { it.id to MainViewModel.valueOf(s, it.id) }
    val pending = fields.filter { needsAttention(values.getValue(it.id)) }
    val ready = fields.size - pending.size

    fun nextPending() {
        val cur = fields.indexOfFirst { it.id == selected }
        val next = (fields.drop(cur + 1) + fields.take(cur + 1)).firstOrNull { needsAttention(values.getValue(it.id)) }
        if (next != null) {
            selected = next.id
            scope.launch { listState.animateScrollToItem(next.box.page) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(s.pdfName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Text("$ready de ${fields.size} listos · ${pending.size} por mirar", style = MaterialTheme.typography.bodySmall)
                    }
                },
                navigationIcon = { IconButton(onClick = { vm.go(Screen.HOME) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
                actions = {
                    IconButton(onClick = { zoom = if (zoom >= 2f) 1f else zoom + 0.5f }) { Icon(Icons.Default.ZoomIn, "Zoom") }
                    IconButton(onClick = { showList = true }) { Icon(Icons.AutoMirrored.Filled.List, "Lista de campos") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Más") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Volver a leer los campos con IA") }, leadingIcon = { Icon(Icons.Default.AutoAwesome, null) },
                                onClick = { menu = false; vm.relabel() })
                        }
                    }
                },
            )
        },
        bottomBar = {
            BottomAppBar {
                OutlinedButton(onClick = { if (s.docs.isEmpty()) launchDocs() else showDocs = true }) {
                    Icon(Icons.Default.Description, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (s.docs.isEmpty()) "Añadir documentos" else "Documentos (${s.docs.size})")
                }
                Spacer(Modifier.weight(1f))
                if (pending.isNotEmpty()) {
                    IconButton(onClick = { nextPending() }) { Icon(Icons.Default.SkipNext, "Siguiente pendiente") }
                }
                Button(onClick = { vm.go(Screen.SIGN) }) {
                    Icon(Icons.Default.Draw, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Firmar")
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (state.busy != null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(state.busy, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
            }
            val reading = s.docs.count { it.status == DocStatus.READING || it.status == DocStatus.QUEUED }
            if (reading > 0) {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = AiAmber)
                Text("Claude está leyendo $reading documento(s)…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            }
            if (fields.isEmpty() && state.busy == null) {
                Card(Modifier.fillMaxWidth().padding(8.dp)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.ilus_no_fields), null, Modifier.size(width = 88.dp, height = 66.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "No he encontrado huecos en este PDF. Mantén pulsado sobre la página para añadir uno, " +
                                "o usa «Volver a leer los campos con IA» en el menú ⋮.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            PdfPages(file = File(s.pdfPath), pageSizes = s.schema.pageSizes, zoom = zoom, listState = listState) { m ->
                // Capa de toques: mantener pulsado añade un hueco donde no lo hay
                Box(
                    Modifier.fillMaxSize().pointerInput(m.page, m.scale) {
                        detectTapGestures(onLongPress = { off ->
                            val xPt = m.toPt(off.x / density)
                            val yPt = m.toPt(off.y / density)
                            val box = PdfBox(m.page, (xPt - 70f).coerceAtLeast(0f), (yPt - 9f).coerceAtLeast(0f), 140f, 18f)
                            selected = vm.addField(box).id
                        })
                    },
                )
                fields.filter { it.box.page == m.page }.forEach { f ->
                    val v = values.getValue(f.id)
                    FieldOverlay(m, f, v, selected == f.id) { selected = f.id }
                }
            }
        }
    }

    // --- Ficha de un campo ---
    val sel = fields.firstOrNull { it.id == selected }
    if (sel != null) {
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { selected = null }, sheetState = sheet) {
            FieldSheet(
                field = sel,
                value = values.getValue(sel.id),
                session = s,
                onSaveField = { vm.updateField(it) },
                onValue = { vm.setValue(sel, it) },
                onPick = { vm.pickCandidate(sel, it) },
                onRemove = { vm.removeField(sel); selected = null },
                onNext = { nextPending() },
            )
        }
    }

    if (showDocs) {
        ModalBottomSheet(onDismissRequest = { showDocs = false }) {
            DocsTray(s.docs, onAdd = { launchDocs() }, onRetry = { vm.retryDoc(it) }, onRemove = { vm.removeDoc(it) })
        }
    }

    if (showList) {
        ModalBottomSheet(onDismissRequest = { showList = false }) {
            FieldList(s, onOpen = { f ->
                showList = false
                if (f.hidden) vm.restoreField(f)
                selected = f.id
                scope.launch { listState.animateScrollToItem(f.box.page) }
            })
        }
    }

    if (showConsent) {
        AlertDialog(
            onDismissRequest = { showConsent = false },
            title = { Text("Antes de enviar documentos") },
            text = {
                Text(
                    "Para encontrar los datos, los documentos que elijas se envían cifrados a la IA de Anthropic (Claude). No se usan para entrenar modelos. Las copias se guardan solo en este móvil " +
                        "y puedes borrarlas al eliminar el trámite."
                )
            },
            confirmButton = {
                Button(onClick = {
                    vm.settings.consentAccepted = true
                    showConsent = false
                    pickDocs.launch(arrayOf("application/pdf", "image/*"))
                }) { Text("Entendido") }
            },
            dismissButton = { TextButton(onClick = { showConsent = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun FieldOverlay(m: PageMapper, f: FormField, v: FieldValue, isSelected: Boolean, onClick: () -> Unit) {
    val color = statusColor(v.status)
    Box(
        Modifier
            .boxAt(m, f.box)
            .background(color.copy(alpha = if (isSelected) 0.35f else 0.14f))
            .border(if (isSelected) 2.dp else 1.dp, color)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        val shown = when {
            f.type == FieldType.CHECKBOX || f.type == FieldType.RADIO -> if (Merger.truthy(v.value)) "✓" else ""
            else -> v.value
        }
        if (shown.isNotBlank()) BoxText(shown, f.box.h, m)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FieldSheet(
    field: FormField,
    value: FieldValue,
    session: Session,
    onSaveField: (FormField) -> Unit,
    onValue: (String) -> Unit,
    onPick: (Candidate) -> Unit,
    onRemove: () -> Unit,
    onNext: () -> Unit,
) {
    var editMeaning by remember(field.id) { mutableStateOf(field.label.isBlank() || field.source == FieldSource.USER) }
    var label by remember(field.id) { mutableStateOf(field.label) }
    var meaning by remember(field.id) { mutableStateOf(field.meaning) }
    var owner by remember(field.id) { mutableStateOf(field.owner) }
    var format by remember(field.id) { mutableStateOf(field.format) }
    var type by remember(field.id) { mutableStateOf(field.type) }
    var text by remember(field.id, value.value) { mutableStateOf(value.value) }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(field.label.ifBlank { "Campo sin nombre" }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                val sub = listOf(field.meaning, field.owner.takeIf { it.isNotBlank() }?.let { "de: $it" }).filterNotNull().filter { it.isNotBlank() }
                if (sub.isNotEmpty()) Text(sub.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Página ${field.box.page + 1} · ${sourceText(field)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { editMeaning = !editMeaning }) { Text(if (editMeaning) "Cerrar" else "Editar qué es") }
        }

        if (editMeaning) {
            OutlinedTextField(label, { label = it }, label = { Text("Nombre corto") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(meaning, { meaning = it }, label = { Text("Qué dato va aquí") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(owner, { owner = it }, label = { Text("De quién es (titular, empresa…)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Formato", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Normalize.FORMATS.forEach { fmt ->
                    FilterChip(selected = format == fmt, onClick = { format = fmt }, label = { Text(Normalize.FORMAT_LABELS[fmt] ?: fmt) })
                }
            }
            Text("Tipo", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(FieldType.TEXT to "Texto", FieldType.MULTILINE to "Varias líneas", FieldType.DATE to "Fecha", FieldType.CHECKBOX to "Casilla").forEach { (t, name) ->
                    FilterChip(selected = type == t, onClick = { type = t }, label = { Text(name) }, enabled = field.acroName == null || t == field.type)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    onSaveField(field.copy(label = label.trim(), meaning = meaning.trim(), owner = owner.trim(), format = format, type = type, source = if (field.source == FieldSource.ACROFORM) field.source else FieldSource.USER, confidence = 1f))
                    editMeaning = false
                }) { Text("Guardar") }
                OutlinedButton(onClick = onRemove) {
                    Icon(Icons.Default.Delete, null)
                    Spacer(Modifier.width(4.dp))
                    Text("No es un campo")
                }
            }
            HorizontalDivider()
        }

        // --- Valor ---
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(statusColor(value.status), MaterialTheme.shapes.small))
            Spacer(Modifier.width(6.dp))
            Text(statusText(value.status), style = MaterialTheme.typography.labelLarge, color = statusColor(value.status))
        }
        value.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Review) }

        when (field.type) {
            FieldType.CHECKBOX, FieldType.RADIO -> Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = Merger.truthy(value.value), onCheckedChange = { onValue(if (it) Merger.CHECKED else "") })
                Text(if (field.type == FieldType.RADIO) "Esta es la opción elegida" else "Marcar")
            }
            FieldType.CHOICE -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                field.options.forEach { o -> FilterChip(selected = value.value == o, onClick = { onValue(o) }, label = { Text(o) }) }
            }
            else -> {
                OutlinedTextField(
                    text, { text = it },
                    label = { Text("Valor") },
                    singleLine = field.type != FieldType.MULTILINE,
                    minLines = if (field.type == FieldType.MULTILINE) 3 else 1,
                    supportingText = { if (field.maxLen > 0) Text("${text.length}/${field.maxLen}") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onValue(text) }, enabled = text != value.value) { Text("Usar este valor") }
                    if (value.value.isNotBlank()) TextButton(onClick = { onValue(""); text = "" }) { Text("Vaciar") }
                }
            }
        }

        if (value.candidates.isNotEmpty()) {
            Text("Encontrado en tus documentos", style = MaterialTheme.typography.labelLarge)
            value.candidates.forEach { c -> CandidateRow(c, chosen = c.value == value.value, onPick = { onPick(c) }) }
        } else if (session.docs.isEmpty()) {
            Text("Añade documentos (DNI, recibos, escrituras…) y Claude buscará este dato.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (field.nearbyText.isNotBlank()) {
            Text("En el PDF: ${field.nearbyText}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedButton(onClick = onNext, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.SkipNext, null)
            Spacer(Modifier.width(6.dp))
            Text("Siguiente pendiente")
        }
    }
}

private fun sourceText(f: FormField) = when (f.source) {
    FieldSource.ACROFORM -> "campo del formulario"
    FieldSource.DETECTED -> "hueco detectado"
    FieldSource.AI -> "propuesto por IA"
    FieldSource.USER -> "añadido por ti"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CandidateRow(c: Candidate, chosen: Boolean, onPick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .border(if (chosen) 2.dp else 1.dp, if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
            .clickable(onClick = onPick)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(c.value.ifBlank { "(vacío)" }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (c.valid == false) Text("no válido", color = EmptyRed, style = MaterialTheme.typography.labelSmall)
            if (c.valid == true) Text("válido", color = OkGreen, style = MaterialTheme.typography.labelSmall)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            c.evidences.forEach { e ->
                AssistChip(onClick = onPick, label = { Text("${e.docName.take(22)} · p.${e.page + 1}", maxLines = 1) })
            }
        }
        c.evidences.firstOrNull { it.quote.isNotBlank() }?.let {
            Text("«${it.quote.take(120)}»", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DocsTray(docs: List<SourceDoc>, onAdd: () -> Unit, onRetry: (String) -> Unit, onRemove: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
        Text("Documentos", style = MaterialTheme.typography.titleLarge)
        Text("Claude busca en cada uno todos los datos del formulario y los cruza entre sí.", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.fillMaxWidth().height((docs.size.coerceIn(1, 5) * 64).dp)) {
            items(docs, key = { it.id }) { d ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(d.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val st = when (d.status) {
                            DocStatus.QUEUED -> "En cola"
                            DocStatus.READING -> "Leyendo…"
                            DocStatus.DONE -> listOf(d.docType, "${d.found} datos").filter { it.isNotBlank() }.joinToString(" · ")
                            DocStatus.ERROR -> "Error: ${d.error}"
                        }
                        Text(st, style = MaterialTheme.typography.bodySmall, color = if (d.status == DocStatus.ERROR) EmptyRed else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                    }
                    if (d.status == DocStatus.ERROR) IconButton(onClick = { onRetry(d.id) }) { Icon(Icons.Default.Refresh, "Reintentar") }
                    IconButton(onClick = { onRemove(d.id) }) { Icon(Icons.Default.Delete, "Quitar") }
                }
            }
        }
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text("Añadir más documentos") }
    }
}

@Composable
private fun FieldList(s: Session, onOpen: (FormField) -> Unit) {
    var filter by remember { mutableStateOf(0) }
    val all = s.schema.fields
    val shown = when (filter) {
        0 -> all.filter { !it.hidden && needsAttention(MainViewModel.valueOf(s, it.id)) }
        1 -> all.filter { !it.hidden }
        else -> all.filter { it.hidden }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).navigationBarsPadding()) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(filter == 0, { filter = 0 }, { Text("Por mirar") })
            FilterChip(filter == 1, { filter = 1 }, { Text("Todos") })
            FilterChip(filter == 2, { filter = 2 }, { Text("Quitados") })
        }
        LazyColumn(Modifier.fillMaxWidth().height(420.dp)) {
            items(shown, key = { it.id }) { f ->
                val v = MainViewModel.valueOf(s, f.id)
                Row(Modifier.fillMaxWidth().clickable { onOpen(f) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(statusColor(v.status), MaterialTheme.shapes.small))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(f.label.ifBlank { "Campo sin nombre" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            (if (f.hidden) "Toca para recuperarlo · " else "") + "p.${f.box.page + 1}" + (if (v.value.isNotBlank()) " · ${v.value}" else ""),
                            style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
