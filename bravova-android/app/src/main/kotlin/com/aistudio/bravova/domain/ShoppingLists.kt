package com.aistudio.bravova.domain

import androidx.compose.runtime.mutableStateListOf
import com.aistudio.bravova.adapters.Catalog
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class ShoppingList(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    /** SKU → unidades o libras */
    val items: Map<String, Double> = emptyMap(),
    /** Última modificación (milisegundos desde 1970) */
    val updated: Long = System.currentTimeMillis(),
) {
    val products: List<CartLine>
        get() = items.mapNotNull { (sku, qty) ->
            Catalog.shared.product(sku)?.let { CartLine(it, it.saleUnit.normalized(qty), "") }
        }.sortedBy { it.product.name }

    val total: Int get() = products.sumOf { it.total }
}

/** Listas de compra guardadas en el teléfono. */
class ShoppingLists(private val store: PersistencePort = Ports.persistence) {
    val lists = mutableStateListOf<ShoppingList>().apply { addAll(store.load<List<ShoppingList>>(KEY).orEmpty()) }

    fun create(name: String, items: Map<String, Double> = emptyMap()): ShoppingList {
        val list = ShoppingList(name = name.trim(), items = items.filterValues { it > 0 })
        lists.add(0, list)
        save()
        return list
    }

    fun add(sku: String, qty: Double = 1.0, listId: String) = update(listId) {
        if (qty <= 0) it else it.copy(items = it.items + (sku to (it.items[sku] ?: 0.0) + qty))
    }

    fun remove(sku: String, listId: String) = update(listId) { it.copy(items = it.items - sku) }

    fun delete(listId: String) {
        lists.removeAll { it.id == listId }
        save()
    }

    fun rename(listId: String, name: String) {
        val n = name.trim()
        if (n.isNotEmpty()) update(listId) { it.copy(name = n) }
    }

    fun list(id: String): ShoppingList? = lists.firstOrNull { it.id == id }

    private fun update(listId: String, change: (ShoppingList) -> ShoppingList) {
        val i = lists.indexOfFirst { it.id == listId }
        if (i < 0) return
        lists[i] = change(lists[i]).copy(updated = System.currentTimeMillis())
        save()
    }

    private fun save() = store.save<List<ShoppingList>>(lists.toList(), KEY)

    private companion object {
        const val KEY = "listas"
    }
}
