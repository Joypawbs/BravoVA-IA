package com.aistudio.bravova.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class BravisimaPointsTest {
    private val zone = ZoneId.of("America/Santo_Domingo")

    private fun at(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    private fun order(id: String, date: Long, subtotal: Int, used: Int? = null, store: StoreMode = StoreMode.BRAVO) = Order(
        id = id, date = date, store = store.raw, mode = FulfillmentMode.PICKUP, branch = "", address = "",
        payment = PaymentOption.CASH, lines = listOf(OrderLine(sku = "BRV-001", name = "Arroz", qty = 1.0, unitPrice = subtotal)),
        pointsUsed = used,
    )

    @Test fun countsOnlyBravoOrders() {
        val ledger = BravisimaPoints.ledger(
            listOf(order("BV-1", at(2026, 5, 1), 2550), order("BV-2", at(2026, 5, 2), 9000, store = StoreMode.ARCA)),
            now = at(2026, 6, 1), zone = zone,
        )
        assertEquals(25, ledger.balance)
        assertEquals(1, ledger.movements.size)
    }

    @Test fun redeemsFromOneHundredAndNeverMoreThanTheSubtotal() {
        assertEquals(0, BravisimaPoints.redeemable(99, 5000))
        assertEquals(100, BravisimaPoints.redeemable(100, 5000))
        assertEquals(800, BravisimaPoints.redeemable(1200, 800))
    }

    @Test fun usedPointsLowerTheBalanceAndEarnOnlyOnWhatIsPaid() {
        val ledger = BravisimaPoints.ledger(
            listOf(order("BV-1", at(2026, 5, 1), 15_000), order("BV-2", at(2026, 6, 1), 1_000, used = 150)),
            now = at(2026, 7, 1), zone = zone,
        )
        // 150 ganados, 150 usados, y el segundo pedido paga 850: 8 puntos
        assertEquals(8, ledger.balance)
        assertEquals(setOf(150, -150, 8), ledger.movements.map { it.points }.toSet())
        assertEquals(ledger.balance, ledger.movements.sumOf { it.points })
        assertEquals(BravisimaPoints.Kind.USED, ledger.movements.first { it.orderId == "BV-2" && it.points < 0 }.kind)
    }

    @Test fun pointsExpireOnMarch31OfTheNextYearOldestFirst() {
        val orders = listOf(order("BV-1", at(2025, 6, 1), 20_000), order("BV-2", at(2026, 2, 1), 5_000))
        val before = BravisimaPoints.ledger(orders, now = at(2026, 3, 31), zone = zone)
        assertEquals(250, before.balance)
        assertEquals(200, before.nextExpiry?.points)

        val after = BravisimaPoints.ledger(orders, now = at(2026, 4, 1), zone = zone)
        assertEquals(50, after.balance)
        assertEquals(-200, after.movements.first().points)
        assertEquals(BravisimaPoints.Kind.EXPIRED, after.movements.first().kind)
    }

    @Test fun redeemingSpendsTheOldestPointsFirst() {
        // 200 de 2025 y 100 de 2026; se usan 150 en 2026: quedan 50 de 2025 y 100 de 2026
        val orders = listOf(
            order("BV-1", at(2025, 6, 1), 20_000), order("BV-2", at(2026, 1, 10), 10_000),
            order("BV-3", at(2026, 2, 1), 150, used = 150),
        )
        val after = BravisimaPoints.ledger(orders, now = at(2026, 4, 2), zone = zone)
        assertEquals(100, after.balance)
        assertEquals(-50, after.movements.first { it.kind == BravisimaPoints.Kind.EXPIRED }.points)
    }

    @Test fun noOrdersNoMovements() {
        val ledger = BravisimaPoints.ledger(emptyList(), zone = zone)
        assertEquals(0, ledger.balance)
        assertNull(ledger.nextExpiry)
    }
}
