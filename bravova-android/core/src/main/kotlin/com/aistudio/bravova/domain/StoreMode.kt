package com.aistudio.bravova.domain

/** Las dos tiendas. Los colores y logos están en ui/kit/Brand.kt (el dominio no sabe de pantallas). */
enum class StoreMode(val raw: String) {
    BRAVO("bravo"), ARCA("arca");

    /** Todo lo que distingue a una tienda, en un solo lugar (sin condicionales repartidos) */
    data class Profile(
        val title: String,
        val shortName: String,
        val subtitle: String,
        val skuPrefix: String,
        val searchPrompt: String,
        val braviaTitle: String,
        val braviaPitch: String,
    )

    val profile: Profile get() = profiles.getValue(this)
    val title: String get() = profile.title
    val subtitle: String get() = profile.subtitle
    val skuPrefix: String get() = profile.skuPrefix

    companion object {
        private val profiles = mapOf(
            BRAVO to Profile(
                "Supermercados Bravo", "Bravo", "Los expertos en vender barato", "BRV",
                "Buscar productos o marcas", "Compra con Bravo IA", "Pídele recetas o una compra con tu presupuesto.",
            ),
            ARCA to Profile(
                "El Arca Petshop", "El Arca", "Nutrición y cuidado de mascotas", "ARC",
                "Buscar productos o mascotas", "Asesoría con Bravo IA", "Pregunta por alimento y cuidado de tu mascota.",
            ),
        )

        /** Tienda guardada como texto en pedidos y conversaciones ("bravo"/"arca") */
        fun named(raw: String): StoreMode = entries.firstOrNull { it.raw == raw } ?: BRAVO

        /** Tienda a la que pertenece un SKU ("ARC-012" → El Arca) */
        fun owning(sku: String): StoreMode = entries.firstOrNull { sku.startsWith(it.skuPrefix) } ?: BRAVO
    }
}
