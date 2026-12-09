package com.aistudio.bravova.app

import com.aistudio.bravova.adapters.FirestoreOrderCloud
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.aistudio.bravova.adapters.AuthService
import com.aistudio.bravova.adapters.Catalog
import com.aistudio.bravova.adapters.Connectivity
import com.aistudio.bravova.adapters.HapticEvent
import com.aistudio.bravova.adapters.Haptics
import com.aistudio.bravova.adapters.PreferencesStore
import com.aistudio.bravova.domain.BravisimaPoints
import com.aistudio.bravova.domain.Cart
import com.aistudio.bravova.domain.Favorites
import com.aistudio.bravova.domain.Order
import com.aistudio.bravova.domain.OrderHistory
import com.aistudio.bravova.domain.OrderProgress
import com.aistudio.bravova.domain.PriceAlerts
import com.aistudio.bravova.domain.Product
import com.aistudio.bravova.domain.RemoteContent
import com.aistudio.bravova.domain.Restock
import com.aistudio.bravova.domain.saleUnit
import com.aistudio.bravova.domain.SavedAddresses
import com.aistudio.bravova.domain.SearchHistory
import com.aistudio.bravova.domain.SharedCart
import com.aistudio.bravova.domain.ShoppingLists
import com.aistudio.bravova.domain.StoreMode
import com.aistudio.bravova.domain.load
import com.aistudio.bravova.domain.save

enum class AppTab(val raw: String) {
    HOME("home"), CATALOG("catalog"), BRAVIA("bravia"), BRAVISIMA("bravisima"), ACCOUNT("account");

    companion object {
        fun named(raw: String?): AppTab? = entries.firstOrNull { it.raw == raw }
    }
}

/** Ajustes guardados en el teléfono (mismas claves que iOS) */
object Settings {
    const val APPEARANCE = "ajustes.apariencia" // "system" | "light" | "dark"
    const val DATA_SAVER = "ajustes.ahorroDatos" // no descarga fotos
    const val HAPTICS = "ajustes.vibraciones" // vibraciones
    const val ORDER_NOTICES = "ajustes.avisosPedido"
    const val RESTOCK_NOTICES = "ajustes.avisosReponer"
}

/** Estado global de la app: el catálogo, el carrito, la cuenta y lo que se ve en pantalla. */
class AppState(val prefs: PreferencesStore, val connectivity: Connectivity, val haptics: Haptics, val auth: AuthService) {
    var tab by mutableStateOf(AppTab.HOME)
    var store by mutableStateOf(StoreMode.named(prefs.string(STORE_KEY) ?: ""))
        private set

    val cart = Cart(prefs)
    val orders = OrderHistory(prefs)
    /** Pedidos (y con ellos los puntos) iguales en iOS y Android con la misma cuenta */
    val orderSync = OrderCloudSync(orders, FirestoreOrderCloud(auth::idToken))
    val lists = ShoppingLists(prefs)
    val favorites = Favorites(prefs)
    val searches = SearchHistory(prefs)
    val priceAlerts = PriceAlerts(prefs)
    val addresses = SavedAddresses(prefs)

    // Ajustes (cambian la app en vivo)
    var appearance by mutableStateOf(prefs.string(Settings.APPEARANCE) ?: "system")
        private set
    var dataSaver by mutableStateOf(prefs.flag(Settings.DATA_SAVER, false))
        private set
    var hapticsOn by mutableStateOf(prefs.flag(Settings.HAPTICS, true))
        private set
    var orderNotices by mutableStateOf(prefs.flag(Settings.ORDER_NOTICES, true))
        private set
    var restockNotices by mutableStateOf(prefs.flag(Settings.RESTOCK_NOTICES, true))
        private set

    fun changeAppearance(value: String) { appearance = value; prefs.setString(Settings.APPEARANCE, value) }
    fun changeDataSaver(value: Boolean) { dataSaver = value; prefs.setFlag(Settings.DATA_SAVER, value) }
    fun changeHaptics(value: Boolean) { hapticsOn = value; prefs.setFlag(Settings.HAPTICS, value) }
    fun changeOrderNotices(value: Boolean) { orderNotices = value; prefs.setFlag(Settings.ORDER_NOTICES, value) }
    fun changeRestockNotices(value: Boolean) { restockNotices = value; prefs.setFlag(Settings.RESTOCK_NOTICES, value) }

    /** Carrito compartido que llegó por enlace, esperando a que el cliente lo acepte */
    var incomingCart by mutableStateOf<SharedCart?>(null)
    /** Ficha de producto abierta (hoja), desde cualquier pestaña */
    var selectedProduct by mutableStateOf<Product?>(null)
        private set
    var showCart by mutableStateOf(false)
    /** Pedir el foco en la búsqueda de Inicio (atajo "Buscar") */
    var focusSearch by mutableStateOf(false)
    /** Pregunta que llega por enlace bravova://bravia?q=… para enviarla a Bravo IA */
    var braviaPrompt by mutableStateOf<String?>(null)
    /** Pedido cuyo seguimiento se muestra en hoja (desde un enlace o un aviso) */
    var trackingOrder by mutableStateOf<Order?>(null)
    /** Aviso publicado desde BravDev para Inicio */
    var notice by mutableStateOf<RemoteContent.Notice?>(null)
    /** Aviso que el cliente cerró ("título|mensaje"): vuelve a salir solo si el aviso cambia */
    var dismissedNotice by mutableStateOf(prefs.string("aviso.cerrado") ?: "")
        private set

    fun dismissNotice(key: String) {
        dismissedNotice = key
        prefs.setString("aviso.cerrado", key)
    }
    var showScanner by mutableStateOf(false)
    var showWelcome by mutableStateOf(prefs.string(WELCOME_KEY) == null)

    /** Productos vistos hace poco (más reciente primero) */
    val recentSkus = mutableStateListOf<String>().apply { addAll(prefs.load<List<String>>("recientes").orEmpty()) }

    fun switchStore(to: StoreMode) {
        if (to == store) return
        store = to
        prefs.setString(STORE_KEY, to.raw)
        haptics.play(HapticEvent.STORE_SWITCH)
    }

    fun open(product: Product?) {
        selectedProduct = product
        if (product != null) rememberViewed(product.sku)
    }

    /** Cierra la sesión; si todo ya está en la nube, los pedidos de la cuenta salen del teléfono */
    fun signOut() {
        auth.user?.uid?.let(orderSync::signedOut)
        auth.signOut()
    }

    fun finishWelcome() {
        showWelcome = false
        prefs.setString(WELCOME_KEY, "1")
    }

    /** Pedido más reciente que sigue en curso (para "Tu pedido va en camino") */
    val activeOrder: Order? get() = orders.orders.firstOrNull { OrderProgress(it).isActive }

    /** Puntos Bravísima de los pedidos de Bravo hechos en BravoVa: saldo, movimientos y vencimientos */
    val bravisimaPoints: BravisimaPoints.Ledger get() = BravisimaPoints.ledger(orders.orders)

    private fun rememberViewed(sku: String) {
        recentSkus.remove(sku)
        recentSkus.add(0, sku)
        while (recentSkus.size > 20) recentSkus.removeAt(recentSkus.lastIndex)
        prefs.save<List<String>>(recentSkus.toList(), "recientes")
    }

    /** "Lo de siempre": lo que más se ha pedido en esta tienda (por cantidad), del historial real */
    fun usuals(limit: Int = 10): List<Product> {
        val count = HashMap<String, Double>()
        orders.orders.filter { it.store == store.raw }.forEach { o -> o.lines.forEach { count[it.sku] = (count[it.sku] ?: 0.0) + it.qty } }
        return count.entries.sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key })
            .mapNotNull { Catalog.shared.product(it.key) }.take(limit)
    }

    /** Vistos hace poco que pertenecen a la tienda activa */
    val recentProducts: List<Product>
        get() = recentSkus.mapNotNull { Catalog.shared.product(it) }.filter { StoreMode.owning(it.sku) == store }

    /** Último pedido de la tienda activa, para "¿Repetimos tu última compra?" */
    val lastOrder: Order? get() = orders.orders.firstOrNull { it.store == store.raw }

    /**
     * Pone en el carrito las líneas del pedido que sigan en el catálogo y cambia a la tienda del
     * pedido (su carrito es el que se ve). Devuelve cuántas líneas se pusieron.
     */
    fun reorder(order: Order): Int {
        switchStore(StoreMode.named(order.store))
        var added = 0
        order.lines.filter { Catalog.shared.product(it.sku) != null }.forEach { line ->
            cart.add(line.sku, line.qty)
            line.note?.let { cart.setNote(line.sku, it) }
            added++
        }
        return added
    }

    // MARK: Se te está acabando

    /** Productos escondidos con "Ahora no" (sku → hasta cuándo, en milisegundos) */
    val restockSnoozes = mutableStateMapOf<String, Long>().apply { putAll(prefs.load<Map<String, Long>>(RESTOCK_SNOOZE_KEY).orEmpty()) }

    /** Ritmo de compra de cada producto pedido dos veces o más (de las dos tiendas, del historial real) */
    val restockForecasts: List<Restock.Forecast>
        get() = Restock.forecasts(orders.orders.flatMap { o ->
            o.lines.filter { it.qty > 0 && Catalog.shared.product(it.sku) != null }
                .map { Restock.Purchase(it.sku, o.store, o.startedAt, it.qty) }
        })

    /** Lo que se está acabando en una tienda y todavía no está en el carrito */
    fun restockDue(shop: StoreMode = store, now: Long = System.currentTimeMillis()): List<Restock.Forecast> =
        Restock.due(restockForecasts, shop.raw, now, restockSnoozes, cart.quantities(shop).keys)

    /** Cantidad que se sugiere: la de costumbre, llevada al paso de su unidad (1 o ½ lb) */
    fun restockAmount(f: Restock.Forecast): Double =
        Catalog.shared.product(f.sku)?.saleUnit?.normalized(f.usualQty) ?: f.usualQty

    /** Un toque: pone en el carrito lo que se está acabando, con la cantidad de costumbre */
    fun addRestock(items: List<Restock.Forecast>): Int {
        items.forEach { cart.add(it.sku, restockAmount(it)) }
        return items.size
    }

    /** "Ahora no": se esconde media vuelta de su ciclo */
    fun snoozeRestock(f: Restock.Forecast) {
        val now = System.currentTimeMillis()
        restockSnoozes[f.sku] = Restock.snoozeUntil(f, now)
        // Lo vencido ya no hace falta guardarlo
        restockSnoozes.filterValues { it <= now }.keys.forEach(restockSnoozes::remove)
        prefs.save<Map<String, Long>>(restockSnoozes.toMap(), RESTOCK_SNOOZE_KEY)
    }

    /** Carrito que llega por enlace: cambia a su tienda y suma lo que sigue en el catálogo */
    fun receive(shared: SharedCart): Int {
        val lines = shared.lines()
        val first = lines.firstOrNull() ?: return 0
        switchStore(StoreMode.owning(first.product.sku))
        lines.forEach { cart.add(it.product.sku, it.amount) }
        return lines.size
    }

    /** Ejecuta una acción que llega de fuera (enlace bravova://, atajo del ícono, aviso) */
    fun perform(action: RouteAction) {
        selectedProduct = null
        when (action) {
            RouteAction.Search -> { tab = AppTab.HOME; focusSearch = true }
            RouteAction.Bravisima -> tab = AppTab.BRAVISIMA
            RouteAction.Cart -> showCart = true
            RouteAction.Home -> tab = AppTab.HOME
            is RouteAction.Shared -> { showCart = false; incomingCart = action.cart }
            is RouteAction.OrderLink -> {
                val exact = action.id?.let { id -> orders.order(id) }
                val target = exact ?: activeOrder ?: orders.orders.firstOrNull()
                if (target != null) trackingOrder = target else tab = AppTab.ACCOUNT
            }
            RouteAction.Reorder -> {
                val order = lastOrder ?: orders.orders.firstOrNull()
                if (order != null) { reorder(order); showCart = true } else tab = AppTab.ACCOUNT
            }
            is RouteAction.Bravia -> {
                tab = AppTab.BRAVIA
                action.prompt?.takeIf { it.isNotBlank() }?.let { braviaPrompt = it }
            }
            is RouteAction.RestockLink -> {
                action.store?.let { switchStore(StoreMode.named(it)) }
                tab = AppTab.HOME
                // Desde el botón del aviso: todo al carrito de una vez y se abre para revisarlo
                if (action.add && addRestock(restockDue()) > 0) showCart = true
            }
            is RouteAction.ProductLink -> Catalog.shared.product(action.sku)?.let {
                switchStore(StoreMode.owning(it.sku))
                open(it)
            }
        }
    }

    private companion object {
        const val STORE_KEY = "tienda"
        const val WELCOME_KEY = "bienvenida.vista"
        const val RESTOCK_SNOOZE_KEY = "reponer.pospuestos"
    }
}
