package com.aistudio.bravova.domain

import com.aistudio.bravova.domain.Restock.DAY_MS
import com.aistudio.bravova.domain.Restock.Purchase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class RestockTest {
    private val zone = ZoneId.of("America/Santo_Domingo")
    private val start = LocalDate.of(2026, 11, 1).atTime(15, 0).atZone(zone).toInstant().toEpochMilli()

    private fun day(n: Number) = start + (n.toDouble() * DAY_MS).toLong()
    private fun buy(sku: String, d: Number, qty: Double = 1.0, store: String = "bravo") = Purchase(sku, store, day(d), qty)

    @Test fun oneSinglePurchaseIsNotARhythm() {
        assertTrue(Restock.forecasts(listOf(buy("BRV-1", 0))).isEmpty())
    }

    @Test fun learnsTheRhythmFromTheMedianInterval() {
        // Cada 7 días, con un viaje que se atrasó: la mediana no se deja llevar por él
        val f = Restock.forecasts(listOf(buy("BRV-1", 0), buy("BRV-1", 7), buy("BRV-1", 14), buy("BRV-1", 30))).single()
        assertEquals(7, f.everyDays)
        assertEquals(4, f.trips)
        assertEquals(day(37), f.runsOutAt)
    }

    @Test fun buyingMoreMakesItLastLonger() {
        // 1 paquete dura 10 días; la última vez se llevaron 3
        val f = Restock.forecasts(listOf(buy("BRV-1", 0), buy("BRV-1", 10), buy("BRV-1", 20, qty = 3.0))).single()
        assertEquals(day(50), f.runsOutAt)
    }

    @Test fun purchasesOnTheSameTripAreJoined() {
        // "Se me olvidó algo" al día siguiente no es una compra nueva: suma al mismo viaje
        val f = Restock.forecasts(listOf(buy("BRV-1", 0), buy("BRV-1", 1), buy("BRV-1", 14, qty = 2.0))).single()
        assertEquals(2, f.trips)
        // Dos paquetes cada 14 días: 7 días por paquete
        assertEquals(14, f.everyDays)
        assertEquals(day(28), f.runsOutAt)
    }

    @Test fun dueFromTwoDaysBeforeAndNotWhenInCartSnoozedOrStale() {
        val fs = Restock.forecasts(listOf(buy("BRV-1", 0), buy("BRV-1", 10)))
        // Se acaba el día 20
        assertTrue(Restock.due(fs, "bravo", day(17)).isEmpty())
        assertEquals(listOf("BRV-1"), Restock.due(fs, "bravo", day(18)).map { it.sku })
        assertTrue(Restock.due(fs, "arca", day(18)).isEmpty())
        assertTrue(Restock.due(fs, "bravo", day(18), inCart = setOf("BRV-1")).isEmpty())
        assertTrue(Restock.due(fs, "bravo", day(18), snoozed = mapOf("BRV-1" to day(19))).isEmpty())
        assertEquals(1, Restock.due(fs, "bravo", day(19.5), snoozed = mapOf("BRV-1" to day(19))).size)
        // Más de un ciclo después de acabarse ya no se sugiere
        assertEquals(1, Restock.due(fs, "bravo", day(29)).size)
        assertTrue(Restock.due(fs, "bravo", day(31)).isEmpty())
    }

    @Test fun daysLeftCountsWholeDays() {
        val f = Restock.forecasts(listOf(buy("BRV-1", 0), buy("BRV-1", 10))).single()
        assertEquals(2, f.daysLeft(day(18)))
        assertEquals(0, f.daysLeft(day(20)))
        assertEquals(-3, f.daysLeft(day(23)))
    }

    @Test fun clampsVeryShortAndVeryLongRhythms() {
        val fast = Restock.forecasts(listOf(buy("BRV-1", 0, qty = 10.0), buy("BRV-1", 3))).single()
        assertEquals(2, fast.everyDays)
        val slow = Restock.forecasts(listOf(buy("BRV-2", 0), buy("BRV-2", 400))).single()
        assertEquals(120, slow.everyDays)
    }

    @Test fun reminderComesAtTenOnTheDayItBecomesDueWithEverythingDueThatDay() {
        val fs = Restock.forecasts(listOf(
            buy("BRV-1", 0), buy("BRV-1", 10), // se acaba el 21 de nov. a las 15:00
            buy("BRV-2", 1), buy("BRV-2", 10), // se acaba el 20 de nov. a las 15:00: para reponer desde el 17 a esa hora
            buy("ARC-1", 0, store = "arca"), buy("ARC-1", 30, store = "arca"),
        ))
        val r = Restock.nextReminder(fs, day(5), zone)!!
        assertEquals("bravo", r.store)
        assertEquals(listOf("BRV-2"), r.skus)
        // Pasa a "para reponer" el 17 a las 15:00, después de las 10: el aviso sale el 18 a las 10
        val local = Instant.ofEpochMilli(r.at).atZone(zone)
        assertEquals(LocalDate.of(2026, 11, 18), local.toLocalDate())
        assertEquals(10, local.hour)
    }

    @Test fun noReminderForWhatIsAlreadyDue() {
        val fs = Restock.forecasts(listOf(buy("BRV-1", 0), buy("BRV-1", 10)))
        assertNull(Restock.nextReminder(fs, day(19), zone))
    }

    @Test fun snoozeHidesHalfACycleAtLeastThreeDays() {
        val f = Restock.forecasts(listOf(buy("BRV-1", 0), buy("BRV-1", 20))).single()
        assertEquals(day(10), Restock.snoozeUntil(f, day(0)))
        val short = Restock.forecasts(listOf(buy("BRV-2", 0), buy("BRV-2", 4))).single()
        assertEquals(day(3), Restock.snoozeUntil(short, day(0)))
    }

    @Test fun statusNeverClaimsMoreThanItKnows() {
        assertEquals("Se acaba en 2 días", Restock.status(2))
        assertEquals("Se acaba mañana", Restock.status(1))
        assertEquals("Se acaba hoy", Restock.status(0))
        assertEquals("Ya se te debió acabar", Restock.status(-4))
    }
}
