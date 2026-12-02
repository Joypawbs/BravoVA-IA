package com.aistudio.bravova.ui.kit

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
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

/** Tipografía con la escala de iOS (Dynamic Type "Grande") */
object Type {
    val largeTitle = TextStyle(fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold)
    val title = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
    val title2 = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
    val title3 = TextStyle(fontSize = 20.sp, lineHeight = 25.sp)
    val headline = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
    val body = TextStyle(fontSize = 17.sp, lineHeight = 22.sp)
    val callout = TextStyle(fontSize = 16.sp, lineHeight = 21.sp)
    val subheadline = TextStyle(fontSize = 15.sp, lineHeight = 20.sp)
    val footnote = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)
    val caption = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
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
        MaterialTheme(colorScheme = scheme, content = content)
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
            0.75.dp,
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
            onLongClick = onLongClick, onClick = onClick,
        )
}
