package com.mejoresiagratis.smartpdf.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AColor
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mejoresiagratis.smartpdf.core.Box as PdfBox
import com.mejoresiagratis.smartpdf.core.FieldType
import com.mejoresiagratis.smartpdf.core.Merger
import com.mejoresiagratis.smartpdf.core.Placement
import com.mejoresiagratis.smartpdf.core.Progress
import com.mejoresiagratis.smartpdf.core.Session
import com.mejoresiagratis.smartpdf.core.counted
import com.mejoresiagratis.smartpdf.core.SpotKind
import com.mejoresiagratis.smartpdf.sign.SignatureCanvas
import com.mejoresiagratis.smartpdf.sign.SignatureCropDialog
import com.mejoresiagratis.smartpdf.sign.SignatureData
import com.mejoresiagratis.smartpdf.sign.SignatureEraserDialog
import com.mejoresiagratis.smartpdf.sign.SignatureProcessor
import com.mejoresiagratis.smartpdf.sign.TypedSignature
import com.mejoresiagratis.smartpdf.ui.theme.AiAmber
import com.mejoresiagratis.smartpdf.ui.theme.Review
import com.mejoresiagratis.smartpdf.ui.theme.SealInk
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import java.io.File

private val INK = AColor.rgb(20, 30, 90)

/**
 * Firma: vista previa con los datos ya puestos, huecos de firma sugeridos (en ámbar) y
 * colocación libre manteniendo pulsado en cualquier sitio. Las firmas se arrastran y se
 * cambian de tamaño con el asa de la esquina.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignScreen(vm: MainViewModel, state: UiState) {
    val s = state.session ?: return
    var mode by remember { mutableStateOf(SpotKind.SIGNATURE) }
    var selected by remember { mutableStateOf<String?>(null) }
    var capture by remember { mutableStateOf<Boolean?>(null) } // null = cerrado; true = iniciales
    var everyPage by remember { mutableStateOf(false) } // al crear las iniciales, ponerlas en todas las páginas
    var retouch by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }

    val sigImg = remember(state.signature) { state.signature?.let { decode(it) } }
    val iniImg = remember(state.initials) { state.initials?.let { decode(it) } }
    // Los huecos detectados solo se muestran si la persona lo pide: la detección falla a menudo.
    var showSpots by remember(s.id) { mutableStateOf(false) }
    val free = if (!showSpots) emptyList() else s.spots.filter { sp -> s.placements.none { PdfOverlap.near(it.box, sp.box) } }

    var confirm by remember { mutableStateOf(false) }
    val warnings = beforeGenerating(s)

    // Sin firma guardada, lo primero es crearla (a mano o desde una foto).
    LaunchedEffect(Unit) { if (state.signature == null) capture = false }

    fun needSignatureFor(kind: SpotKind): Boolean = when (kind) {
        SpotKind.SIGNATURE -> state.signature == null
        SpotKind.INITIALS -> state.signature == null && state.initials == null
        SpotKind.DATE -> false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Firmar") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                navigationIcon = { IconButton(onClick = { vm.go(Screen.CANVAS) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
                actions = { TextButton(onClick = { zoom = if (zoom >= 2f) 1f else zoom + 0.5f }) { Text("${(zoom * 100).toInt()}%") } },
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val mine = free.count { !it.other }
                        if (mine > 0) {
                            TonalButton(
                                text = if (mine == 1) "Firmar el hueco" else "Firmar los $mine",
                                onClick = { if (state.signature == null) capture = false else vm.signAllSpots() },
                            )
                        }
                        PrimaryButton("Generar PDF", onClick = { if (warnings.isEmpty()) vm.generate() else confirm = true }, enabled = state.busy == null, modifier = Modifier.weight(1f))
                    }
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (state.busy != null) LinearProgressIndicator(Modifier.fillMaxWidth())
            // Firma guardada, modo de colocación y deshacer
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(width = 110.dp, height = 44.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small)
                        .background(Color.White, MaterialTheme.shapes.small)
                        .clickable { capture = false },
                    contentAlignment = Alignment.Center,
                ) {
                    if (sigImg != null) Image(sigImg, "Tu firma", Modifier.padding(4.dp).fillMaxSize(), contentScale = ContentScale.Fit)
                    else Text("Crear firma", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(onClick = { capture = false }) { Text(if (sigImg != null) "Cambiar" else "Crear") }
                if (sigImg != null) TextButton(onClick = { retouch = true }) { Text("Retocar") }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { vm.undoPlacement() }, enabled = state.undoSteps > 0) {
                    Icon(Icons.AutoMirrored.Filled.Undo, "Deshacer")
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(mode == SpotKind.SIGNATURE, { mode = SpotKind.SIGNATURE }, { Text("Firma") })
                FilterChip(mode == SpotKind.INITIALS, { mode = SpotKind.INITIALS; if (state.initials == null) capture = true }, { Text("Iniciales") })
                FilterChip(mode == SpotKind.DATE, { mode = SpotKind.DATE }, { Text("Fecha") })
                if (s.spots.isNotEmpty()) {
                    FilterChip(showSpots, { showSpots = !showSpots }, { Text("Detectar huecos de firma (${s.spots.count { !it.other }})") })
                }
            }
            if (mode == SpotKind.INITIALS && s.schema.pageSizes.size > 1) {
                TonalButton(
                    "Poner en todas las páginas",
                    onClick = {
                        val ini = state.initials
                        if (ini == null) { everyPage = true; capture = true } else vm.initialsOnEveryPage(ini)
                    },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
            Text(
                if (mode == SpotKind.INITIALS) "O mantén pulsado en la página donde quieras ponerlas" else "Mantén pulsado en la página donde quieras ponerla",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )

            PdfPages(file = File(s.pdfPath), pageSizes = s.schema.pageSizes, zoom = zoom, onZoom = { zoom = it }) { m ->
                Box(
                    Modifier.fillMaxSize().pointerInput(m.page, m.scale, mode, state.signature, state.initials) {
                        detectTapGestures(
                            onTap = { selected = null },
                            onLongPress = { off ->
                                if (needSignatureFor(mode)) {
                                    capture = mode == SpotKind.INITIALS
                                } else {
                                    val xPt = m.toPt(off.x / density)
                                    val yPt = m.toPt(off.y / density)
                                    val (w, h) = defaultSize(mode, if (mode == SpotKind.INITIALS) state.initials ?: state.signature else state.signature)
                                    vm.addPlacement(PdfBox(m.page, (xPt - w / 2).coerceAtLeast(0f), (yPt - h / 2).coerceAtLeast(0f), w, h), mode)
                                }
                            },
                        )
                    },
                )
                // Vista previa de los datos rellenados
                s.schema.visible.filter { it.box.page == m.page }.forEach { f ->
                    val v = s.values[f.id]?.value.orEmpty()
                    val shown = if (f.type == FieldType.CHECKBOX || f.type == FieldType.RADIO) (if (Merger.truthy(v)) "X" else "") else v
                    if (shown.isNotBlank()) PrintedText(shown, f, m)
                }
                // Huecos sugeridos
                free.filter { it.box.page == m.page }.forEach { sp ->
                    Box(
                        Modifier.boxAt(m, sp.box, minDp = 24f)
                            .background((if (sp.other) MaterialTheme.colorScheme.outline else AiAmber).copy(alpha = 0.18f), RoundedCornerShape(3.dp))
                            .border(1.5.dp, if (sp.other) MaterialTheme.colorScheme.outline else Review, RoundedCornerShape(3.dp))
                            .clickable {
                                if (needSignatureFor(sp.kind)) capture = sp.kind == SpotKind.INITIALS
                                else vm.addPlacement(sp.box, sp.kind)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            when (sp.kind) { SpotKind.SIGNATURE -> if (sp.other) "Firma otra persona" else "Firma aquí"; SpotKind.INITIALS -> "Iniciales"; SpotKind.DATE -> "Fecha" },
                            fontSize = 10.sp, color = SealInk, fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                // Firmas colocadas
                s.placements.filter { it.box.page == m.page }.forEach { pl ->
                    PlacedItem(
                        m = m, pl = pl,
                        image = when (pl.kind) { SpotKind.SIGNATURE -> sigImg; SpotKind.INITIALS -> iniImg ?: sigImg; SpotKind.DATE -> null },
                        isSelected = selected == pl.id,
                        onSelect = { selected = pl.id },
                        onChange = { vm.movePlacement(pl.id, it) },
                        onRemove = { vm.removePlacement(pl.id); selected = null },
                    )
                }
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Antes de generar el PDF") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { warnings.forEach { Text("• $it") } }
            },
            confirmButton = { Button(onClick = { confirm = false; vm.generate() }) { Text("Generar igualmente") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Volver") } },
        )
    }
    capture?.let { initials ->
        SignatureCaptureDialog(
            initials = initials,
            onDone = { data ->
                vm.saveSignature(data, initials)
                if (initials && everyPage) vm.initialsOnEveryPage(data)
                everyPage = false; capture = null
            },
            onCancel = { everyPage = false; capture = null },
        )
    }
    if (retouch && state.signature != null) {
        val bmp = remember(state.signature) { BitmapFactory.decodeByteArray(state.signature.pngBytes, 0, state.signature.pngBytes.size) }
        if (bmp != null) {
            SignatureEraserDialog(
                original = bmp,
                onSave = { vm.saveSignature(SignatureProcessor().toSignatureData(it), false); retouch = false },
                onCancel = { retouch = false },
            )
        }
    }
}

/** Lo que conviene saber antes de dar el PDF por terminado. Lo que está en gris no cuenta. Vacío = todo en orden. */
private fun beforeGenerating(s: Session): List<String> {
    val fields = s.schema.visible
    val p = Progress.of(s.counted, s.values)
    val invalid = fields.count { f -> s.values[f.id]?.let { Progress.isInvalidManual(it) } == true }
    return listOfNotNull(
        "No has puesto ninguna firma.".takeIf { s.placements.none { it.kind == SpotKind.SIGNATURE } },
        p.review.takeIf { it > 0 }?.let { if (it == 1) "Hay 1 dato propuesto sin revisar." else "Hay $it datos propuestos sin revisar." },
        invalid.takeIf { it > 0 }?.let { if (it == 1) "1 dato que escribiste no pasa la comprobación." else "$it datos que escribiste no pasan la comprobación." },
        p.empty.takeIf { it > 0 }?.let { if (it == 1) "Queda 1 campo vacío." else "Quedan $it campos vacíos." },
    )
}

private fun decode(d: SignatureData): ImageBitmap? =
    BitmapFactory.decodeByteArray(d.pngBytes, 0, d.pngBytes.size)?.asImageBitmap()

/** Tamaño inicial en puntos: firma ~ 150 pt de ancho respetando su proporción. */
internal fun defaultSize(kind: SpotKind, sig: SignatureData?): Pair<Float, Float> = when (kind) {
    SpotKind.DATE -> 80f to 16f
    SpotKind.INITIALS -> 60f to (60f * (sig?.aspectRatio ?: 0.5f)).coerceIn(18f, 50f)
    SpotKind.SIGNATURE -> 150f to (150f * (sig?.aspectRatio ?: 0.4f)).coerceIn(30f, 90f)
}

@Composable
private fun PlacedItem(
    m: PageMapper,
    pl: Placement,
    image: ImageBitmap?,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onChange: (PdfBox) -> Unit,
    onRemove: () -> Unit,
) {
    // Arrastre local en puntos; se confirma al soltar para no guardar en disco en cada frame
    var dx by remember(pl.id, pl.box) { mutableFloatStateOf(0f) }
    var dy by remember(pl.id, pl.box) { mutableFloatStateOf(0f) }
    var dw by remember(pl.id, pl.box) { mutableFloatStateOf(0f) }
    val current by rememberUpdatedState(pl.box)
    val box = pl.box.copy(x = pl.box.x + dx, y = pl.box.y + dy, w = (pl.box.w + dw).coerceAtLeast(20f), h = ((pl.box.w + dw).coerceAtLeast(20f)) * (pl.box.h / pl.box.w))

    Box(
        Modifier.boxAt(m, box)
            .then(if (isSelected) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary) else Modifier)
            .pointerInput(pl.id) {
                detectTapGestures(onTap = { onSelect() })
            }
            .pointerInput(pl.id, m.scale) {
                detectDragGestures(
                    onDragStart = { onSelect() },
                    onDrag = { change, amount ->
                        change.consume()
                        dx += m.toPt(amount.x / density)
                        dy += m.toPt(amount.y / density)
                    },
                    onDragEnd = { onChange(current.copy(x = current.x + dx, y = current.y + dy)) },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        if (pl.kind == SpotKind.DATE) {
            BoxText(pl.text, box.h, m, maxSp = 16f, minSp = 7f, scale = 0.7f)
        } else if (image != null) {
            Image(image, "Firma", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        if (isSelected) {
            IconButton(onClick = onRemove, modifier = Modifier.align(Alignment.TopEnd).size(24.dp).background(MaterialTheme.colorScheme.errorContainer, MaterialTheme.shapes.small)) {
                Icon(Icons.Default.Close, "Quitar", Modifier.size(16.dp))
            }
            if (pl.kind != SpotKind.DATE) {
                Box(
                    Modifier.align(Alignment.BottomEnd).size(26.dp)
                        .background(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)
                        .pointerInput(pl.id, m.scale) {
                            detectDragGestures(
                                onDrag = { change, amount ->
                                    change.consume()
                                    dw += m.toPt(amount.x / density)
                                },
                                onDragEnd = {
                                    val w = (current.w + dw).coerceAtLeast(20f)
                                    onChange(current.copy(w = w, h = w * (current.h / current.w)))
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.OpenInFull, "Cambiar tamaño", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary) }
            }
        }
    }
}

/** Crear la firma (o las iniciales): dibujarla, escribirla o sacarla de una foto. */
@Composable
private fun SignatureCaptureDialog(initials: Boolean, onDone: (SignatureData) -> Unit, onCancel: () -> Unit) {
    val ctx = LocalContext.current
    val processor = remember { SignatureProcessor() }
    var tab by remember { mutableIntStateOf(0) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            photo = runCatching { loadScaled(ctx, uri, 2000) }.getOrNull()
            if (photo == null) error = "No se pudo abrir la foto"
        }
    }

    photo?.let { p ->
        SignatureCropDialog(
            photo = p,
            onConfirm = { cropped ->
                val ink = processor.fromPhoto(cropped, tint = INK)
                photo = null
                if (ink != null) onDone(processor.toSignatureData(ink)) else error = "No se encontró trazo en la foto"
            },
            onUseWholePhoto = {
                val ink = processor.fromPhoto(p, tint = INK)
                photo = null
                if (ink != null) onDone(processor.toSignatureData(ink)) else error = "No se encontró trazo en la foto"
            },
            onCancel = { photo = null },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(if (initials) "Tus iniciales" else "Tu firma") },
        text = {
            Column {
                TabRow(selectedTabIndex = tab) {
                    Tab(tab == 0, { tab = 0 }, text = { Text("Dibujar") })
                    Tab(tab == 1, { tab = 1 }, text = { Text("Escribir") })
                    Tab(tab == 2, { tab = 2 }, text = { Text("Foto") })
                }
                Spacer(Modifier.height(8.dp))
                if (tab == 0) {
                    SignatureCanvas(
                        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline),
                        strokeWidthPx = 6f,
                        onBitmap = { bmp ->
                            val ink = processor.processInk(bmp, 160, INK, SignatureProcessor.Background.TRANSPARENT)
                            if (ink != null) onDone(processor.toSignatureData(ink)) else error = "Dibuja la firma primero"
                        },
                    ) { clear, done ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = clear) { Text("Borrar") }
                            Button(onClick = done) { Text("Usar") }
                        }
                    }
                } else if (tab == 1) {
                    TypedSignatureForm(initials) { text, style ->
                        val ink = TypedSignature.render(ctx, text, style, INK)
                        if (ink != null) onDone(processor.toSignatureData(ink)) else error = "No se pudo crear con ese texto"
                    }
                } else {
                    Text("Firma en un papel blanco, hazle una foto y recórtala.", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { pickPhoto.launch("image/*") }) { Text("Elegir foto") }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancelar") } },
    )
}

/** Escribir el nombre (o las iniciales) y elegir la letra tocando una de las muestras. */
@Composable
private fun TypedSignatureForm(initials: Boolean, onUse: (String, TypedSignature.Style) -> Unit) {
    var text by remember { mutableStateOf("") }
    var style by remember { mutableStateOf(TypedSignature.Style.NOTE) }
    val sample = text.trim().ifEmpty { if (initials) "A. B." else "Tu nombre" }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(TypedSignature.MAX_CHARS) },
            label = { Text(if (initials) "Tus iniciales" else "Tu nombre") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        TypedSignature.Style.entries.forEach { st ->
            val on = st == style
            Box(
                Modifier.fillMaxWidth().height(64.dp)
                    .background(Color.White, MaterialTheme.shapes.small)
                    .border(if (on) 2.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small)
                    .clickable { style = st }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    sample, fontFamily = FontFamily(Font(st.font)), fontSize = 30.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = Color(INK).copy(alpha = if (text.isBlank()) 0.4f else 1f),
                )
            }
        }
        Text(
            "Algunos trámites piden la firma de tu puño y letra: en esos, dibújala o usa una foto.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = { onUse(text, style) }, enabled = text.isNotBlank(), modifier = Modifier.align(Alignment.End)) { Text("Usar") }
    }
}

private fun loadScaled(ctx: android.content.Context, uri: Uri, maxSide: Int): Bitmap? {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
    var sample = 1
    while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= maxSide) sample *= 2
    val o2 = BitmapFactory.Options().apply { inSampleSize = sample }
    return ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) }
}
