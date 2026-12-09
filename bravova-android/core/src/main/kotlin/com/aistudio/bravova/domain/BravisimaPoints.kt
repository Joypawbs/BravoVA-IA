package com.aistudio.bravova.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Puntos del Bravísimo Club dentro de BravoVa, con las reglas que la app ya muestra:
 * - 1 punto por cada RD$100 de los pedidos de Bravo (lo que se paga, sin lo canjeado).
 * - Cada punto vale RD$1 y se canjea desde 100 puntos, sin pasar del subtotal del pedido.
 * - Los puntos de cada año vencen el 31 de marzo del año siguiente.
 * Al canjear se gastan primero los más viejos (los que vencen antes).
 *
 * No hay un saldo guardado aparte: todo sale de los pedidos del teléfono, así los de antes ya tienen
 * historial. Es una estimación; el saldo oficial lo da Bravo en caja o en sus canales.
 */
object BravisimaPoints {
    const val MINIMUM_TO_REDEEM = 100

    enum class Kind { EARNED, USED, EXPIRED }

    /** [points] con signo: positivo si se ganó, negativo si se usó o venció */
    data class Movement(val kind: Kind, val points: Int, val date: Long, val orderId: String? = null)

    data class Expiring(val points: Int, val date: Long)

    /** [movements] del más reciente al más viejo; [nextExpiry]: los próximos que vencen */
    data class Ledger(val balance: Int, val movements: List<Movement>, val nextExpiry: Expiring?)

    /** Puntos que da una compra: lo pagado (subtotal menos lo canjeado) entre 100 */
    fun earned(subtotal: Int, used: Int): Int = (subtotal - used).coerceAtLeast(0) / 100

    /** Cuánto se puede descontar en un pedido: nada por debajo de 100 puntos, y nunca más del subtotal */
    fun redeemable(balance: Int, subtotal: Int): Int =
        if (balance >= MINIMUM_TO_REDEEM) minOf(balance, subtotal).coerceAtLeast(0) else 0

    /** Los puntos de [year] dejan de valer al empezar el 1 de abril de [year] + 1 */
    fun expiresAt(year: Int, zone: ZoneId): Long =
        LocalDate.of(year + 1, 4, 1).atStartOfDay(zone).toInstant().toEpochMilli()

    fun ledger(orders: List<Order>, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Ledger {
        val movements = mutableListOf<Movement>()
        // Año en que se ganaron → puntos que quedan de ese año
        val buckets = sortedMapOf<Int, Int>()

        fun expireUntil(time: Long) {
            buckets.filterKeys { expiresAt(it, zone) <= time }.forEach { (year, left) ->
                movements += Movement(Kind.EXPIRED, -left, expiresAt(year, zone) - 1)
                buckets.remove(year)
            }
        }

        fun spend(points: Int) {
            var left = points
            for (year in buckets.keys.toList()) {
                val take = minOf(left, buckets.getValue(year))
                buckets[year] = buckets.getValue(year) - take
                left -= take
                if (buckets.getValue(year) == 0) buckets.remove(year)
                if (left == 0) break
            }
        }

        orders.filter { it.store == StoreMode.BRAVO.raw }.sortedBy { it.date }.forEach { order ->
            expireUntil(order.date)
            val used = order.pointsUsed ?: 0
            if (used > 0) {
                spend(used)
                movements += Movement(Kind.USED, -used, order.date, order.id)
            }
            val earned = order.earnedPoints
            if (earned > 0) {
                val year = Instant.ofEpochMilli(order.date).atZone(zone).year
                buckets[year] = (buckets[year] ?: 0) + earned
                movements += Movement(Kind.EARNED, earned, order.date, order.id)
            }
        }
        expireUntil(now)

        val next = buckets.entries.firstOrNull()?.let { (year, left) -> Expiring(left, expiresAt(year, zone) - 1) }
        return Ledger(buckets.values.sum(), movements.sortedByDescending { it.date }, next)
    }
}
