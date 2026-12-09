package com.aistudio.bravova.domain

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Cómo se vende un producto: por unidad o por peso. Los frescos con precio por libra
 * (víveres y vegetales, carnes, pescados, embutidos y quesos de mostrador) se piden de ½ en
 * ½ lb, como en el mostrador. BravDev puede cambiarlo producto por producto.
 *
 * Las cantidades se guardan en su unidad natural (unidades o libras).
 */
enum class SaleUnit {
    PIECE, POUND;

    /** Cuánto suma o quita cada toque de + y − */
    val step: Double get() = if (this == POUND) 0.5 else 1.0

    /** Tope por producto en un carrito */
    val maximum: Double get() = if (this == POUND) 20.0 else 99.0

    /** Lleva una cantidad al paso más cercano hacia arriba y dentro del tope (0 = fuera) */
    fun normalized(amount: Double): Double {
        if (amount <= 0) return 0.0
        return min(ceil(amount / step) * step, maximum)
    }

    /** "3" por unidad; "½ lb", "1 lb" o "2½ lb" por peso */
    fun format(amount: Double): String = if (this == POUND) "${number(amount)} lb" else number(amount)

    /** Solo la cifra ("3", "1½"), para donde ya se ve la unidad */
    fun number(amount: Double): String = if (this == POUND) halves(amount) else amount.roundToInt().toString()

    /** Lo que cuenta la línea como artículos: sus unidades, o 1 si se pesa */
    fun itemCount(amount: Double): Int = when (this) {
        PIECE -> amount.roundToInt()
        POUND -> if (amount > 0) 1 else 0
    }

    companion object {
        /** Importe de una línea en pesos enteros (½ lb de RD$65 son RD$33) */
        fun total(price: Int, amount: Double): Int = (price * amount).roundToInt()

        /** 0.5 → "½", 2 → "2", 2.5 → "2½" */
        private fun halves(amount: Double): String {
            val whole = floor(amount).toInt()
            val half = amount - whole >= 0.5
            return when {
                whole == 0 && half -> "½"
                half -> "$whole½"
                else -> "$whole"
            }
        }
    }
}

/** Pasillos donde lo que tiene precio por libra se despacha al peso */
val weighedAisles = setOf(
    "Frutas y vegetales", "Carne res y cerdo", "Pescadería y mariscos", "Embutidos", "Lácteos y huevos",
)

private val perPound = Regex("^(1 )?lb$", RegexOption.IGNORE_CASE)

/** El precio es por libra ("1 Lb" o "Lb"); "1.5 Lb" o "5 Lb" son paquetes cerrados */
val Product.isPricedPerPound: Boolean get() = perPound.matches(unit)

/** Por peso según su pasillo, antes de lo que diga BravDev */
val Product.weighedByDefault: Boolean get() = isPricedPerPound && category in weighedAisles

/** Solo se puede pesar lo que tiene precio por libra; BravDev decide entre esos */
val Product.saleUnit: SaleUnit
    get() = if (isPricedPerPound && (byWeight ?: weighedByDefault)) SaleUnit.POUND else SaleUnit.PIECE

/** Lo que se ve debajo del nombre: "Por libra" en lo que se pesa, la presentación en lo demás */
val Product.unitText: String get() = if (saleUnit == SaleUnit.POUND) "Por libra" else unit
