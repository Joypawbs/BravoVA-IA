package com.aistudio.bravova.domain

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.random.Random

@Serializable
enum class FulfillmentMode(val title: String) {
    @SerialName("pickup") PICKUP("Recoger en sucursal"),
    @SerialName("delivery") DELIVERY("Entrega a domicilio"),
}

/**
 * Formas de pago, las mismas de la app original: la billetera del teléfono y tarjeta. Efectivo y
 * tarjeta al recibir ya no se ofrecen; siguen aquí solo para leer los pedidos viejos.
 */
@Serializable
enum class PaymentOption(val title: String) {
    @SerialName("googlePay") GOOGLE_PAY("Google Pay"),
    @SerialName("applePay") APPLE_PAY("Apple Pay"),
    @SerialName("card") CARD("Tarjeta de crédito o débito"),
    @SerialName("cash") CASH("Efectivo"),
    @SerialName("cardOnDelivery") CARD_ON_DELIVERY("Tarjeta al recibir");

    companion object {
        /** Lo que se ofrece en Android (Apple Pay es solo de iOS) */
        val offered = listOf(GOOGLE_PAY, CARD)
    }
}

/** Opciones del pago (horario, referencia, propina, comprobante fiscal, quien recibe). */
@Serializable
data class OrderExtras(
    val slot: String = SLOTS[0],
    val reference: String = "",
    val tip: Int = 0,
    /** B02 consumidor final, B01 crédito fiscal (pide RNC) */
    val ncf: String = "B02",
    val rnc: String = "",
    /** Para quien paga desde el exterior: quién recibe en RD */
    val recipient: String = "",
    val recipientPhone: String = "",
    val substitution: String = "similar",
    /** Envío publicado desde BravDev al confirmar (null = se confirmaba al entregar) */
    val deliveryFee: Int? = null,
) {
    companion object {
        val SLOTS = listOf("Lo antes posible", "Hoy 2:00–4:00 pm", "Hoy 4:00–6:00 pm", "Hoy 6:00–8:00 pm", "Mañana 8:00–10:00 am")
        val TIPS = listOf(0, 50, 100, 150)
    }
}

@Serializable
data class OrderLine(
    val sku: String,
    val name: String,
    /** Unidades, o libras si se vendía por peso */
    val qty: Double,
    /** Precio por unidad o por libra */
    val unitPrice: Int,
    val byWeight: Boolean? = null,
    val note: String? = null,
    /** Se añadió con el pedido ya hecho ("se me olvidó") */
    val addedLater: Boolean? = null,
) {
    val sale: SaleUnit get() = if (byWeight == true) SaleUnit.POUND else SaleUnit.PIECE
    val total: Int get() = SaleUnit.total(unitPrice, qty)
    /** "2 × Arroz" o "1½ lb · Yuca" */
    val title: String
        get() = if (sale == SaleUnit.POUND) "${sale.format(qty)} · $name" else "${sale.format(qty)} × $name"
}

/**
 * Pedido guardado en el teléfono. BravoVa todavía no envía pedidos al sistema de la tienda, así
 * que el pedido es tu lista confirmada con precios del catálogo, lista para comprar.
 */
@Serializable
data class Order(
    val id: String,
    /** Cuándo se hizo (milisegundos desde 1970) */
    val date: Long,
    val store: String,
    val mode: FulfillmentMode,
    val branch: String,
    val address: String,
    val payment: PaymentOption,
    val lines: List<OrderLine>,
    val extras: OrderExtras? = null,
    /** Calificación de la entrega (1–5), si el cliente la dio */
    val rating: Int? = null,
    /** Hecho sin conexión: espera a que vuelva internet para confirmarse */
    val waiting: Boolean? = null,
    val confirmedAt: Long? = null,
    /** Código de 4 cifras para quien recibe */
    val pin: String? = null,
    /** Punto exacto de entrega marcado en el mapa */
    val latitude: Double? = null,
    val longitude: Double? = null,
    /** Puntos Bravísima canjeados en este pedido (1 punto = RD$1) */
    val pointsUsed: Int? = null,
    /** Cuenta dueña del pedido (null = hecho sin sesión) y cuándo cambió: para la nube (4.7) */
    val owner: String? = null,
    val updatedAt: Long? = null,
) {
    val isWaitingForConnection: Boolean get() = waiting == true
    /** Desde cuándo corre el seguimiento: al confirmarse, no al guardarse sin conexión */
    val startedAt: Long get() = confirmedAt ?: date
    val hasWeighed: Boolean get() = lines.any { it.sale == SaleUnit.POUND }

    val subtotal: Int get() = lines.sumOf { it.total }
    val deliveryFee: Int get() = if (mode == FulfillmentMode.DELIVERY) extras?.deliveryFee ?: 0 else 0
    /** Lo que se descontó con puntos Bravísima */
    val pointsDiscount: Int get() = pointsUsed ?: 0
    val total: Int get() = subtotal + (extras?.tip ?: 0) + deliveryFee - pointsDiscount
    val itemCount: Int get() = lines.sumOf { it.sale.itemCount(it.qty) }
    /** Bravísimo Club: 1 punto por cada RD$100 pagados (estimado; el club acredita en caja) */
    val earnedPoints: Int get() = BravisimaPoints.earned(subtotal, pointsDiscount)
}

class OrderHistory(private val store: PersistencePort = Ports.persistence) {
    val orders = mutableStateListOf<Order>().apply { addAll(store.load<List<Order>>(KEY).orEmpty()) }

    /** Pedidos borrados que la nube todavía no sabe (clave → cuándo) */
    private val tombstones = store.load<Map<String, Long>>(DELETED_KEY).orEmpty().toMutableMap()
    val pendingDeletions: Map<String, Long> get() = tombstones

    /** Sube con cada cambio hecho en este teléfono (no con lo que llega de la nube): avisa que hay que sincronizar */
    var revision by mutableIntStateOf(0)
        private set

    fun place(
        cart: Cart, shop: StoreMode, mode: FulfillmentMode, branch: String, address: String,
        payment: PaymentOption, extras: OrderExtras? = null, point: DeliveryPoint? = null, online: Boolean = true,
        pointsUsed: Int = 0,
    ): Order {
        val now = System.currentTimeMillis()
        // Número corto y único entre los pedidos guardados (se usa para borrar, calificar y seguir)
        var number = ((now / 1000) % 1_000_000).toInt()
        while (orders.any { it.id == "BV-$number" }) number = (number + 1) % 1_000_000
        val delivery = mode == FulfillmentMode.DELIVERY
        val order = Order(
            id = "BV-$number", date = now, store = shop.raw, mode = mode, branch = branch, address = address,
            payment = payment, lines = cart.lines(shop).map(::line), extras = extras,
            waiting = !online, confirmedAt = if (online) now else null,
            pin = Random.nextInt(0, 10_000).toString().padStart(4, '0'),
            latitude = point?.latitude?.takeIf { delivery }, longitude = point?.longitude?.takeIf { delivery },
            pointsUsed = pointsUsed.takeIf { it > 0 }, updatedAt = now,
        )
        orders.add(0, order)
        save()
        cart.clear(shop)
        return order
    }

    /**
     * "Se me olvidó": suma un producto a un pedido que todavía se está preparando. Si ya estaba, se
     * suma a su línea; el total se recalcula con el precio de ahora.
     */
    fun add(product: Product, amount: Double, orderId: String) {
        val i = orders.indexOfFirst { it.id == orderId }
        if (i < 0) return
        val order = orders[i]
        val sale = product.saleUnit
        val j = order.lines.indexOfFirst { it.sku == product.sku }
        val lines = if (j >= 0) {
            order.lines.mapIndexed { k, l -> if (k == j) l.copy(qty = sale.normalized(l.qty + amount)) else l }
        } else {
            order.lines + line(CartLine(product, sale.normalized(amount), "")).copy(addedLater = true)
        }
        orders[i] = order.copy(lines = lines, updatedAt = System.currentTimeMillis())
        save()
    }

    /** Volvió la conexión: confirma los pedidos que esperaban y los devuelve (para avisos y vibración) */
    fun confirmWaiting(now: Long = System.currentTimeMillis()): List<Order> {
        val confirmed = mutableListOf<Order>()
        orders.indices.filter { orders[it].isWaitingForConnection }.forEach { i ->
            orders[i] = orders[i].copy(waiting = false, confirmedAt = now, updatedAt = now)
            confirmed += orders[i]
        }
        if (confirmed.isNotEmpty()) save()
        return confirmed
    }

    fun remove(order: Order) {
        orders.removeAll { it.id == order.id }
        tombstones[OrderSync.key(order)] = System.currentTimeMillis()
        save()
    }

    fun rate(order: Order, stars: Int) {
        val i = orders.indexOfFirst { it.id == order.id }
        if (i < 0) return
        orders[i] = orders[i].copy(rating = stars.coerceIn(1, 5), updatedAt = System.currentTimeMillis())
        save()
    }

    fun order(id: String): Order? = orders.firstOrNull { it.id == id }

    /** Deja los pedidos como quedaron al mezclar con la nube (sin contar como cambio de este teléfono) */
    fun apply(result: OrderSync.Result) {
        if (!result.changed) return
        orders.clear()
        orders.addAll(result.orders)
        persist()
    }

    /** La nube ya sabe de estos borrados */
    fun forgetDeletions(keys: Collection<String>) {
        keys.forEach(tombstones::remove)
        store.save<Map<String, Long>>(tombstones.toMap(), DELETED_KEY)
    }

    /** Al cerrar sesión: quita del teléfono los pedidos de esa cuenta (siguen en su nube) */
    fun forget(uid: String) {
        if (orders.removeAll { it.owner == uid }) persist()
    }

    private fun save() {
        persist()
        revision++
    }

    private fun persist() {
        store.save<List<Order>>(orders.toList(), KEY)
        store.save<Map<String, Long>>(tombstones.toMap(), DELETED_KEY)
    }

    private companion object {
        const val KEY = "pedidos"
        const val DELETED_KEY = "pedidos.borrados"

        fun line(l: CartLine) = OrderLine(
            sku = l.product.sku, name = l.product.name, qty = l.amount, unitPrice = l.product.price,
            byWeight = if (l.sale == SaleUnit.POUND) true else null, note = l.note.ifEmpty { null },
        )
    }
}
