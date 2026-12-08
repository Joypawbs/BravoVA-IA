package com.aistudio.bravova.domain

import kotlinx.serialization.json.Json

/**
 * Un pedido como viaja a la nube de la cuenta. [json] es el pedido con el mismo formato en iOS y
 * Android (fechas en milisegundos); un pedido borrado viaja sin JSON y con [deleted], para que el
 * otro teléfono también lo borre y no vuelva al mezclar.
 */
data class CloudOrder(val key: String, val json: String?, val updatedAt: Long, val deleted: Boolean)

/** Nube de los pedidos de cada cuenta. null o false = no se pudo (sin conexión, sin sesión). */
interface OrderCloudPort {
    suspend fun fetch(uid: String): List<CloudOrder>?
    suspend fun push(uid: String, orders: List<CloudOrder>): Boolean
}

/**
 * Mezcla los pedidos del teléfono con los de la nube: por pedido gana el cambio más reciente.
 * Así iOS y Android terminan con los mismos pedidos y, por eso, con los mismos puntos Bravísima.
 */
object OrderSync {
    val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

    /** Clave del pedido en la nube: el número solo es único en cada teléfono, la fecha lo completa */
    fun key(order: Order): String = "${order.id}_${order.date}"

    /** Cuándo cambió por última vez (los pedidos de antes de la 4.7 no lo guardaban) */
    fun stamp(order: Order): Long = order.updatedAt ?: order.confirmedAt ?: order.date

    fun encode(order: Order): String = json.encodeToString(Order.serializer(), order)
    fun decode(text: String): Order? = runCatching { json.decodeFromString(Order.serializer(), text) }.getOrNull()

    /**
     * [orders]: cómo quedan los pedidos del teléfono. [push]: lo que falta subir.
     * [changed]: si los pedidos del teléfono cambiaron (si no, no hace falta guardar).
     */
    data class Result(val orders: List<Order>, val push: List<CloudOrder>, val changed: Boolean)

    /**
     * [tombstones]: pedidos borrados en este teléfono (clave → cuándo). Los pedidos de otra cuenta
     * que sigan en el teléfono se quedan, pero no se suben a esta.
     */
    fun merge(uid: String, local: List<Order>, tombstones: Map<String, Long>, remote: List<CloudOrder>): Result {
        val remoteByKey = remote.associateBy { it.key }
        val merged = LinkedHashMap<String, Order>()
        local.forEach { merged[key(it)] = it }
        var changed = false

        remote.forEach { r ->
            val mine = merged[r.key]
            val newer = mine == null || r.updatedAt > stamp(mine)
            val deletedHere = (tombstones[r.key] ?: Long.MIN_VALUE) >= r.updatedAt
            val incoming = r.json?.takeUnless { r.deleted }?.let(::decode)
            when {
                r.deleted && mine != null && r.updatedAt >= stamp(mine) -> { merged.remove(r.key); changed = true }
                incoming != null && newer && !deletedHere -> { merged[r.key] = incoming.copy(owner = uid); changed = true }
            }
        }

        // Los pedidos sin dueño (de antes de iniciar sesión) pasan a ser de esta cuenta
        merged.entries.filter { it.value.owner == null }.forEach { it.setValue(it.value.copy(owner = uid)); changed = true }

        val uploads = merged.values.filter { it.owner == uid }.filter { o ->
            val there = remoteByKey[key(o)]
            there == null || stamp(o) > there.updatedAt || there.deleted
        }.map { CloudOrder(key(it), encode(it), stamp(it), deleted = false) }
        val deletions = tombstones.filter { (k, at) -> remoteByKey[k]?.let { !it.deleted && at >= it.updatedAt } ?: true }
            .map { (k, at) -> CloudOrder(k, null, at, deleted = true) }

        return Result(merged.values.sortedByDescending { it.date }, uploads + deletions, changed)
    }
}
