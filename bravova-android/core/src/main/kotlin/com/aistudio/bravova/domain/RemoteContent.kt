package com.aistudio.bravova.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Lo que BravDev publica en la nube y BravoVa aplica sin reinstalar: un único JSON en el
 * repositorio de datos. Solo datos: precios, nombres, etiquetas, productos ocultos, venta por
 * libra, costo de envío y un aviso en Inicio. BravoVa solo lo lee; lo escribe BravDev (iOS o
 * Android). Este archivo se comparte con BravDev (bravdev/build.gradle.kts).
 */
@Serializable
data class RemoteContent(
    val schema: Int = CURRENT_SCHEMA,
    /** Sube en cada publicación: BravoVa solo aplica una revisión más nueva que la que tiene */
    val revision: Int,
    /** ISO 8601, tal como lo escribe BravDev */
    val updatedAt: String = "",
    val notice: Notice? = null,
    /** SKU → cambios sobre el catálogo que trae la app */
    val products: Map<String, ProductPatch> = emptyMap(),
    /** Costo del envío por tienda ("bravo", "arca") en RD$. Sin publicar = se confirma al entregar */
    val deliveryFees: Map<String, Int>? = null,
) {
    @Serializable
    data class Notice(val title: String, val message: String, val active: Boolean)

    /** Cambios de un producto. null = se queda como en el catálogo de la app. */
    @Serializable
    data class ProductPatch(
        val price: Int? = null,
        val name: String? = null,
        val badge: String? = null,
        /** Oculto en la tienda (sigue existiendo para los pedidos ya hechos) */
        val hidden: Boolean? = null,
        /** Se pide por peso (true) o por unidad (false). Solo cuenta en lo que tiene precio por libra */
        val byWeight: Boolean? = null,
    ) {
        val isEmpty: Boolean
            get() = price == null && name == null && badge == null && hidden != true && byWeight == null
    }

    /**
     * Descarta lo que no tiene sentido antes de usarlo: esquema desconocido, SKUs que no están en
     * el catálogo, precios no positivos o absurdos y textos vacíos. Nunca se aplica a ciegas.
     */
    fun validated(knownSkus: Set<String>): RemoteContent? {
        if (schema != CURRENT_SCHEMA || revision < 0) return null
        val cleanProducts = products.mapNotNull { (sku, raw) ->
            if (sku !in knownSkus) return@mapNotNull null
            val patch = raw.copy(
                price = raw.price?.takeIf { it in 1..1_000_000 },
                name = raw.name?.cleaned(80),
                badge = raw.badge?.let { it.cleaned(24) ?: "" },
                hidden = raw.hidden?.takeIf { it },
            )
            if (patch.isEmpty) null else sku to patch
        }.toMap()
        val cleanNotice = notice?.let { n ->
            val title = n.title.cleaned(60)
            val message = n.message.cleaned(240, multiline = true)
            if (title == null && message == null) null else Notice(title ?: "", message ?: "", n.active)
        }
        val fees = deliveryFees.orEmpty().filter { it.key in SHOPS && it.value in 0..MAX_DELIVERY_FEE }
        return copy(products = cleanProducts, notice = cleanNotice, deliveryFees = fees.ifEmpty { null })
    }

    /** Envío publicado para una tienda, si lo hay */
    fun deliveryFee(shop: String): Int? = deliveryFees?.get(shop)

    /**
     * El JSON que BravDev sube al repositorio de datos, legible por las apps de iOS y Android:
     * siempre con schema, revision, updatedAt y products (Swift los exige), y con las claves
     * ordenadas para que el historial del repositorio se lea bien.
     */
    fun encodedForCloud(): String = writer.encodeToString(serializer(), copy(products = products.toSortedMap()))

    companion object {
        const val CURRENT_SCHEMA = 1
        /** Tope razonable del envío (RD$) para no publicar un error de dedo */
        const val MAX_DELIVERY_FEE = 2_000
        /** Tiendas que pueden tener costo de envío */
        val SHOPS = setOf("bravo", "arca")
        val EMPTY = RemoteContent(revision = 0)

        /** Tolerante: lo que añada una BravDev más nueva se ignora y el resto se sigue aplicando */
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false; prettyPrint = true }

        /** Para escribir: incluye los valores por defecto (schema = 1, products vacío) y omite los nulos */
        private val writer = Json { encodeDefaults = true; explicitNulls = false; prettyPrint = true }
    }
}

/** Sin espacios sobrantes ni caracteres de control y con tope de largo; vacío → null */
private fun String.cleaned(max: Int, multiline: Boolean = false): String? =
    filter { !it.isISOControl() || (multiline && it == '\n') }.trim().takeIf { it.isNotEmpty() }?.take(max)

/** El producto con los cambios publicados desde BravDev (lo que no cambia se queda igual) */
fun Product.patched(patch: RemoteContent.ProductPatch?): Product = patch?.let {
    copy(
        name = it.name ?: name, price = it.price ?: price, badge = it.badge ?: badge,
        byWeight = it.byWeight ?: byWeight,
    )
} ?: this

/** Dónde vive el contenido publicado (repositorio de datos, separado del código). */
object CloudData {
    const val OWNER = "Joypawbs"
    const val REPO = "BravoVa-datos"
    const val BRANCH = "main"
    const val PATH = "contenido.json"

    /** Lectura pública y gratuita (la CDN de GitHub tarda unos minutos en refrescar) */
    const val RAW_URL = "https://raw.githubusercontent.com/$OWNER/$REPO/$BRANCH/$PATH"
}
