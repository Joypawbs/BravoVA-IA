package com.aistudio.bravova.domain

import androidx.compose.runtime.mutableStateMapOf
import com.aistudio.bravova.adapters.Catalog

/** Una línea del carrito con su producto (precios siempre del catálogo) */
data class CartLine(
    val product: Product,
    /** Unidades, o libras si el producto se vende por peso */
    val amount: Double,
    /** Lo que se le pide a quien prepara ("maduros", "sin grasa") */
    val note: String,
) {
    val sale: SaleUnit get() = product.saleUnit
    val total: Int get() = SaleUnit.total(product.price, amount)
    /** "3" o "1½ lb" */
    val amountText: String get() = sale.format(amount)
    /** "2 × Arroz" o "1½ lb · Yuca" */
    val title: String
        get() = if (sale == SaleUnit.POUND) "$amountText · ${product.name}" else "$amountText × ${product.name}"
}

/**
 * Carrito: cantidades por SKU y notas para quien prepara, guardadas en el teléfono.
 * Precios y totales salen siempre del catálogo, nunca se guardan aparte.
 */
class Cart(private val store: PersistencePort = Ports.persistence) {
    /** SKU → unidades o libras */
    private val quantities = mutableStateMapOf<String, Double>()
    /** SKU → nota para quien prepara */
    private val notes = mutableStateMapOf<String, String>()

    init {
        val saved = store.load<Map<String, Double>>(KEY).orEmpty()
        quantities.putAll(saved.filter { it.value > 0 && Catalog.shared.product(it.key) != null })
        notes.putAll(store.load<Map<String, String>>(NOTES_KEY).orEmpty().filterKeys { it in saved })
    }

    /** Cantidad en su unidad. Si BravDev cambió cómo se vende, se ajusta al paso */
    fun quantity(sku: String): Double = quantities[sku]?.let { sale(sku).normalized(it) } ?: 0.0

    /** + y −: un paso (1 unidad o ½ lb) por toque */
    fun step(sku: String, by: Int) = set(sku, quantity(sku) + by * sale(sku).step)

    /** Suma una cantidad en su unidad (de una lista, un pedido o Bravo IA: 2 = 2 unidades o 2 lb) */
    fun add(sku: String, amount: Double) = set(sku, quantity(sku) + amount)

    fun set(sku: String, amount: Double) {
        val next = sale(sku).normalized(amount)
        if (next == 0.0) {
            quantities.remove(sku)
            notes.remove(sku)
        } else {
            quantities[sku] = next
        }
        save()
    }

    fun note(sku: String): String = notes[sku] ?: ""

    fun setNote(sku: String, text: String) {
        val clean = text.trim().take(NOTE_LIMIT)
        if (clean.isEmpty() || sku !in quantities) notes.remove(sku) else notes[sku] = clean
        store.save<Map<String, String>>(notes.toMap(), NOTES_KEY)
    }

    /** Cada tienda tiene su parte del carrito: un pedido de Bravo nunca lleva productos de El Arca */
    fun clear(shop: StoreMode) {
        quantities.keys.filter { StoreMode.owning(it) == shop }.forEach { quantities.remove(it); notes.remove(it) }
        save()
    }

    /** Líneas de una tienda con su producto, en orden estable (por nombre) */
    fun lines(shop: StoreMode): List<CartLine> =
        quantities.keys.filter { StoreMode.owning(it) == shop }
            .mapNotNull { sku -> Catalog.shared.product(sku)?.let { CartLine(it, quantity(sku), note(sku)) } }
            .sortedBy { it.product.name }

    fun quantities(shop: StoreMode): Map<String, Double> = lines(shop).associate { it.product.sku to it.amount }

    /** Artículos: las unidades, y cada producto pesado cuenta 1 */
    fun itemCount(shop: StoreMode): Int = lines(shop).sumOf { it.sale.itemCount(it.amount) }

    fun subtotal(shop: StoreMode): Int = lines(shop).sumOf { it.total }

    /** Hay algo que se pesa en tienda (el total puede variar un poco) */
    fun hasWeighed(shop: StoreMode): Boolean = lines(shop).any { it.sale == SaleUnit.POUND }

    /** La otra tienda, si tiene productos esperando en el carrito */
    fun otherStoreWithItems(than: StoreMode): Pair<StoreMode, Int>? =
        StoreMode.entries.filter { it != than }.map { it to itemCount(it) }.firstOrNull { it.second > 0 }

    private fun sale(sku: String): SaleUnit = Catalog.shared.product(sku)?.saleUnit ?: SaleUnit.PIECE

    private fun save() {
        store.save<Map<String, Double>>(quantities.toMap(), KEY)
        store.save<Map<String, String>>(notes.toMap(), NOTES_KEY)
    }

    companion object {
        private const val KEY = "carrito"
        private const val NOTES_KEY = "carrito.notas"
        const val NOTE_LIMIT = 120
    }
}
