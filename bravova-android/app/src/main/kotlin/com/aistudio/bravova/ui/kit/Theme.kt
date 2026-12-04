package com.aistudio.bravova.ui.kit

import androidx.compose.ui.platform.LocalDensity
import com.aistudio.bravova.adapters.HapticEvent
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.aistudio.bravova.R
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow

/*
 * Identidad visual de BravoVa en un solo lugar: movimiento, esquinas, espacios, colores neutros,
 * tipografía y superficies. Los colores de marca siguen en Brand (no se cambian).
 */

/** Movimiento: los mismos tres muelles de iOS, pasados a Compose (rigidez = (2π / duración)²). */
object Motion {
    private fun swiftUI(duration: Double, bounce: Double): Float = (1 - bounce).toFloat()
    private fun stiffness(duration: Double): Float = (2 * PI / duration).pow(2).toFloat()

    /** Cantidades, carrito, botones: responde al instante y se asienta sin rebote */
    fun <T> snappy(): FiniteAnimationSpec<T> = spring(dampingRatio = swiftUI(0.28, 0.19), stiffness = stiffness(0.28))
    /** Aparecer, cambiar de tienda, navegar: fluido y sin prisa */
    fun <T> smooth(): FiniteAnimationSpec<T> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = stiffness(0.42))
    /** Logros (pedido hecho, "Agregar todo"): con un rebote alegre */
    fun <T> bouncy(): FiniteAnimationSpec<T> = spring(dampingRatio = swiftUI(0.5, 0.42), stiffness = stiffness(0.5))
    /** Fundidos cortos de texto e íconos */
    fun <T> fade(): FiniteAnimationSpec<T> = tween(200)
}

/** Esquinas: 3 radios para toda la app */
object Radius {
    val small = 14.dp
    val card = 20.dp
    val panel = 26.dp
}

/** Espacios en múltiplos de 4 */
object Space {
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 20.dp
}

/**
 * Neutros al estilo de la app de iOS. El modo oscuro no es negro puro: es el nivel "elevado" de iOS
 * (fondo #1C1C1E y tarjetas #2C2C2E), así se mantiene el contraste entre capas.
 */
@Immutable
data class Palette(
    val background: Color,
    val secondaryBackground: Color,
    val groupedBackground: Color,
    val cell: Color,
    val label: Color,
    val secondaryLabel: Color,
    val tertiaryLabel: Color,
    val separator: Color,
    val fill: Color,
    val dark: Boolean,
)

private val LightPalette = Palette(
    background = Color.White, secondaryBackground = Color(0xFFF2F2F7), groupedBackground = Color(0xFFF2F2F7),
    cell = Color.White, label = Color(0xFF000000), secondaryLabel = Color(0x993C3C43),
    tertiaryLabel = Color(0x4D3C3C43), separator = Color(0x4A3C3C43), fill = Color(0x14747480), dark = false,
)

private val DarkPalette = Palette(
    background = Color(0xFF1C1C1E), secondaryBackground = Color(0xFF2C2C2E), groupedBackground = Color(0xFF1C1C1E),
    cell = Color(0xFF2C2C2E), label = Color.White, secondaryLabel = Color(0x99EBEBF5),
    tertiaryLabel = Color(0x4DEBEBF5), separator = Color(0x99545458), fill = Color(0x2E767680), dark = true,
)

val LocalPalette = staticCompositionLocalOf { LightPalette }

/**
 * Inter, la fuente libre más cercana a SF Pro (que Apple no permite fuera de sus equipos). Es una
 * fuente variable: un solo archivo con todos los grosores y el eje óptico "opsz", que, igual que
 * SF Text / SF Display, afina las letras chicas y cierra las grandes según el tamaño.
 */
object Inter {
    private val weights = listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold)
    private val families = HashMap<Int, FontFamily>()

    /** Familia con el tamaño óptico de [size] (Inter lo admite de 14 a 32). */
    fun family(size: Float): FontFamily = families.getOrPut(size.coerceIn(14f, 32f).toInt()) {
        val opsz = size.coerceIn(14f, 32f)
        FontFamily(weights.map { w ->
            Font(R.font.inter, w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight), FontVariation.Setting("opsz", opsz)))
        })
    }

    /** Espaciado dinámico que recomienda Inter para parecerse al de SF: más abierto chico, más cerrado grande. */
    fun tracking(size: Float) = (-0.0223f + 0.185f * exp(-0.1745f * size)).em

    fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
        fontFamily = family(size.toFloat()), fontSize = size.sp, lineHeight = line.sp,
        fontWeight = weight, letterSpacing = tracking(size.toFloat()),
    )
}

/** Tipografía con la escala de iOS (Dynamic Type "Grande") */
object Type {
    val largeTitle = Inter.style(34, 41, FontWeight.Bold)
    val title = Inter.style(28, 34, FontWeight.Bold)
    val title2 = Inter.style(22, 28, FontWeight.Bold)
    val title3 = Inter.style(20, 25)
    val headline = Inter.style(17, 22, FontWeight.SemiBold)
    val body = Inter.style(17, 22)
    val callout = Inter.style(16, 21)
    val subheadline = Inter.style(15, 20)
    val footnote = Inter.style(13, 18)
    val caption = Inter.style(12, 16)
}

/** Los textos sin estilo propio (Material) también van en Inter, con el tamaño óptico de cada uno. */
private val InterTypography = Typography().run {
    fun TextStyle.inter() = copy(fontFamily = Inter.family(fontSize.value), letterSpacing = Inter.tracking(fontSize.value))
    copy(
        displayLarge = displayLarge.inter(), displayMedium = displayMedium.inter(), displaySmall = displaySmall.inter(),
        headlineLarge = headlineLarge.inter(), headlineMedium = headlineMedium.inter(), headlineSmall = headlineSmall.inter(),
        titleLarge = titleLarge.inter(), titleMedium = titleMedium.inter(), titleSmall = titleSmall.inter(),
        bodyLarge = Type.body, bodyMedium = bodyMedium.inter(), bodySmall = bodySmall.inter(),
        labelLarge = labelLarge.inter(), labelMedium = labelMedium.inter(), labelSmall = labelSmall.inter(),
    )
}

/** Tema de la app: el color de la tienda manda en los controles; los neutros, en lo demás. */
@Composable
fun BravoTheme(accent: Color, appearance: String, content: @Composable () -> Unit) {
    val dark = when (appearance) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val palette = if (dark) DarkPalette else LightPalette
    val scheme = if (dark) {
        darkColorScheme(
            primary = accent, onPrimary = Color.White, background = palette.background, surface = palette.background,
            onBackground = palette.label, onSurface = palette.label, surfaceVariant = palette.secondaryBackground,
            onSurfaceVariant = palette.secondaryLabel, outline = palette.separator, secondaryContainer = accent.copy(alpha = 0.22f),
            surfaceContainerLow = palette.cell, surfaceContainer = palette.cell, surfaceContainerHigh = palette.cell,
        )
    } else {
        lightColorScheme(
            primary = accent, onPrimary = Color.White, background = palette.background, surface = palette.background,
            onBackground = palette.label, onSurface = palette.label, surfaceVariant = palette.secondaryBackground,
            onSurfaceVariant = palette.secondaryLabel, outline = palette.separator, secondaryContainer = accent.copy(alpha = 0.14f),
            surfaceContainerLow = palette.cell, surfaceContainer = palette.cell, surfaceContainerHigh = palette.cell,
        )
    }
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = scheme, typography = InterTypography, content = content)
    }
}

/**
 * Superficie de tarjeta de la marca: gris elevado, esquina redondeada y un filo de luz arriba que
 * le da relieve en claro y en oscuro.
 */
fun Modifier.surface(radius: Dp = Radius.card, tint: Color? = null): Modifier = composed {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(radius)
    this
        .background(palette.secondaryBackground, shape)
        .then(if (tint != null) Modifier.background(tint.copy(alpha = 0.08f), shape) else Modifier)
        .border(
            with(LocalDensity.current) { 2.toDp() },
            Brush.verticalGradient(0f to Color.White.copy(alpha = if (palette.dark) 0.14f else 0.35f), 0.5f to Color.Transparent),
            shape,
        )
}

/** Botón que se hunde un poco al tocarlo (tarjetas, filas y banners): 97 % y vuelve con el muelle rápido */
fun Modifier.pressable(
    enabled: Boolean = true,
    label: String? = null,
    /** Mantener presionado (vista rápida del producto) */
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val haptic = LocalHaptic.current
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, Motion.snappy(), label = "pressable")
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = if (pressed) 0.9f else 1f
        }
        .combinedClickable(
            interactionSource = source, indication = null, enabled = enabled, onClickLabel = label,
            role = Role.Button, onLongClickLabel = if (onLongClick != null) "Vista rápida" else null,
            // La vibración de mantener presionado la da la app (respeta "Vibraciones"), no el sistema
            hapticFeedbackEnabled = false,
            onLongClick = onLongClick?.let { long -> { haptic(HapticEvent.LONG_PRESS); long() } }, onClick = onClick,
        )
}
