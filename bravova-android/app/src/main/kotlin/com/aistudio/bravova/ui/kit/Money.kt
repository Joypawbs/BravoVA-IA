package com.aistudio.bravova.ui.kit

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

// Compartido con BravDev (bravdev/build.gradle.kts): no depende de nada más de la app

/** Montos en pesos dominicanos: RD$1,500 (sin centavos, como en el catálogo). */
object Money {
    private val formatter = DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US))

    fun rd(value: Int): String = "RD$" + formatter.format(value)
}
