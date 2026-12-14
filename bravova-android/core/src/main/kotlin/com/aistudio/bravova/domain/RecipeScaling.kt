package com.aistudio.bravova.domain

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Ajusta una receta verificada a otro número de personas. Solo cambia el número con que empieza
 * cada cantidad ("1½ tazas", "2 lb", "4 dientes"); lo que no empieza con número ("Al gusto") queda
 * igual. No inventa cantidades: multiplica las de la receta y redondea a algo medible en una cocina.
 */
object RecipeScaling {
    private val fractions = listOf('¼' to 0.25, '½' to 0.5, '¾' to 0.75)

    /** Unidades que cambian de singular a plural ("1 taza" → "2 tazas") */
    private val countable = setOf(
        "cucharada", "cucharadita", "taza", "diente", "ramita", "rama", "mediana", "sobre",
        "lata", "astilla", "lonja", "hoja", "atado", "grano", "paquete", "litro",
    )

    /** Lo que se cuenta entero: no hay ½ diente, ½ lata ni ½ limón (sin unidad = piezas) */
    private val whole = setOf(
        "", "diente", "ramita", "rama", "mediana", "sobre", "lata", "astilla", "lonja", "hoja", "atado", "grano",
    )
    private val parenthesis = Regex("\\([^)]*\\)")

    fun scale(amount: String, factor: Double): String {
        if (factor == 1.0) return amount
        val parts = amount.split(" o ")
        if (parts.size > 1 && parts.all { leadingNumber(it.trim()) != null }) {
            return parts.joinToString(" o ") { scaleSingle(it.trim(), factor) }
        }
        return scaleSingle(amount, factor)
    }

    private fun scaleSingle(amount: String, factor: Double): String {
        val (value, rest) = leadingNumber(amount) ?: return amount
        // Dos cantidades juntas no separadas por " o ": mejor no tocarlas que ajustar solo una
        if (parenthesis.replace(rest, "").any { it.isDigit() }) return amount
        val words = rest.split(' ', limit = 2).filter { it.isNotEmpty() }
        val unit = words.firstOrNull()?.let(::singular) ?: ""
        val isCountable = unit in countable
        val unitKey = if (isCountable) unit else if (words.isEmpty()) "" else "medida"
        val raw = value * factor
        // Entero solo si la receta ya lo daba entero ("½ atado" se sigue midiendo en cuartos)
        val countsWhole = unitKey in whole && value == Math.round(value).toDouble()
        val scaled = if (countsWhole) max(1.0, Math.round(raw).toDouble()) else max(0.25, (raw * 4).roundToLong() / 4.0)
        if (!isCountable) return format(scaled) + if (rest.isEmpty()) "" else " $rest"
        val word = if (scaled > 1) unit + "s" else unit
        return (listOf(format(scaled), word) + words.drop(1)).joinToString(" ")
    }

    /** "1½ tazas" → (1.5, "tazas"); "Al gusto" → null */
    fun leadingNumber(s: String): Pair<Double, String>? {
        var idx = 0
        val digits = StringBuilder()
        while (idx < s.length && ((s[idx].isDigit() && fractions.none { it.first == s[idx] }) || s[idx] == '.')) {
            digits.append(s[idx]); idx++
        }
        var value = digits.toString().toDoubleOrNull() ?: 0.0
        val fraction = s.getOrNull(idx)?.let { c -> fractions.firstOrNull { it.first == c } }
        if (fraction != null) {
            value += fraction.second; idx++
        } else if (digits.isEmpty()) {
            return null
        }
        if (value <= 0) return null
        return value to s.substring(idx).trim()
    }

    /** 2.5 → "2½", 0.25 → "¼", 3 → "3" */
    fun format(v: Double): String {
        val int = v.toInt()
        val frac = v - int
        val char = fractions.firstOrNull { abs(it.second - frac) < 0.01 }?.first?.toString() ?: ""
        return if (int == 0 && char.isNotEmpty()) char else "$int$char"
    }

    private fun singular(w: String): String {
        val lower = w.lowercase()
        if (lower in countable) return lower
        if (lower.endsWith("s") && lower.dropLast(1) in countable) return lower.dropLast(1)
        return lower
    }
}

/** La misma receta para `people` personas (cantidades ajustadas y la cantidad original guardada) */
fun Recipe.scaled(people: Int): Recipe {
    if (people <= 0 || people == servings) return this
    val factor = people.toDouble() / servings
    return copy(
        servings = people,
        ingredients = ingredients.map { it.copy(amount = RecipeScaling.scale(it.amount, factor)) },
        originalServings = originalServings ?: servings,
    )
}
