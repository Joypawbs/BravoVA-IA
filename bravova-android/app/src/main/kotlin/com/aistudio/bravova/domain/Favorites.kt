package com.aistudio.bravova.domain

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import com.aistudio.bravova.adapters.Catalog

/** Favoritos (corazón en cada producto), guardados en el teléfono. */
class Favorites(private val store: PersistencePort = Ports.persistence) {
    val skus = mutableStateListOf<String>().apply { addAll(store.load<List<String>>("favoritos").orEmpty()) }

    fun contains(sku: String): Boolean = sku in skus

    fun toggle(sku: String) {
        if (!skus.remove(sku)) skus.add(0, sku)
        store.save<List<String>>(skus.toList(), "favoritos")
    }
}

/** Búsquedas recientes (las últimas 8, sin repetir). */
class SearchHistory(private val store: PersistencePort = Ports.persistence) {
    val terms = mutableStateListOf<String>().apply { addAll(store.load<List<String>>("busquedas").orEmpty()) }

    fun add(term: String) {
        val t = term.trim()
        if (t.length < 2) return
        terms.removeAll { it.folded == t.folded }
        terms.add(0, t)
        while (terms.size > 8) terms.removeAt(terms.lastIndex)
        save()
    }

    fun clear() {
        terms.clear()
        save()
    }

    private fun save() = store.save<List<String>>(terms.toList(), "busquedas")
}

/**
 * Alertas de precio: el usuario marca un producto y se le avisa si el catálogo trae un precio
 * más bajo que el que tenía al marcarlo. No se inventan bajadas.
 */
class PriceAlerts(private val store: PersistencePort = Ports.persistence) {
    /** sku → precio cuando se pidió la alerta */
    private val watched = mutableStateMapOf<String, Int>().apply {
        putAll(store.load<Map<String, Int>>("alertasPrecio").orEmpty())
    }

    fun isWatching(sku: String): Boolean = sku in watched

    fun toggle(product: Product) {
        if (watched.remove(product.sku) == null) watched[product.sku] = product.price
        save()
    }

    /** Productos cuyo precio actual es menor que el guardado (para avisar al abrir la app) */
    fun drops(catalog: Catalog): List<Pair<Product, Int>> = watched.mapNotNull { (sku, old) ->
        catalog.product(sku)?.takeIf { it.price < old }?.let { it to old }
    }

    /** Tras avisar, el precio de referencia pasa a ser el nuevo */
    fun acknowledge(product: Product) {
        if (product.sku in watched) {
            watched[product.sku] = product.price
            save()
        }
    }

    private fun save() = store.save<Map<String, Int>>(watched.toMap(), "alertasPrecio")
}
