package com.aistudio.bravova.ui.kit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/*
 * Las medidas de la app salen del iPhone (402 puntos de ancho). Muchos Android son más anchos en
 * dp (un Pixel 7 Pro mide unos 430), y ahí todo se veía más chico que en el iPhone. Esto agranda
 * la app para que ocupe la pantalla en la misma proporción que en iOS.
 *
 * Solo agranda, y con tope: en teléfonos angostos (360 dp) queda igual, para no achicar textos ni
 * botones; en tabletas y plegables abiertos no se toca. El tamaño de letra que elija la persona en
 * el sistema se respeta.
 */

/** Ancho del iPhone de referencia, en puntos */
private const val IPHONE_WIDTH = 402f

/** Más allá de esto es una tableta o un plegable abierto: medidas normales */
private const val PHONE_MAX_WIDTH = 520

/** Cuánto se agranda como mucho */
private const val MAX_SCALE = 1.15f

@Composable
fun IphoneProportions(content: @Composable () -> Unit) {
    val system = LocalDensity.current
    val configuration = LocalConfiguration.current
    // El lado corto: girar el teléfono no cambia el tamaño de las cosas
    val shortSide = minOf(configuration.screenWidthDp, configuration.screenHeightDp)
    val scale = if (shortSide > PHONE_MAX_WIDTH) 1f else (shortSide / IPHONE_WIDTH).coerceIn(1f, MAX_SCALE)
    CompositionLocalProvider(LocalDensity provides Density(system.density * scale, system.fontScale), content = content)
}
