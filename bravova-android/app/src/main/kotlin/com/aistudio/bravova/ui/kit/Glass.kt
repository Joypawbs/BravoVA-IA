package com.aistudio.bravova.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur

/*
 * Desenfoque en lugar del Liquid Glass de iOS. Va solo donde iOS pone vidrio sobre el contenido
 * (barras, cápsulas flotantes, el composer de Brav IA): lo de detrás se ve borroso y teñido con el
 * fondo de la app. El logo nunca lleva vidrio. En Android 11 o anterior no hay desenfoque en
 * tiempo real: la misma superficie queda translúcida.
 */

/** Lo que se ve detrás de las superficies desenfocadas de la pantalla actual */
val LocalHaze = compositionLocalOf<HazeState?> { null }

/**
 * Superficie desenfocada con la forma dada (barras: rectángulo; flotantes: cápsula).
 * [floating]: botones y menús que flotan sobre el contenido. Como el vidrio de iOS, se ven aunque
 * detrás no haya nada (un gris muy suave y una sombra corta), no solo cuando desenfocan algo.
 */
fun Modifier.glass(shape: Shape = CircleShape, state: HazeState? = null, tint: Color? = null, floating: Boolean = false): Modifier = composed {
    val palette = LocalPalette.current
    val haze = state ?: LocalHaze.current
    val base = palette.background
    val wash = tint?.copy(alpha = 0.12f)
    val style = HazeBlurStyle {
        blurRadius(24.dp)
        noiseFactor(0.08f)
        backgroundColor(base)
        colorEffects(listOfNotNull(HazeColorEffect.tint(base.copy(alpha = if (palette.dark) 0.58f else 0.62f)), wash?.let(HazeColorEffect::tint)))
        fallbackColorEffect(HazeColorEffect.tint(base.copy(alpha = 0.94f)))
    }
    // Flotante (como el vidrio de iOS 26 sobre fondo claro): casi blanco, con un filo gris fino
    // y una sombra muy suave. Las barras llevan un filo claro de luz.
    val edge = if (floating) Brush.verticalGradient(
        0f to (if (palette.dark) Color.White.copy(alpha = 0.20f) else Color.Black.copy(alpha = 0.07f)),
        1f to (if (palette.dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.11f)),
    ) else Brush.verticalGradient(
        0f to Color.White.copy(alpha = if (palette.dark) 0.18f else 0.55f),
        1f to Color.White.copy(alpha = if (palette.dark) 0.04f else 0.12f),
    )
    this
        .then(if (floating) Modifier.shadow(8.dp, shape, ambientColor = Color.Black.copy(alpha = 0.06f), spotColor = Color.Black.copy(alpha = 0.10f)) else Modifier)
        .clip(shape)
        .then(if (haze != null) Modifier.hazeBlur(HazeInput.Backdrop(haze), style) else Modifier.background(base.copy(alpha = 0.94f)))
        .then(if (floating && palette.dark) Modifier.background(palette.fill.copy(alpha = 0.45f)) else Modifier)
        .border(0.75.dp, edge, shape)
}

/**
 * Borde de desplazamiento de iOS 26 (scroll edge effect): arriba de la pantalla, lo que pasa por
 * debajo de la barra se desenfoca de a poco, fuerte arriba y nada abajo, sin franja ni línea.
 * Los botones flotan encima en sus propias cápsulas.
 */
fun Modifier.scrollEdge(state: HazeState? = null, tint: Color? = null): Modifier = composed {
    val palette = LocalPalette.current
    val haze = state ?: LocalHaze.current
    val base = tint ?: palette.background
    val style = HazeBlurStyle {
        blurRadius(18.dp)
        backgroundColor(base)
        colorEffects(listOf(HazeColorEffect.tint(base.copy(alpha = if (palette.dark) 0.55f else 0.5f))))
        fallbackColorEffect(HazeColorEffect.tint(base.copy(alpha = 0.9f)))
        progressive(HazeProgressive.verticalGradient(startIntensity = 1f, endIntensity = 0f))
    }
    if (haze != null) hazeBlur(HazeInput.Backdrop(haze), style) else this
}

/** Cápsula desenfocada (controles flotantes) */
fun Modifier.glassCapsule(state: HazeState? = null): Modifier = glass(RoundedCornerShape(50), state, floating = true)
