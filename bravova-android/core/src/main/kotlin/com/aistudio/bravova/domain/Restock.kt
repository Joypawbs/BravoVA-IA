package com.aistudio.bravova.domain

import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToLong

/**
 * "Se te está acabando": a partir de los pedidos de verdad, calcula cada cuánto se compra cada
 * producto y cuándo se acabará lo último que se pidió. Todo en el teléfono, sin servidor ni IA:
 * con dos compras del mismo producto ya hay un ritmo; con una sola no se adivina.
 *
 * El ritmo se mide en días por unidad (o por libra), así que comprar el doble alarga la espera:
 * si cada paquete de arroz dura 7 días y la última vez llevaste 2, se acaba en 14.
 *
 * Mismo cálculo que `Domain/Restock.swift` de iOS (paridad a mano, ver docs/android-paridad.md).
 */
object Restock {
    /** Un producto comprado en un pedido */
    data class Purchase(val sku: String, val store: String, val at: Long, val qty: Double)

    /** Lo que se sabe de un producto que se compra con cierta regularidad */
    data class Forecast(
        val sku: String,
        val store: String,
        /** Última compra (milisegundos desde 1970) */
        val lastBought: Long,
        /** Cuándo se calcula que se acaba */
        val runsOutAt: Long,
        /** Cada cuántos días se suele comprar (redondeado, para mostrar "cada ~12 días") */
        val everyDays: Int,
        /** Lo que se suele llevar (mediana de las compras, sin normalizar a la unidad de venta) */
        val usualQty: Double,
        /** Cuántas compras distintas lo respaldan */
        val trips: Int,
    ) {
        /** Días que faltan para que se acabe (negativo: ya se acabó) */
        fun daysLeft(now: Long): Int = Math.floorDiv(runsOutAt - now, DAY_MS).toInt()
    }

    /** El aviso que se programa: cuándo y con qué productos */
    data class Reminder(val at: Long, val store: String, val skus: List<String>)

    const val DAY_MS = 86_400_000L
    /** Se sugiere desde 2 días antes de que se acabe */
    const val LEAD_DAYS = 2
    /** Compras a menos de 2 días de distancia son el mismo viaje ("se me olvidó algo") */
    private const val SAME_TRIP_DAYS = 2
    private const val MIN_DAYS = 2.0
    private const val MAX_DAYS = 120.0
    /** El aviso llega a las 10 de la mañana */
    const val REMINDER_HOUR = 10

    /** Todos los productos con ritmo conocido (dos compras o más), el que se acaba antes primero */
    fun forecasts(purchases: List<Purchase>): List<Forecast> =
        purchases.groupBy { it.sku }.mapNotNull { (_, list) -> forecast(list) }.sortedWith(compareBy({ it.runsOutAt }, { it.sku }))

    private fun forecast(list: List<Purchase>): Forecast? {
        val trips = trips(list.sortedBy { it.at })
        if (trips.size < 2) return null
        // Días que duró cada unidad entre una compra y la siguiente
        val perUnit = trips.zipWithNext { a, b -> (b.at - a.at).toDouble() / DAY_MS / a.qty }
        val daysPerUnit = median(perUnit)
        val last = trips.last()
        val lasts = (daysPerUnit * last.qty).coerceIn(MIN_DAYS, MAX_DAYS)
        val usual = median(trips.map { it.qty })
        return Forecast(
            sku = last.sku, store = last.store, lastBought = last.at,
            runsOutAt = last.at + (lasts * DAY_MS).roundToLong(),
            everyDays = (daysPerUnit * usual).coerceIn(MIN_DAYS, MAX_DAYS).roundToLong().toInt(),
            usualQty = usual, trips = trips.size,
        )
    }

    /** Junta las compras del mismo viaje: suma la cantidad y se queda con la fecha de la primera */
    private fun trips(sorted: List<Purchase>): List<Purchase> {
        val out = mutableListOf<Purchase>()
        for (p in sorted) {
            val prev = out.lastOrNull()
            if (prev != null && p.at - prev.at < SAME_TRIP_DAYS * DAY_MS) out[out.lastIndex] = prev.copy(qty = prev.qty + p.qty)
            else out += p
        }
        return out
    }

    /**
     * Lo que conviene reponer ya en una tienda: se acaba en 2 días o menos. Se deja fuera lo que
     * ya está en el carrito, lo pospuesto con "Ahora no" y lo que lleva más de un ciclo entero sin
     * comprarse (seguramente se dejó de comprar o se compra en otro lado).
     */
    fun due(
        forecasts: List<Forecast>, store: String, now: Long,
        snoozed: Map<String, Long> = emptyMap(), inCart: Set<String> = emptySet(),
    ): List<Forecast> = forecasts.filter { f ->
        f.store == store && f.sku !in inCart && (snoozed[f.sku] ?: 0) <= now &&
            f.daysLeft(now) <= LEAD_DAYS && !isStale(f, now)
    }

    private fun isStale(f: Forecast, now: Long): Boolean = now - f.runsOutAt > f.everyDays.coerceAtLeast(7) * DAY_MS

    /** Hasta cuándo se esconde un producto al tocar "Ahora no": la mitad de su ciclo (3 días mínimo) */
    fun snoozeUntil(f: Forecast, now: Long): Long = now + (f.everyDays / 2).coerceAtLeast(3) * DAY_MS

    /**
     * El próximo aviso: el primer día (a las 10 am) en que algo pasa a "se te está acabando" y
     * todavía no lo estaba. Lo que ya está para reponer se ve en Inicio, no se vuelve a avisar.
     * Junta todo lo de esa tienda que para ese día ya esté para reponer.
     */
    fun nextReminder(forecasts: List<Forecast>, now: Long, zone: ZoneId, snoozed: Map<String, Long> = emptyMap()): Reminder? {
        val upcoming = forecasts.filter { (snoozed[it.sku] ?: 0) <= now && it.daysLeft(now) > LEAD_DAYS }
        val first = upcoming.minByOrNull { it.runsOutAt } ?: return null
        // Primer instante en que daysLeft() baja a LEAD_DAYS
        val dueAt = first.runsOutAt - (LEAD_DAYS + 1) * DAY_MS + 1
        val day = Instant.ofEpochMilli(dueAt).atZone(zone).toLocalDate()
        var at = day.atTime(REMINDER_HOUR, 0).atZone(zone).toInstant().toEpochMilli()
        // Si ese día pasa a "para reponer" después de las 10, el aviso sale al día siguiente
        if (at < dueAt) at = day.plusDays(1).atTime(REMINDER_HOUR, 0).atZone(zone).toInstant().toEpochMilli()
        val skus = due(forecasts, first.store, at, snoozed).filter { it.daysLeft(now) > LEAD_DAYS }.map { it.sku }
        return Reminder(at, first.store, skus.ifEmpty { listOf(first.sku) })
    }

    /** "Se acaba mañana" · "Ya se te debió acabar": es un cálculo, no se afirma que se acabó */
    fun status(daysLeft: Int): String = when {
        daysLeft < 0 -> "Ya se te debió acabar"
        daysLeft == 0 -> "Se acaba hoy"
        daysLeft == 1 -> "Se acaba mañana"
        else -> "Se acaba en $daysLeft días"
    }

    private fun median(values: List<Double>): Double {
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }
}
