package com.aistudio.bravova.domain

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import java.util.UUID

/** Punto exacto de entrega marcado en el mapa */
@Serializable
data class DeliveryPoint(val latitude: Double, val longitude: Double)

/** Dirección guardada ("Casa", "Trabajo") con su referencia y, si se marcó, el punto en el mapa */
@Serializable
data class SavedAddress(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val text: String,
    val reference: String = "",
    val point: DeliveryPoint? = null,
) {
    val title: String get() = name.ifBlank { "Dirección" }
}

/**
 * Direcciones de entrega guardadas en el teléfono. Cada pedido dice a cuál va: nunca se manda en
 * silencio a la primera que se guardó.
 */
class SavedAddresses(private val store: PersistencePort = Ports.persistence) {
    val all = mutableStateListOf<SavedAddress>().apply { addAll(store.load<List<SavedAddress>>(KEY).orEmpty()) }

    /** La que se propone al confirmar (la última usada) */
    var preferredId: String? by mutableStateOf(
        store.string(PREFERRED_KEY)?.takeIf { id -> all.any { it.id == id } } ?: all.firstOrNull()?.id,
    )
        private set

    val preferred: SavedAddress? get() = all.firstOrNull { it.id == preferredId } ?: all.firstOrNull()

    fun address(id: String?): SavedAddress? = all.firstOrNull { it.id == id }

    /** Guarda una nueva o los cambios de una existente */
    fun upsert(address: SavedAddress) {
        val clean = address.copy(name = address.name.trim(), text = address.text.trim(), reference = address.reference.trim())
        if (clean.text.isEmpty()) return
        val i = all.indexOfFirst { it.id == clean.id }
        if (i >= 0) all[i] = clean else all.add(clean)
        if (preferredId == null) setPreferred(clean.id)
        save()
    }

    fun remove(id: String) {
        all.removeAll { it.id == id }
        if (preferredId == id) setPreferred(all.firstOrNull()?.id)
        save()
    }

    fun prefer(id: String) {
        if (all.any { it.id == id }) setPreferred(id)
    }

    private fun setPreferred(id: String?) {
        preferredId = id
        store.setString(PREFERRED_KEY, id)
    }

    private fun save() = store.save<List<SavedAddress>>(all.toList(), KEY)

    private companion object {
        const val KEY = "direcciones"
        const val PREFERRED_KEY = "direcciones.preferida"
    }
}
