package com.mejoresiagratis.smartpdf.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mejoresiagratis.smartpdf.core.Box as PdfBox
import com.mejoresiagratis.smartpdf.core.FieldType
import com.mejoresiagratis.smartpdf.core.FormField
import com.mejoresiagratis.smartpdf.core.Framing
import com.mejoresiagratis.smartpdf.core.PageSize
import com.mejoresiagratis.smartpdf.pdf.PdfPageRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/**
 * Convierte entre puntos PDF de una página y dp en pantalla. [scale] = dp por punto.
 */
class PageMapper(val page: Int, val size: PageSize, val scale: Float) {
    fun x(pt: Float): Dp = (pt * scale).dp
    fun y(pt: Float): Dp = (pt * scale).dp
    fun toPt(dpValue: Float) = dpValue / scale
}

@Composable
fun rememberRenderer(file: File): PdfPageRenderer? {
    val r = remember(file) { runCatching { PdfPageRenderer(file) }.getOrNull() }
    DisposableEffect(r) { onDispose { r?.close() } }
    return r
}

@Composable
private fun pageBitmap(renderer: PdfPageRenderer, page: Int, widthPx: Int): ImageBitmap? {
    val bmp by produceState<ImageBitmap?>(null, renderer, page, widthPx) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                synchronized(renderer) {
                    renderer.render(page, widthPx).copy(Bitmap.Config.ARGB_8888, false)
                }.asImageBitmap()
            }.getOrNull()
        }
    }
    return bmp
}

/**
 * Lista vertical de páginas con una capa encima para pintar campos, firmas, etc.
 * [zoom] multiplica el ancho de la página respecto al de la pantalla (1 = encaja).
 * Con dos dedos se amplía sobre el punto que se está mirando; [onZoom] recibe el valor nuevo.
 * [focus] es la celda que se está revisando: se centra al cambiar de celda y también cuando cambia
 * el hueco disponible (al salir el teclado, por ejemplo).
 */
@Composable
fun PdfPages(
    file: File,
    pageSizes: List<PageSize>,
    zoom: Float,
    onZoom: (Float) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    focus: PdfBox? = null,
    overlay: @Composable BoxScope.(PageMapper) -> Unit,
) {
    val renderer = rememberRenderer(file)
    val density = LocalDensity.current
    val hScroll = rememberScrollState()
    // Mientras dura el gesto solo se escala lo ya pintado; las páginas se vuelven a dibujar al soltar.
    var pinch by remember { mutableFloatStateOf(1f) }
    var center by remember { mutableStateOf(Offset.Zero) }
    var anchor by remember { mutableStateOf<ZoomAnchor?>(null) }
    val currentZoom by rememberUpdatedState(zoom)
    val currentOnZoom by rememberUpdatedState(onZoom)
    var frame by remember { mutableStateOf(IntSize.Zero) }
    val shownZoom = remember { floatArrayOf(zoom) }

    suspend fun centerOn(box: PdfBox) {
        val page = pageSizes.getOrNull(box.page) ?: return
        val pad = with(density) { PAGE_PADDING.toPx() }
        val gap = with(density) { PAGE_GAP.toPx() }
        val margin = with(density) { 24.dp.toPx() }
        val k = (frame.width - 2 * pad) * currentZoom / page.w // píxeles por punto
        val x = Framing.offset(pad + box.x * k, box.w * k, frame.width, margin)
        val y = Framing.offset(pad + gap + box.y * k, box.h * k, frame.height, margin)
        coroutineScope {
            if (currentZoom > 1f) launch { hScroll.animateScrollTo(x.coerceAtLeast(0)) }
            listState.animateScrollToItem(box.page, y)
        }
    }

    LaunchedEffect(zoom, focus) {
        val pinched = anchor
        val k = zoom / shownZoom[0]
        anchor = null
        shownZoom[0] = zoom
        // Al ampliar con el botón, o al volver de una revisión, se conserva el centro de lo que se veía.
        val target = pinched ?: if (k != 1f && focus == null) {
            zoomAnchor(listState, hScroll.value, Offset(frame.width / 2f, frame.height / 2f), k)
        } else null
        withFrameNanos { } // espera a que las páginas tengan ya su tamaño nuevo
        if (target != null) {
            hScroll.scrollTo(target.x)
            listState.scrollToItem(target.item, target.y)
        }
        if (focus != null) {
            // Tras ampliar con los dedos manda lo que se ha encuadrado a mano, hasta que cambie el hueco.
            snapshotFlow { frame }.drop(if (pinched != null) 1 else 0).collectLatest { if (it != IntSize.Zero) centerOn(focus) }
        }
    }
    val pinchToZoom = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var pinching = false
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } >= 2) {
                    if (!pinching) {
                        pinching = true
                        center = event.calculateCentroid(useCurrent = true)
                    }
                    pinch = (pinch * event.calculateZoom()).coerceIn(MIN_ZOOM / currentZoom, MAX_ZOOM / currentZoom)
                }
                if (pinching) event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
            if (pinching) {
                val k = pinch
                pinch = 1f
                if (abs(k - 1f) > 0.02f) {
                    // El punto que había entre los dedos se queda donde estaba.
                    anchor = zoomAnchor(listState, hScroll.value, center, k)
                    currentOnZoom(currentZoom * k)
                }
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxSize().onSizeChanged { frame = it }.clipToBounds().background(MaterialTheme.colorScheme.surfaceVariant).then(pinchToZoom)) {
        val pageWidthDp = (maxWidth - PAGE_PADDING * 2) * zoom
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = PAGE_PADDING, end = PAGE_PADDING, top = PAGE_PADDING,
                // Aire al final para que también se puedan centrar las celdas de abajo de la última página.
                bottom = if (focus != null) maxHeight / 2 else PAGE_PADDING,
            ),
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = pinch
                scaleY = pinch
                transformOrigin = if (size.minDimension > 0f) TransformOrigin(center.x / size.width, center.y / size.height) else TransformOrigin.Center
            }.then(if (zoom > 1f) Modifier.horizontalScroll(hScroll) else Modifier),
        ) {
            items(pageSizes.size) { index ->
                val size = pageSizes[index]
                val mapper = PageMapper(index, size, pageWidthDp.value / size.w)
                val widthPx = with(density) { pageWidthDp.toPx() }.toInt().coerceIn(200, 2600)
                Box(
                    Modifier
                        .padding(vertical = PAGE_GAP)
                        .width(pageWidthDp)
                        .aspectRatio(size.w / size.h)
                        .background(Color.White),
                ) {
                    if (renderer != null) {
                        val img = pageBitmap(renderer, index, widthPx)
                        if (img != null) {
                            Image(img, contentDescription = "Página ${index + 1}", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                        } else {
                            CircularProgressIndicator(Modifier.align(Alignment.Center))
                        }
                    }
                    overlay(mapper)
                    Text(
                        "${index + 1}/${pageSizes.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp)
                            .background(Color(0x99000000), MaterialTheme.shapes.small).padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

private val PAGE_PADDING = 8.dp
private val PAGE_GAP = 6.dp
private const val MIN_ZOOM = 1f
private const val MAX_ZOOM = 3f

/** Dónde hay que quedar después de ampliar: página, desplazamiento dentro de ella y horizontal. */
private data class ZoomAnchor(val item: Int, val x: Int, val y: Int)

/** Al multiplicar el tamaño por [k], el punto [at] de la pantalla se queda donde estaba. */
private fun zoomAnchor(list: LazyListState, scrollX: Int, at: Offset, k: Float) = ZoomAnchor(
    item = list.firstVisibleItemIndex,
    x = ((scrollX + at.x) * k - at.x).toInt().coerceAtLeast(0),
    y = ((list.firstVisibleItemScrollOffset + at.y) * k - at.y).toInt(),
)

/**
 * Coloca un elemento sobre la caja PDF [b] dentro de la capa de su página. Si la caja es más pequeña
 * que [minDp] (página sin ampliar), crece por igual hacia todos los lados: así sigue centrada en su sitio.
 */
fun Modifier.boxAt(m: PageMapper, b: PdfBox, minDp: Float = 12f): Modifier {
    val w = maxOf(m.x(b.w), minDp.dp)
    val h = maxOf(m.y(b.h), minDp.dp)
    return this.offset(x = m.x(b.x) - (w - m.x(b.w)) / 2, y = m.y(b.y) - (h - m.y(b.h)) / 2)
        .size(width = w, height = h)
}

/**
 * Un valor tal como quedará en el PDF: la letra va en puntos de la página (mismas medidas que
 * `PdfFiller.drawText`), así que ocupa lo mismo con cualquier ampliación, y encoge si no cabe a lo ancho.
 */
@Composable
fun PrintedText(text: String, f: FormField, m: PageMapper) {
    val isBox = f.type == FieldType.CHECKBOX || f.type == FieldType.RADIO
    val wraps = f.type == FieldType.MULTILINE && f.box.h > 24f
    val shown = if (wraps) text else text.replace("\n", " ")
    val style = androidx.compose.ui.text.TextStyle(
        color = Color(0xFF0D1B2A),
        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
            alignment = androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
            trim = androidx.compose.ui.text.style.LineHeightStyle.Trim.None,
        ),
    )
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    // Ancho del texto por cada punto de letra: no depende de la ampliación, se mide una sola vez.
    val widthPerPt = remember(shown, density) {
        val ref = with(density) { 20.dp.toSp() }
        measurer.measure(shown, style.copy(fontSize = ref), softWrap = false, maxLines = 1).size.width / with(density) { 20.dp.toPx() }
    }
    val pt = if (wraps) minOf(10f, f.box.h / 2.4f) else {
        val full = minOf(f.box.h * 0.72f, 11f)
        val fits = if (widthPerPt > 0f) (f.box.w - 4f) / widthPerPt else full
        minOf(full, fits).coerceAtLeast(5f)
    }
    val size = with(density) { m.x(pt).toSp() }
    val align = when { wraps -> Alignment.TopStart; isBox -> Alignment.Center; else -> Alignment.CenterStart }
    Box(Modifier.boxAt(m, f.box, minDp = 0f), contentAlignment = align) {
        Text(
            shown,
            style = style.copy(fontSize = size, lineHeight = size * 1.15f),
            maxLines = if (wraps) Int.MAX_VALUE else 1,
            softWrap = wraps,
            overflow = androidx.compose.ui.text.style.TextOverflow.Visible,
            modifier = if (wraps) Modifier.padding(horizontal = m.x(2f)).wrapContentHeight(Alignment.Top, unbounded = true)
            else Modifier.wrapContentSize(align, unbounded = true).padding(horizontal = if (isBox) 0.dp else m.x(2f)),
        )
    }
}

/**
 * Texto de un valor dentro de su caja. El estilo por defecto de Material trae un interlineado de
 * 24 sp: con letra pequeña la línea es más alta que la caja y el texto se pintaba abajo del todo.
 * Aquí el interlineado se ajusta a la letra y se quita el relleno de fuente.
 */
@Composable
fun BoxText(text: String, boxHeightPt: Float, m: PageMapper, maxSp: Float = 13f, minSp: Float = 6f, scale: Float = 0.62f) {
    val size = (boxHeightPt * m.scale * scale).coerceIn(minSp, maxSp)
    Text(
        text,
        style = androidx.compose.ui.text.TextStyle(
            fontSize = size.sp,
            lineHeight = (size * 1.15f).sp,
            color = Color(0xFF0D1B2A),
            platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                alignment = androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                trim = androidx.compose.ui.text.style.LineHeightStyle.Trim.Both,
            ),
        ),
        maxLines = 1,
        softWrap = false,
        overflow = androidx.compose.ui.text.style.TextOverflow.Clip,
        modifier = Modifier.padding(horizontal = 2.dp),
    )
}
