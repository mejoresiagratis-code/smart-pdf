package com.mejoresiagratis.smartpdf.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mejoresiagratis.smartpdf.core.Box as PdfBox
import com.mejoresiagratis.smartpdf.core.PageSize
import com.mejoresiagratis.smartpdf.pdf.PdfPageRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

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
 */
@Composable
fun PdfPages(
    file: File,
    pageSizes: List<PageSize>,
    zoom: Float,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(8.dp),
    overlay: @Composable BoxScope.(PageMapper) -> Unit,
) {
    val renderer = rememberRenderer(file)
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) {
        val pageWidthDp = (maxWidth - 16.dp) * zoom
        val hScroll = rememberScrollState()
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize().then(if (zoom > 1f) Modifier.horizontalScroll(hScroll) else Modifier),
        ) {
            items(pageSizes.size) { index ->
                val size = pageSizes[index]
                val mapper = PageMapper(index, size, pageWidthDp.value / size.w)
                val widthPx = with(density) { pageWidthDp.toPx() }.toInt().coerceIn(200, 2600)
                Box(
                    Modifier
                        .padding(vertical = 6.dp)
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

/** Coloca un elemento sobre la caja PDF [b] dentro de la capa de su página. */
fun Modifier.boxAt(m: PageMapper, b: PdfBox, minDp: Float = 12f): Modifier =
    this.offset(x = m.x(b.x), y = m.y(b.y))
        .size(width = maxOf(m.x(b.w), minDp.dp), height = maxOf(m.y(b.h), minDp.dp))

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
