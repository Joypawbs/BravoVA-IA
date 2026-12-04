package com.aistudio.bravova.dev.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import kotlin.math.max
import kotlin.math.round

/** Lo que pasa por detrás de la barra de pestañas y de los botones flotantes */
val LocalHaze = compositionLocalOf<HazeState?> { null }

/**
 * Vidrio de iOS 26 con desenfoque (Haze), el mismo de BravoVa: casi blanco, con un filo fino, un
 * brillo arriba y sombra suave. Va solo en lo que flota (barra de pestañas y botones de las barras).
 * [blur]: solo la barra de pestañas (lo de detrás pasa por debajo). En Android 11 o anterior no hay desenfoque en tiempo real: queda translúcido.
 */
fun Modifier.glass(shape: Shape = CircleShape, blur: Boolean = false): Modifier = composed {
    val palette = LocalDevPalette.current
    val dark = palette.cell != Color.White
    val base = if (dark) palette.cell else Color.White
    // Solo la barra de pestañas desenfoca: los botones van dentro de lo que ella desenfoca
    val haze = LocalHaze.current?.takeIf { blur }
    val style = HazeBlurStyle {
        blurRadius(32.dp)
        noiseFactor(0.06f)
        backgroundColor(base)
        colorEffects(listOf(HazeColorEffect.tint(base.copy(alpha = if (dark) 0.55f else 0.6f))))
        fallbackColorEffect(HazeColorEffect.tint(base.copy(alpha = 0.94f)))
    }
    val outer = Brush.verticalGradient(
        0f to (if (dark) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.08f)),
        1f to (if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.15f)),
    )
    val highlight = Brush.verticalGradient(
        0f to Color.White.copy(alpha = if (dark) 0.2f else 0.95f),
        0.45f to Color.White.copy(alpha = 0f),
        1f to Color.White.copy(alpha = if (dark) 0.05f else 0.4f),
    )
    this
        .shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = 0.05f), spotColor = Color.Black.copy(alpha = 0.12f))
        .clip(shape)
        .then(haze?.let { Modifier.hazeBlur(HazeInput.Backdrop(it), style) } ?: Modifier.background(base.copy(alpha = 0.96f)))
        .drawWithContent {
            drawContent()
            // Líneas en píxeles enteros: nítidas en cualquier pantalla
            val line = max(1f, round(density * 0.6f))
            drawOutline(shape.createOutline(size, layoutDirection, this), outer, style = Stroke(line * 2))
            val inset = line * 1.5f
            translate(inset, inset) {
                drawOutline(shape.createOutline(Size(size.width - inset * 2, size.height - inset * 2), layoutDirection, this), highlight, style = Stroke(line))
            }
        }
}
