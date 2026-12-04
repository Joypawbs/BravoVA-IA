package com.aistudio.bravova.ui.kit

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.aistudio.bravova.R
import com.aistudio.bravova.domain.StoreMode

/** Color de la tienda (botones, acentos, barras) */
val StoreMode.accent: Color get() = if (this == StoreMode.BRAVO) Brand.bravoRed else Brand.arcaTeal

/** Logo de la tienda y su tamaño en la barra (el de la 3.1: Bravo 118×31, El Arca 80×34) */
@get:DrawableRes
val StoreMode.logo: Int get() = if (this == StoreMode.BRAVO) R.drawable.logo_bravo else R.drawable.logo_arca
val StoreMode.logoSize: DpSize get() = if (this == StoreMode.BRAVO) DpSize(118.dp, 31.dp) else DpSize(80.dp, 34.dp)

/** "#E1251B" o "E1251B" (colores de producto del catálogo) */
fun colorFromHex(hex: String): Color? {
    val s = hex.trim().removePrefix("#")
    if (s.length != 6) return null
    return s.toLongOrNull(16)?.let { Color(0xFF000000 or it) }
}
