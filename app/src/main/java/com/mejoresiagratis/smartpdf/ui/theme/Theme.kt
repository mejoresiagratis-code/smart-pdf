package com.mejoresiagratis.smartpdf.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mejoresiagratis.smartpdf.R

/*
 * «Papel, tinta y sello»: el PDF es el protagonista. Papel claro, tinta verde azulada de la marca
 * y un sello ámbar que solo aparece cuando la IA trabaja o algo pide atención.
 * Los valores coinciden con res/values/colors_brand.xml.
 */

// --- Paleta base ---
val Ink = Color(0xFF0B5D63)          // tinta: acción principal
val InkDeep = Color(0xFF084A4F)
val InkSoft = Color(0xFFDDEFEF)      // botón tonal, fondos de «listo»
val InkNight = Color(0xFF7FCDD3)     // tinta en modo oscuro
val Seal = Color(0xFFF2A33A)         // sello: IA y avisos
val SealInk = Color(0xFF8A4A00)      // texto sobre ámbar claro
val SealSoft = Color(0xFFFCEBD2)
val Paper = Color(0xFFF6F7F5)
val Sheet = Color(0xFFFFFFFF)
val Graphite = Color(0xFF10201F)
val GraphiteSoft = Color(0xFF4A5C5B)
val Line = Color(0xFFE1E6E4)
val Night = Color(0xFF0E1716)
val NightSheet = Color(0xFF172322)
val Brick = Color(0xFFA3352C)        // vacío / error, cálido para no gritar

// Nombres antiguos: se mantienen para no romper llamadas existentes, ya con colores de marca.
val Teal = Ink
val AiAmber = Seal
val Review = Color(0xFFB86200)
val EmptyRed = Brick
val OkGreen = Ink
val ManualBlue = Ink

/** Colores de estado de los huecos del PDF. Se distinguen también por forma (relleno, punto, trazo). */
@Immutable
data class FieldColors(
    val ready: Color,
    val review: Color,
    val reviewText: Color,
    val empty: Color,
    val manual: Color,
    val aiBg: Color,
    val aiText: Color,
)

private val LightFields = FieldColors(
    ready = Ink, review = Review, reviewText = SealInk, empty = Brick, manual = Ink,
    aiBg = SealSoft, aiText = SealInk,
)
private val DarkFields = FieldColors(
    ready = InkNight, review = Color(0xFFF5B661), reviewText = Color(0xFFF8C987), empty = Color(0xFFF2A49C), manual = InkNight,
    aiBg = Color(0xFF3A2A12), aiText = Color(0xFFF8C987),
)

val LocalFieldColors = staticCompositionLocalOf { LightFields }

object SmartPdf {
    val fields: FieldColors
        @Composable @ReadOnlyComposable get() = LocalFieldColors.current
}

private val Light = lightColorScheme(
    primary = Ink,
    onPrimary = Color.White,
    primaryContainer = InkSoft,
    onPrimaryContainer = InkDeep,
    secondary = GraphiteSoft,
    onSecondary = Color.White,
    secondaryContainer = InkSoft,
    onSecondaryContainer = InkDeep,
    tertiary = Seal,
    onTertiary = Graphite,
    tertiaryContainer = SealSoft,
    onTertiaryContainer = SealInk,
    background = Paper,
    onBackground = Graphite,
    surface = Paper,
    onSurface = Graphite,
    surfaceVariant = Color(0xFFEDEFEE),
    onSurfaceVariant = GraphiteSoft,
    surfaceContainerLowest = Sheet,
    surfaceContainerLow = Sheet,
    surfaceContainer = Sheet,
    surfaceContainerHigh = Sheet,
    surfaceContainerHighest = Color(0xFFEDEFEE),
    surfaceTint = Color.Transparent,
    outline = Color(0xFFB9C3C1),
    outlineVariant = Line,
    error = Brick,
    onError = Color.White,
    errorContainer = Color(0xFFF7DEDB),
    onErrorContainer = Color(0xFF5E1610),
)

private val Dark = darkColorScheme(
    primary = InkNight,
    onPrimary = Color(0xFF00363A),
    primaryContainer = Color(0xFF0F4448),
    onPrimaryContainer = Color(0xFFCFEDEE),
    secondary = Color(0xFFB4C4C2),
    secondaryContainer = Color(0xFF213230),
    onSecondaryContainer = Color(0xFFCFEDEE),
    tertiary = Seal,
    onTertiary = Graphite,
    tertiaryContainer = Color(0xFF3A2A12),
    onTertiaryContainer = Color(0xFFF8C987),
    background = Night,
    onBackground = Color(0xFFE3EAE9),
    surface = Night,
    onSurface = Color(0xFFE3EAE9),
    surfaceVariant = Color(0xFF213230),
    onSurfaceVariant = Color(0xFFA9B8B6),
    surfaceContainerLowest = Color(0xFF0A1211),
    surfaceContainerLow = NightSheet,
    surfaceContainer = NightSheet,
    surfaceContainerHigh = Color(0xFF1C2A29),
    surfaceContainerHighest = Color(0xFF243332),
    surfaceTint = Color.Transparent,
    outline = Color(0xFF5B6B69),
    outlineVariant = Color(0xFF2A3937),
    error = Color(0xFFF2A49C),
    onError = Color(0xFF5E1610),
)

// --- Tipografía: Figtree (variable, OFL) incluida en res/font ---
@OptIn(ExperimentalTextApi::class)
private fun figtree(w: Int) = Font(
    R.font.figtree,
    weight = FontWeight(w),
    variationSettings = FontVariation.Settings(FontVariation.weight(w)),
)

val Figtree = FontFamily(figtree(400), figtree(500), figtree(600), figtree(700), figtree(800))

private fun style(size: Int, line: Int, w: FontWeight, tracking: Double = 0.0) = TextStyle(
    fontFamily = Figtree, fontSize = size.sp, lineHeight = line.sp, fontWeight = w, letterSpacing = tracking.sp,
)

val AppTypography = Typography(
    displaySmall = style(32, 36, FontWeight.ExtraBold, -0.3),
    headlineLarge = style(30, 34, FontWeight.ExtraBold, -0.3),
    headlineMedium = style(26, 30, FontWeight.ExtraBold, -0.2),
    headlineSmall = style(24, 30, FontWeight.ExtraBold, -0.2),
    titleLarge = style(22, 28, FontWeight.Bold),
    titleMedium = style(17, 24, FontWeight.Bold),
    titleSmall = style(15, 20, FontWeight.Bold),
    bodyLarge = style(16, 24, FontWeight.Normal),
    bodyMedium = style(15, 22, FontWeight.Normal),
    bodySmall = style(13, 18, FontWeight.Medium),
    labelLarge = style(16, 20, FontWeight.Bold),
    labelMedium = style(13, 18, FontWeight.SemiBold),
    labelSmall = style(12, 16, FontWeight.SemiBold),
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun SmartPdfTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    CompositionLocalProvider(LocalFieldColors provides if (dark) DarkFields else LightFields) {
        MaterialTheme(
            colorScheme = if (dark) Dark else Light,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
