package com.aistudio.bravova.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrderSyncTest {
    private val uid = "cuenta-1"

    private fun order(id: String, date: Long, subtotal: Int = 1000, updatedAt: Long? = null, owner: String? = uid) = Order(
        id = id, date = date, store = StoreMode.BRAVO.raw, mode = FulfillmentMode.PICKUP, branch = "", address = "",
        payment = PaymentOption.CARD, lines = listOf(OrderLine(sku = "BRV-001", name = "Arroz", qty = 1.0, unitPrice = subtotal)),
        owner = owner, updatedAt = updatedAt,
    )

    private fun cloud(o: Order, deleted: Boolean = false) =
        CloudOrder(OrderSync.key(o), if (deleted) null else OrderSync.encode(o), OrderSync.stamp(o), deleted)

    /** Un pedido como lo escribe iOS (JSONEncoder, fechas en milisegundos enteros, opcionales vacíos fuera) */
    @Test fun readsAnOrderWrittenByIos() {
        val ios = """
            {"id":"BV-482913","date":1765000000123,"store":"bravo","mode":"delivery","branch":"",
             "address":"Calle 5, Piantini","payment":"applePay",
             "lines":[{"sku":"BRV-001","name":"Arroz","qty":2,"unitPrice":250},
                      {"sku":"BRV-077","name":"Yuca","qty":1.5,"unitPrice":40,"byWeight":true,"addedLater":true}],
             "extras":{"slot":"Lo antes posible","reference":"","tip":50,"ncf":"B02","rnc":"","recipient":"",
                       "recipientPhone":"","substitution":"similar","deliveryFee":150},
             "confirmedAt":1765000000123,"pin":"0042","latitude":18.47,"longitude":-69.93,"pointsUsed":100,
             "owner":"cuenta-1","updatedAt":1765000009999}
        """.trimIndent()
        val o = OrderSync.decode(ios)
        assertNotNull(o)
        o!!
        assertEquals(PaymentOption.APPLE_PAY, o.payment)
        assertEquals(FulfillmentMode.DELIVERY, o.mode)
        assertEquals(1.5, o.lines[1].qty, 0.0)
        assertEquals(SaleUnit.POUND, o.lines[1].sale)
        assertEquals(500 + 60 + 50 + 150 - 100, o.total)
        assertEquals(1765000009999L, OrderSync.stamp(o))
    }

    /** Lo que escribe Android lleva las fechas como enteros (iOS las lee igual) y vuelve idéntico */
    @Test fun roundTripsWithIntegerDates() {
        val o = order("BV-1", 1765000000123, updatedAt = 1765000000500)
        val text = OrderSync.encode(o)
        assertTrue(text.contains("\"date\":1765000000123"))
        assertEquals(o, OrderSync.decode(text))
    }

    @Test fun ordersFromTheOtherPhoneArrive() {
        val other = order("BV-2", 2_000)
        val r = OrderSync.merge(uid, listOf(order("BV-1", 1_000)), emptyMap(), listOf(cloud(other)))
        assertEquals(listOf("BV-2", "BV-1"), r.orders.map { it.id })
        assertEquals(listOf(OrderSync.key(r.orders[1])), r.push.map { it.key })
        assertTrue(r.changed)
    }

    @Test fun newerChangeWins() {
        val old = order("BV-1", 1_000, updatedAt = 1_000)
        val rated = old.copy(rating = 5, updatedAt = 5_000)
        val fromCloud = OrderSync.merge(uid, listOf(old), emptyMap(), listOf(cloud(rated)))
        assertEquals(5, fromCloud.orders.single().rating)
        assertTrue(fromCloud.push.isEmpty())

        val fromPhone = OrderSync.merge(uid, listOf(rated), emptyMap(), listOf(cloud(old)))
        assertEquals(5, fromPhone.orders.single().rating)
        assertEquals(1, fromPhone.push.size)
        assertFalse(fromPhone.changed)
    }

    @Test fun deletionsTravelBothWays() {
        val o = order("BV-1", 1_000, updatedAt = 1_000)
        // Borrado en el otro teléfono: aquí también se va
        val gone = OrderSync.merge(uid, listOf(o), emptyMap(), listOf(CloudOrder(OrderSync.key(o), null, 2_000, deleted = true)))
        assertTrue(gone.orders.isEmpty())
        // Borrado aquí: no vuelve de la nube y se sube el borrado
        val here = OrderSync.merge(uid, emptyList(), mapOf(OrderSync.key(o) to 2_000L), listOf(cloud(o)))
        assertTrue(here.orders.isEmpty())
        assertTrue(here.push.single().deleted)
    }

    @Test fun ordersWithoutAccountJoinItAndOtherAccountsStayOut() {
        val guest = order("BV-1", 1_000, owner = null)
        val someoneElse = order("BV-2", 2_000, owner = "cuenta-2")
        val r = OrderSync.merge(uid, listOf(guest, someoneElse), emptyMap(), emptyList())
        assertEquals(uid, r.orders.first { it.id == "BV-1" }.owner)
        assertEquals(listOf("BV-1"), r.push.map { OrderSync.decode(it.json!!)!!.id })
    }

    /** Lo que importa al cliente: con la misma cuenta, los dos teléfonos suman los mismos puntos */
    @Test fun bothPhonesEndWithTheSamePoints() {
        val android = listOf(order("BV-1", 1_000, subtotal = 2_500))
        val iphone = listOf(order("BV-9", 2_000, subtotal = 4_000))
        val cloudAfterAndroid = OrderSync.merge(uid, android, emptyMap(), emptyList()).push
        val iphoneMerged = OrderSync.merge(uid, iphone, emptyMap(), cloudAfterAndroid)
        val androidMerged = OrderSync.merge(uid, android, emptyMap(), cloudAfterAndroid + iphoneMerged.push)
        assertEquals(65, BravisimaPoints.ledger(iphoneMerged.orders, now = 3_000).balance)
        assertEquals(65, BravisimaPoints.ledger(androidMerged.orders, now = 3_000).balance)
    }
}
