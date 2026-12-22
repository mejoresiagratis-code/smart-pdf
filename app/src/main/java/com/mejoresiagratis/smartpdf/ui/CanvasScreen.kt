package com.mejoresiagratis.smartpdf.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.Image
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.res.painterResource
import com.mejoresiagratis.smartpdf.R
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import com.mejoresiagratis.smartpdf.ui.theme.SmartPdf
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.core.content.FileProvider
import com.mejoresiagratis.smartpdf.core.Box as PdfBox
import com.mejoresiagratis.smartpdf.core.Candidate
import com.mejoresiagratis.smartpdf.core.DocKind
import com.mejoresiagratis.smartpdf.core.DocKinds
import com.mejoresiagratis.smartpdf.core.DocStatus
import com.mejoresiagratis.smartpdf.core.FieldSource
import com.mejoresiagratis.smartpdf.core.FieldType
import com.mejoresiagratis.smartpdf.core.FieldValue
import com.mejoresiagratis.smartpdf.core.FormField
import com.mejoresiagratis.smartpdf.core.FormSmarts
import com.mejoresiagratis.smartpdf.core.Merger
import com.mejoresiagratis.smartpdf.core.Need
import com.mejoresiagratis.smartpdf.core.Normalize
import com.mejoresiagratis.smartpdf.core.Progress
import com.mejoresiagratis.smartpdf.core.Relevance
import com.mejoresiagratis.smartpdf.core.RequiredDoc
import com.mejoresiagratis.smartpdf.core.Session
import com.mejoresiagratis.smartpdf.core.SourceDoc
import com.mejoresiagratis.smartpdf.core.ValueStatus
import com.mejoresiagratis.smartpdf.core.counted
import com.mejoresiagratis.smartpdf.core.needOf
import com.mejoresiagratis.smartpdf.ui.theme.EmptyRed
import com.mejoresiagratis.smartpdf.ui.theme.ManualBlue
import com.mejoresiagratis.smartpdf.ui.theme.OkGreen
import com.mejoresiagratis.smartpdf.ui.theme.Review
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
    var showGuide by remember { mutableStateOf(false) }
    var showConsent by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    val listState = rememberLazyListState()

    var showSettings by remember { mutableStateOf(false) }
    // Qué se está añadiendo. Sobrevive a que Android cierre la app con el selector de ficheros abierto.
    var docKind by rememberSaveable { mutableStateOf(DocKind.OTHER) }
    var docNeed by rememberSaveable { mutableStateOf("") }
    /** Tipos entre los que hay que elegir antes de abrir el selector de ficheros; null = no se pregunta. */
    var kindOptions by remember { mutableStateOf<List<DocKind>?>(null) }
    /** Documento ya añadido cuyo tipo se está corrigiendo. */
    var fixingDoc by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current
    val withAi = state.ai == AiStatus.ON || state.ai == AiStatus.FAILING
    /** Lo que se está haciendo con este PDF; no impide usarlo. */
    val working = state.busy ?: state.reading[s.id]

    val pickDocs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        vm.addDocs(uris, docKind, docNeed)
        if (uris.isNotEmpty()) showDocs = true
    }
    fun launchDocs(kind: DocKind) {
        docKind = kind
        if (vm.needsConsent) showConsent = true
        else pickDocs.launch(arrayOf("application/pdf", "image/*"))
    }
    /** Primero qué documento es; después, el fichero. */
    fun askDocs(need: RequiredDoc? = null) {
        docNeed = need?.name.orEmpty()
        val options = need?.let { DocKinds.optionsFor(it, s.idKind) } ?: DocKind.entries.toList()
        if (options.size == 1) launchDocs(options.first()) else kindOptions = options
    }

    val values = fields.associate { it.id to MainViewModel.valueOf(s, it.id) }
    val counted = s.counted
    val pending = counted.filter { Progress.isPending(it, values.getValue(it.id)) }
    val progress = Progress.of(counted, values)
    val pendingIds = pending.map { it.id }.toSet()

    /** Siguiente campo por mirar. [solved]: el que está abierto se acaba de resolver y ya no cuenta. */
    fun nextPending(solved: Boolean = false) {
        val cur = fields.indexOfFirst { it.id == selected }
        // Los enlazados con el resuelto se rellenan con él, aunque el estado aún no haya llegado aquí.
        val done = if (!solved || cur < 0) emptySet() else (FormSmarts.linked(fields, fields[cur]) + fields[cur]).map { it.id }.toSet()
        val others = (fields.drop(cur + 1) + fields.take(maxOf(cur, 0))).filter { it.id !in done }
        val next = others.firstOrNull { it.id in pendingIds }
        when {
            next != null -> selected = next.id
            solved || pending.none { it.id == selected } -> {
                selected = null
                vm.say("Todo revisado. Ya puedes firmar.")
            }
            else -> vm.say("Este es el último que queda.")
        }
    }

    // Mientras se revisa un campo solo quedan el PDF y su ficha, y el PDF se acerca para leer la celda.
    val sel = fields.firstOrNull { it.id == selected }
    val reviewing = sel != null
    var zoomBefore by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(reviewing) {
        if (reviewing) {
            if (zoom < REVIEW_ZOOM) { zoomBefore = zoom; zoom = REVIEW_ZOOM }
        } else {
            zoomBefore?.let { if (zoom == REVIEW_ZOOM) zoom = it }
            zoomBefore = null
        }
    }
    BackHandler(enabled = reviewing) { selected = null }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.pdfName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                navigationIcon = { IconButton(onClick = { vm.go(Screen.HOME) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
                actions = {
                    IconButton(onClick = { zoom = if (zoom >= 2f) 1f else zoom + 0.5f }) { Icon(Icons.Default.ZoomIn, "Zoom") }
                    IconButton(onClick = { showList = true }) { Icon(Icons.AutoMirrored.Filled.List, "Lista de campos") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Más") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(if (withAi) "Volver a leer los campos con IA" else "Activar la IA") }, leadingIcon = { Icon(Icons.Default.AutoAwesome, null) },
                                onClick = { menu = false; if (withAi) vm.relabel() else showSettings = true })
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (sel != null) {
                ReviewPanel {
                    FieldSheet(
                        field = sel,
                        value = values.getValue(sel.id),
                        session = s,
                        withAi = withAi,
                        left = pending.size,
                        onSaveField = { vm.updateField(it) },
                        onValue = { vm.setValue(sel, it) },
                        onPick = { vm.pickCandidate(sel, it) },
                        onRemove = { vm.removeField(sel); selected = null },
                        onLeaveBlank = { vm.leaveBlank(sel); nextPending(solved = true) },
                        onNext = { nextPending(solved = it) },
                        onClose = { selected = null },
                    )
                }
            } else {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TonalButton(
                                text = if (s.docs.isEmpty()) "Docs" else "Docs · ${s.docs.size}",
                                icon = Icons.Default.Description,
                                onClick = { if (s.docs.isEmpty()) askDocs() else showDocs = true },
                            )
                            if (pending.isNotEmpty()) {
                                PrimaryButton(
                                    text = "Revisar (${pending.size})",
                                    compact = true,
                                    onClick = { nextPending() },
                                    modifier = Modifier.weight(1f),
                                )
                                FilledTonalIconButton(onClick = { vm.go(Screen.SIGN) }, modifier = Modifier.size(52.dp)) {
                                    Icon(Icons.Default.Draw, "Firmar")
                                }
                            } else {
                                PrimaryButton(text = "Firmar", icon = Icons.Default.Draw, onClick = { vm.go(Screen.SIGN) }, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) {
            if (!reviewing) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column {
                        if (progress.total > 0) {
                            ProgressSummary(progress.ready, progress.review, progress.empty, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp))
                        }
                        AiStatusChip(state.ai, vm.aiName, onClick = { showSettings = true }, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
                if (working != null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(working, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
                val reading = s.docs.count { it.status == DocStatus.READING || it.status == DocStatus.QUEUED }
                if (reading > 0) {
                    AiBanner(
                        if (reading == 1) "${vm.aiName} está leyendo 1 documento" else "${vm.aiName} está leyendo $reading documentos",
                        Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                    )
                }
                // Se abrió sin IA (o falló) y ahora está activada: se ofrece leerlo, sin hacerlo por su cuenta.
                if (withAi && working == null && fields.isNotEmpty() && (!s.schema.labeled || s.schema.withoutAi)) {
                    TonalButton(
                        "Leer este PDF con ${vm.aiName}", icon = Icons.Default.AutoAwesome, onClick = { vm.relabel() },
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
                    )
                }
                val guide = s.schema.asked
                if (guide != null && guide.questions.isNotEmpty()) {
                    GuideCard(
                        guide, s.answers,
                        skipped = fields.count { s.needOf(it).skip },
                        doubts = fields.count { s.needOf(it) == Need.DOUBT },
                        onOpen = { showGuide = true },
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                    )
                } else if (guide == null && withAi && working == null && fields.isNotEmpty() && s.schema.labeled && !s.schema.withoutAi) {
                    TonalButton(
                        "Ver qué casillas me hacen falta", icon = Icons.Default.AutoAwesome, beta = true, onClick = { vm.findGuide() },
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
                    )
                }
                s.schema.profile?.let { profile ->
                    ProfileCard(
                        profile = profile,
                        docs = s.docs,
                        idKind = s.idKind,
                        onIdKind = { vm.setIdKind(it) },
                        needOf = { Relevance.docNeed(it.name, s.schema.docRules, s.schema.guide, s.answers) },
                        onAddFor = { askDocs(it) },
                        onAddDocs = { askDocs() },
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                    )
                }
                if (fields.isEmpty() && working == null) {
                    Card(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Image(painterResource(R.drawable.ilus_no_fields), null, Modifier.size(width = 88.dp, height = 66.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(
                                "No he encontrado huecos en este PDF. Mantén pulsado sobre la página para añadir uno" +
                                    if (withAi) ", o usa «Volver a leer los campos con IA» en el menú ⋮." else ".",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
            PdfPages(file = File(s.pdfPath), pageSizes = s.schema.pageSizes, zoom = zoom, onZoom = { zoom = it }, listState = listState, focus = sel?.box) { m ->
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
                    // Una casilla que no propone la IA se marca y desmarca tocándola; su ficha se abre manteniendo pulsado.
                    val direct = Progress.isBox(f) && (v.status == ValueStatus.EMPTY || v.status == ValueStatus.MANUAL)
                    FieldOverlay(
                        m, f, v, selected == f.id, skipped = s.needOf(f).skip,
                        onClick = { if (direct) vm.setValue(f, if (Merger.truthy(v.value)) "" else Merger.CHECKED) else selected = f.id },
                        onLongClick = { selected = f.id },
                    )
                }
            }
        }
    }

    if (showDocs) {
        ModalBottomSheet(onDismissRequest = { showDocs = false }) {
            DocsTray(
                s.docs, withAi,
                onAdd = { showDocs = false; askDocs() },
                onOpen = { openDoc(ctx, it) },
                onKind = { fixingDoc = it },
                onRetry = { vm.retryDoc(it) },
                onRemove = { vm.removeDoc(it) },
            )
        }
    }

    kindOptions?.let { options ->
        ModalBottomSheet(onDismissRequest = { kindOptions = null }) {
            DocKindSheet(if (docNeed.isBlank()) "¿Qué documento vas a añadir?" else docNeed, options, onPick = { kind ->
                kindOptions = null
                // Si es tu propio documento, lo que elijas aquí vale también para el resto de la lista.
                val need = s.schema.profile?.requiredDocs?.firstOrNull { it.name == docNeed }
                if (need != null && kind in DocKinds.IDS && DocKinds.isOwnId(need)) vm.setIdKind(kind)
                launchDocs(kind)
            })
        }
    }

    fixingDoc?.let { id ->
        ModalBottomSheet(onDismissRequest = { fixingDoc = null }) {
            DocKindSheet("¿Qué documento es?", DocKind.entries, onPick = { vm.setDocKind(id, it); fixingDoc = null })
        }
    }

    if (showGuide) s.schema.asked?.let { g ->
        ModalBottomSheet(onDismissRequest = { showGuide = false }) {
            GuideSheet(
                g, s.answers, skipped = fields.count { s.needOf(it).skip },
                onAnswer = { id, a -> vm.answer(id, a) }, onDone = { showGuide = false },
            )
        }
    }

    if (showSettings) SettingsDialog(vm) { showSettings = false }

    if (showList) {
        ModalBottomSheet(onDismissRequest = { showList = false }) {
            FieldList(s, onLeaveAllBlank = { vm.leaveAllBlank() }, onOpen = { f ->
                showList = false
                if (f.hidden) vm.restoreField(f)
                selected = f.id
            })
        }
    }

    if (showConsent) {
        AlertDialog(
            onDismissRequest = { showConsent = false },
            title = { Text("Antes de enviar documentos") },
            text = {
                Text(
                    "Para encontrar los datos, los documentos que elijas se envían cifrados a ${vm.aiName} (${vm.settings.provider.company}). " +
                        privacyNote(vm.settings.provider) + " Las copias se guardan solo en este móvil y puedes borrarlas al eliminar el trámite."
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FieldOverlay(m: PageMapper, f: FormField, v: FieldValue, isSelected: Boolean, skipped: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    // Sin marcar no es un fallo, ni vacío lo que no hace falta: se ven en gris, no en rojo.
    val color = when {
        v.status != ValueStatus.EMPTY -> statusColor(v.status)
        skipped -> MaterialTheme.colorScheme.outlineVariant
        Progress.isBox(f) -> MaterialTheme.colorScheme.outline
        else -> statusColor(v.status)
    }
    Box(
        Modifier
            .boxAt(m, f.box)
            .fieldFrame(v.status, color, isSelected)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "Abrir la ficha"),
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
private fun ColumnScope.FieldSheet(
    field: FormField,
    value: FieldValue,
    session: Session,
    withAi: Boolean,
    /** Cuántos campos quedan por mirar, contando este. */
    left: Int,
    onSaveField: (FormField) -> Unit,
    onValue: (String) -> Unit,
    onPick: (Candidate) -> Unit,
    onRemove: () -> Unit,
    onLeaveBlank: () -> Unit,
    /** Pasa al siguiente pendiente; true si este queda resuelto. */
    onNext: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    var editMeaning by remember(field.id) { mutableStateOf(field.label.isBlank() || field.source == FieldSource.USER) }
    var label by remember(field.id) { mutableStateOf(field.label) }
    var meaning by remember(field.id) { mutableStateOf(field.meaning) }
    var owner by remember(field.id) { mutableStateOf(field.owner) }
    var format by remember(field.id) { mutableStateOf(field.format) }
    var type by remember(field.id) { mutableStateOf(field.type) }
    // La IA puede poner nombre al campo con su ficha abierta: se enseña, salvo que ya se esté corrigiendo a mano.
    var shown by remember(field.id) { mutableStateOf(field) }
    LaunchedEffect(field) {
        val untouched = label == shown.label && meaning == shown.meaning && owner == shown.owner && format == shown.format && type == shown.type
        if (untouched) {
            label = field.label; meaning = field.meaning; owner = field.owner; format = field.format; type = field.type
            if (shown.label.isBlank() && field.label.isNotBlank() && field.source != FieldSource.USER) editMeaning = false
        }
        shown = field
    }
    var text by remember(field.id, value.value) { mutableStateOf(value.value) }
    val isText = !Merger.isChoice(field)
    val dirty = isText && text != value.value

    // Cerrar la ficha o pasar a otro campo no pierde lo que ya se había escrito.
    val draft = remember(field.id) { Draft() }
    SideEffect { draft.unsaved = if (dirty) text else null }
    DisposableEffect(field.id) { onDispose { if (!draft.discard) draft.unsaved?.let(onValue) } }

    fun saveAndNext() {
        val solved = if (dirty) text.isNotBlank() else !Progress.isPending(field, value)
        if (dirty) { onValue(text); draft.discard = true }
        onNext(solved)
    }

    // Al cambiar de campo se esconde el teclado, para ver la ficha entera; sale al tocar el campo de texto.
    val focus = LocalFocusManager.current
    LaunchedEffect(field.id) { focus.clearFocus(force = true) }

    // Cada campo se empieza a leer por arriba, aunque en el anterior se hubiera bajado.
    val scroll = rememberScrollState()
    LaunchedEffect(field.id) { scroll.scrollTo(0) }

    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val skipped = value.status == ValueStatus.EMPTY && session.needOf(field).skip
        StatusPill(
            if (skipped) ValueStatus.MANUAL else value.status,
            when {
                skipped && field.office -> "De la oficina"
                skipped -> "No te hace falta"
                Progress.isLeftBlank(value) && isText -> "En blanco"
                else -> shortStatusText(value.status)
            },
        )
        if (left > 0) {
            Spacer(Modifier.width(10.dp))
            Text(if (left == 1) "Queda 1" else "Quedan $left", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = { editMeaning = !editMeaning }) {
            Text(if (editMeaning) "Cerrar edición" else "Editar qué es", style = MaterialTheme.typography.labelMedium)
        }
        IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Cerrar la ficha") }
    }
    Column(
        Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(scroll).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                field.label.ifBlank { "Campo sin nombre" },
                style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (field.meaning.isNotBlank()) {
                Text(field.meaning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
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
                PrimaryButton("Guardar", onClick = {
                    onSaveField(field.copy(label = label.trim(), meaning = meaning.trim(), owner = owner.trim(), format = format, type = type, source = if (field.source == FieldSource.ACROFORM) field.source else FieldSource.USER, confidence = 1f))
                    editMeaning = false
                })
                OutlinedButton(onClick = { draft.discard = true; onRemove() }) {
                    Icon(Icons.Default.Delete, null)
                    Spacer(Modifier.width(4.dp))
                    Text("No es un campo")
                }
            }
            HorizontalDivider()
        }

        // --- Si hace falta ---
        if (value.value.isBlank()) Relevance.explain(field, session.schema.guide, session.answers)?.let { Notice(it, warn = false) }

        // --- Por qué revisar ---
        (value.message ?: statusReason(value.status))?.let { Notice(it) }

        // Con varios valores encontrados, lo primero es elegir; si no, primero el campo para escribir.
        val severalOptions = value.candidates.size > 1
        val options = @Composable {
            SectionLabel("Encontrado en tus documentos")
            val isBox = field.type == FieldType.CHECKBOX || field.type == FieldType.RADIO
            value.candidates.forEach { c -> CandidateRow(c, chosen = c.value == value.value, isBox = isBox, onPick = { text = c.value; onPick(c) }) }
        }
        if (severalOptions) options()

        // --- Valor ---
        when (field.type) {
            FieldType.CHECKBOX, FieldType.RADIO -> Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
                    .clickable { onValue(if (Merger.truthy(value.value)) "" else Merger.CHECKED) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = Merger.truthy(value.value), onCheckedChange = { onValue(if (it) Merger.CHECKED else "") })
                Text(
                    if (field.type == FieldType.RADIO) "Esta es la opción elegida" else "Marcar esta casilla",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            FieldType.CHOICE -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                field.options.forEach { o -> FilterChip(selected = value.value == o, onClick = { onValue(o) }, label = { Text(o) }) }
            }
            else -> {
                OutlinedTextField(
                    text, { text = it },
                    placeholder = { Text("Escribe el dato") },
                    singleLine = field.type != FieldType.MULTILINE,
                    minLines = if (field.type == FieldType.MULTILINE) 3 else 1,
                    supportingText = { if (field.maxLen > 0) Text("${text.length}/${field.maxLen}") },
                    shape = MaterialTheme.shapes.medium,
                    textStyle = MaterialTheme.typography.bodyLarge,
                    keyboardOptions = keyboardFor(field),
                    keyboardActions = KeyboardActions(onNext = { saveAndNext() }),
                    trailingIcon = if (text.isEmpty()) null else {
                        { IconButton(onClick = { text = "" }) { Icon(Icons.Default.Close, "Vaciar") } }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (!severalOptions && value.candidates.isNotEmpty()) {
            options()
        } else if (value.candidates.isEmpty() && withAi && session.docs.isEmpty()) {
            Notice("Añade documentos (DNI, recibos, escrituras…) y la IA buscará este dato.", warn = false)
        }
        if (field.nearbyText.isNotBlank()) {
            SectionLabel("Junto al hueco en el PDF")
            Text(
                field.nearbyText.removePrefix("Ayuda del PDF:").trim(),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4, overflow = TextOverflow.Ellipsis,
            )
        }
        val meta = listOfNotNull(
            "Página ${field.box.page + 1}",
            sourceText(field),
            field.owner.takeIf { it.isNotBlank() }?.let { "de $it" },
        ).joinToString(" · ")
        Text(meta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val twins = FormSmarts.linked(session.schema.fillable, field).size
        if (twins > 0) {
            Text(
                if (twins == 1) "Enlazado con otro hueco: al cambiarlo se cambian los dos" else "Enlazado con $twins huecos más: al cambiarlo se cambian todos",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
            )
        }
    }
    // Los botones quedan fijos: se llega a ellos sin bajar, también con el teclado abierto.
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isText && text.isBlank() && value.status == ValueStatus.EMPTY) {
            TextButton(onClick = { draft.discard = true; onLeaveBlank() }) { Text("Dejar en blanco") }
        }
        PrimaryButton(
            if (dirty) "Guardar y siguiente" else "Siguiente",
            onClick = { saveAndNext() }, icon = Icons.Default.SkipNext, compact = true, modifier = Modifier.weight(1f),
        )
    }
}

/** Ampliación mínima del PDF mientras se revisa un campo. */
private const val REVIEW_ZOOM = 1.8f

/**
 * Hueco de la ficha bajo el PDF. No lo tapa: ocupa como mucho la mitad de lo que deja libre el
 * teclado, y el PDF se queda con el resto para enseñar la celda.
 */
@Composable
private fun ReviewPanel(content: @Composable ColumnScope.() -> Unit) {
    val density = LocalDensity.current
    val keyboard = with(density) { WindowInsets.ime.getBottom(density).toDp() }
    val maxPanel = ((LocalConfiguration.current.screenHeightDp.dp - keyboard) * 0.5f).coerceAtLeast(180.dp)
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        shadowElevation = 8.dp,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().heightIn(max = maxPanel), content = content)
    }
}

/** Lo escrito en una ficha que todavía no se ha guardado. */
private class Draft {
    var unsaved: String? = null
    /** Ya está guardado, o el campo se ha quitado: no hay nada que rescatar. */
    var discard = false
}

/** Teclado adecuado al dato, con «Siguiente» para rellenar seguido. */
private fun keyboardFor(f: FormField) = KeyboardOptions(
    keyboardType = when (f.format) {
        "phone" -> KeyboardType.Phone
        "email" -> KeyboardType.Email
        "postal_code" -> KeyboardType.Number
        "money" -> KeyboardType.Decimal
        else -> KeyboardType.Text
    },
    capitalization = when (f.format) {
        "nif", "iban" -> KeyboardCapitalization.Characters
        "name", "address" -> KeyboardCapitalization.Words
        "email" -> KeyboardCapitalization.None
        else -> KeyboardCapitalization.Sentences
    },
    imeAction = if (f.type == FieldType.MULTILINE) ImeAction.Default else ImeAction.Next,
)

private fun sourceText(f: FormField) = when (f.source) {
    FieldSource.ACROFORM -> "campo del formulario"
    FieldSource.DETECTED -> "hueco detectado"
    FieldSource.AI -> "propuesto por IA"
    FieldSource.USER -> "añadido por ti"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CandidateRow(c: Candidate, chosen: Boolean, isBox: Boolean, onPick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(if (chosen) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else Color.Transparent)
            .border(if (chosen) 1.5.dp else 1.dp, if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
            .clickable(onClick = onPick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val shown = when {
                isBox -> if (Merger.truthy(c.value)) "Marcada" else "Sin marcar"
                else -> c.value.ifBlank { "Sin dato" }
            }
            Text(shown, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (chosen) Text("En uso", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
            else if (c.valid == false) Text("no válido", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
            else Text("Usar", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
        }
        Text(
            c.evidences.joinToString(" · ") { it.where() },
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        c.evidences.firstOrNull { it.quote.isNotBlank() }?.let {
            Text("«${it.quote.take(120)}»", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DocsTray(
    docs: List<SourceDoc>,
    withAi: Boolean,
    onAdd: () -> Unit,
    onOpen: (SourceDoc) -> Unit,
    onKind: (String) -> Unit,
    onRetry: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
        SheetTitle(
            "Documentos",
            if (withAi) "La IA busca en cada uno los datos del formulario y los cruza entre sí."
            else "Sin IA nadie los lee: tócalos para consultarlos mientras escribes.",
        )
        Spacer(Modifier.height(12.dp))
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
            items(docs, key = { it.id }) { d ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable { onOpen(d) }) {
                        Text(d.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val st = when (d.status) {
                            DocStatus.QUEUED -> "En cola"
                            DocStatus.READING -> "Leyendo…"
                            DocStatus.DONE -> listOf(d.docType, "${d.found} datos").filter { it.isNotBlank() }.joinToString(" · ")
                            DocStatus.ERROR -> "Error: ${d.error}"
                            DocStatus.KEPT -> "Solo para consultar"
                        }
                        Text(st, style = MaterialTheme.typography.bodySmall, color = when (d.status) {
                            DocStatus.ERROR -> MaterialTheme.colorScheme.error
                            DocStatus.READING, DocStatus.QUEUED -> SmartPdf.fields.reviewText
                            DocStatus.DONE, DocStatus.KEPT -> MaterialTheme.colorScheme.onSurfaceVariant
                        }, maxLines = 2)
                        if (d.forNeed.isNotBlank()) Text("Para: ${d.forNeed}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        d.kindWarning?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = SmartPdf.fields.reviewText) }
                    }
                    TextButton(onClick = { onKind(d.id) }) { Text(d.kind?.shortLabel ?: "Tipo") }
                    if (withAi && (d.status == DocStatus.ERROR || d.status == DocStatus.KEPT)) IconButton(onClick = { onRetry(d.id) }) { Icon(Icons.Default.Refresh, if (d.status == DocStatus.KEPT) "Leer con IA" else "Reintentar") }
                    IconButton(onClick = { onRemove(d.id) }) { Icon(Icons.Default.Delete, "Quitar") }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        PrimaryButton("Añadir más documentos", onClick = onAdd, icon = Icons.Default.Description, modifier = Modifier.fillMaxWidth())
    }
}

/** Abre la copia del documento en el visor del móvil. */
private fun openDoc(ctx: Context, d: SourceDoc) {
    runCatching {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", File(d.path))
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, d.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FieldList(s: Session, onLeaveAllBlank: () -> Unit, onOpen: (FormField) -> Unit) {
    var filter by remember { mutableStateOf(0) }
    val all = s.schema.fields
    val shown = when (filter) {
        0 -> s.counted.filter { Progress.isPending(it, MainViewModel.valueOf(s, it.id)) }
        1 -> all.filter { !it.hidden }
        3 -> all.filter { !it.hidden && s.needOf(it).skip }
        else -> all.filter { it.hidden }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding()) {
        SheetTitle("Campos del PDF")
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(filter == 0, { filter = 0 }, { Text("Por mirar") })
            FilterChip(filter == 1, { filter = 1 }, { Text("Todos") })
            if (all.any { !it.hidden && s.needOf(it).skip }) FilterChip(filter == 3, { filter = 3 }, { Text("No te hacen falta") })
            FilterChip(filter == 2, { filter = 2 }, { Text("Quitados") })
        }
        val empty = Progress.of(s.counted, s.values).empty
        if (filter == 0 && empty > 0) {
            TextButton(onClick = onLeaveAllBlank) { Text(if (empty == 1) "Dejar en blanco el que está vacío" else "Dejar en blanco los $empty vacíos") }
        }
        if (filter == 0 && shown.isEmpty()) {
            Text("No queda nada por mirar.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 16.dp))
        }
        LazyColumn(Modifier.fillMaxWidth().height(420.dp)) {
            items(shown, key = { it.id }) { f ->
                val v = MainViewModel.valueOf(s, f.id)
                Row(Modifier.fillMaxWidth().clickable { onOpen(f) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(if (v.status == ValueStatus.EMPTY && s.needOf(f).skip) MaterialTheme.colorScheme.outlineVariant else statusColor(v.status)))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(f.label.ifBlank { "Campo sin nombre" }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            (if (f.hidden) "Toca para recuperarlo · " else "") + "p.${f.box.page + 1}" + (if (v.value.isNotBlank()) " · ${v.value}" else if (Progress.isLeftBlank(v) && !Progress.isBox(f)) " · en blanco" else ""),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
