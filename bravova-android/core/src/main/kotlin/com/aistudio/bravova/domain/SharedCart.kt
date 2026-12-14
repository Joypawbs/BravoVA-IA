package com.aistudio.bravova.domain

import com.aistudio.bravova.adapters.Catalog
import java.math.BigDecimal
import java.net.URLEncoder

/**
 * Carrito compartido por enlace (WhatsApp, Mensajes): solo SKUs y cantidades, nada personal.
 * Formato del código: "BRV-001*2,BRV-085*1.5", el mismo de iOS: un enlace hecho en un iPhone se
 * abre en Android y al revés.
 */
data class SharedCart(val items: List<Item>) {
    data class Item(val sku: String, val amount: Double)

    val id: String get() = code

    /** Siempre con punto decimal y sin ceros de sobra: "2" o "1.5" (como el %g de iOS) */
    val code: String
        get() = items.joinToString(",") { "${it.sku}*${BigDecimal(it.amount).stripTrailingZeros().toPlainString()}" }

    val webUrl: String get() = "$WEB?c=${URLEncoder.encode(code, "UTF-8")}"

    /** Lo que sigue a la venta en el catálogo, todo de una sola tienda (la del primer producto) */
    fun lines(): List<CartLine> {
        val found = items.mapNotNull { item ->
            Catalog.shared.availableProduct(item.sku)?.let { CartLine(it, it.saleUnit.normalized(item.amount), "") }
        }
        val shop = found.firstOrNull()?.let { StoreMode.owning(it.product.sku) } ?: return emptyList()
        return found.filter { StoreMode.owning(it.product.sku) == shop }
    }

    companion object {
        const val MAX_ITEMS = 80
        /** Página pública que pasa el enlace a la app (docs/carrito.html, en GitHub Pages) */
        private const val WEB = "https://joypawbs.github.io/BravoVA-IA/carrito.html"
        private val skuPattern = Regex("^(BRV|ARC)-\\d{3,6}$")

        fun fromLines(lines: List<CartLine>) =
            SharedCart(lines.take(MAX_ITEMS).map { Item(it.product.sku, it.amount) })

        /** Lee un código; descarta lo que no tenga forma de SKU o cantidad válida */
        fun parse(code: String): SharedCart? {
            val parsed = code.split(',').filter { it.isNotEmpty() }.take(MAX_ITEMS).mapNotNull { part ->
                val pieces = part.split('*')
                val sku = pieces.getOrNull(0)?.trim()?.uppercase().orEmpty()
                val amount = pieces.getOrNull(1)?.trim()?.toDoubleOrNull()
                if (pieces.size == 2 && skuPattern.matches(sku) && amount != null && amount > 0 && amount <= 99) {
                    Item(sku, amount)
                } else {
                    null
                }
            }
            return parsed.takeIf { it.isNotEmpty() }?.let(::SharedCart)
        }
    }
}
