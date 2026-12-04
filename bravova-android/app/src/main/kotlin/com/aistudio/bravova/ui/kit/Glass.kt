package com.aistudio.bravova.ui.kit

import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.max
import kotlin.math.round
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

/** Fondo de la pantalla actual (blanco o gris de lista): las barras se tiñen con él y no dejan franjas */
val LocalScreenBackground = compositionLocalOf<Color?> { null }

/**
 * Superficie desenfocada con la forma dada (barras: rectángulo; flotantes: cápsula).
 * [floating]: botones y menús que flotan sobre el contenido. Como el vidrio de iOS, se ven aunque
 * detrás no haya nada (casi blancos, con filo y sombra suave), no solo cuando desenfocan algo.
 * [blur]: falso en las cápsulas que van dentro del contenido (detrás no pasa nada que desenfocar),
 * para no gastar pasadas de desenfoque de más.
 */
fun Modifier.glass(shape: Shape = CircleShape, state: HazeState? = null, tint: Color? = null, floating: Boolean = false, blur: Boolean = true): Modifier = composed {
    val palette = LocalPalette.current
    val haze = (state ?: LocalHaze.current)?.takeIf { blur }
    val base = if (floating) palette.background else LocalScreenBackground.current ?: palette.background
    val wash = tint?.copy(alpha = 0.12f)
    // Menos tinte y más radio: lo de detrás se nota borroso, como el vidrio de iOS 26
    val style = HazeBlurStyle {
        blurRadius(32.dp)
        noiseFactor(0.06f)
        backgroundColor(base)
        colorEffects(listOfNotNull(HazeColorEffect.tint(base.copy(alpha = if (palette.dark) 0.5f else 0.44f)), wash?.let(HazeColorEffect::tint)))
        fallbackColorEffect(HazeColorEffect.tint(base.copy(alpha = 0.94f)))
    }
    val rim = if (floating) Rim.floating(palette.dark) else Rim.bar(palette.dark)
    this
        .then(if (floating) Modifier.shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = 0.05f), spotColor = Color.Black.copy(alpha = 0.12f)) else Modifier)
        .clip(shape)
        .then(if (haze != null) Modifier.hazeBlur(HazeInput.Backdrop(haze), style) else Modifier.background(base.copy(alpha = 0.96f)))
        .then(if (floating && palette.dark) Modifier.background(palette.fill.copy(alpha = 0.45f)) else Modifier)
        .rim(shape, rim)
}

/** Filo del vidrio: una línea fina por fuera y, en los flotantes, un brillo por dentro arriba (como iOS) */
private class Rim(val outer: Brush, val highlight: Brush?) {
    companion object {
        fun floating(dark: Boolean) = Rim(
            outer = Brush.verticalGradient(
                0f to (if (dark) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.08f)),
                1f to (if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.15f)),
            ),
            highlight = Brush.verticalGradient(
                0f to Color.White.copy(alpha = if (dark) 0.20f else 0.95f),
                0.45f to Color.White.copy(alpha = 0f),
                1f to Color.White.copy(alpha = if (dark) 0.05f else 0.4f),
            ),
        )

        fun bar(dark: Boolean) = Rim(
            outer = Brush.verticalGradient(
                0f to Color.White.copy(alpha = if (dark) 0.18f else 0.55f),
                1f to Color.White.copy(alpha = if (dark) 0.04f else 0.12f),
            ),
            highlight = null,
        )
    }
}

/*
 * Las líneas van en píxeles enteros del teléfono: así quedan nítidas en cualquier pantalla (0.75 dp
 * eran 2.5 píxeles, que se veían borrosos). La de fuera se dibuja centrada en el borde y el recorte
 * de la forma deja solo su mitad de dentro.
 */
private fun Modifier.rim(shape: Shape, rim: Rim): Modifier = drawWithContent {
    drawContent()
    val line = max(1f, round(density * 0.6f))
    drawOutline(shape.createOutline(size, layoutDirection, this), rim.outer, style = Stroke(line * 2))
    val highlight = rim.highlight ?: return@drawWithContent
    val inset = line * 1.5f
    translate(inset, inset) {
        drawOutline(shape.createOutline(Size(size.width - inset * 2, size.height - inset * 2), layoutDirection, this), highlight, style = Stroke(line))
    }
}

/**
 * Borde de desplazamiento de iOS 26 (scroll edge effect): arriba de la pantalla, lo que pasa por
 * debajo de la barra se desenfoca de a poco, fuerte arriba y nada abajo, sin franja ni línea.
 * Los botones flotan encima en sus propias cápsulas.
 */
fun Modifier.scrollEdge(state: HazeState? = null, tint: Color? = null): Modifier = composed {
    val palette = LocalPalette.current
    val haze = state ?: LocalHaze.current
    val base = tint ?: LocalScreenBackground.current ?: palette.background
    val style = HazeBlurStyle {
        blurRadius(24.dp)
        backgroundColor(base)
        colorEffects(listOf(HazeColorEffect.tint(base.copy(alpha = if (palette.dark) 0.5f else 0.42f))))
        fallbackColorEffect(HazeColorEffect.tint(base.copy(alpha = 0.9f)))
        progressive(HazeProgressive.verticalGradient(startIntensity = 1f, endIntensity = 0f))
    }
    if (haze != null) hazeBlur(HazeInput.Backdrop(haze), style) else this
}

/** Cápsula desenfocada (controles flotantes) */
fun Modifier.glassCapsule(state: HazeState? = null): Modifier = glass(RoundedCornerShape(50), state, floating = true)
