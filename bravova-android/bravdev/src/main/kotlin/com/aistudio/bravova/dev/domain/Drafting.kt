package com.aistudio.bravova.dev.domain

import com.aistudio.bravova.domain.CatalogFile
import com.aistudio.bravova.domain.Product
import com.aistudio.bravova.domain.RemoteContent
import com.aistudio.bravova.domain.SaleUnit
import com.aistudio.bravova.domain.isPricedPerPound
import com.aistudio.bravova.domain.patched
import com.aistudio.bravova.domain.saleUnit
import com.aistudio.bravova.domain.weighedByDefault
import com.aistudio.bravova.ui.kit.Money
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Las dos tiendas de BravoVa */
enum class Shop(val key: String, val title: String, val shortName: String) {
    BRAVO("bravo", "Supermercados Bravo", "Bravo"),
    ARCA("arca", "El Arca Petshop", "El Arca"),
}

/** El catálogo que trae la app (el mismo catalogo.json de iOS): la base de todos los cambios */
class DevCatalog(file: CatalogFile?) {
    val bravo: List<Product> = file?.bravoProducts.orEmpty()
    val arca: List<Product> = file?.arcaProducts.orEmpty()
    private val bySku: Map<String, Product> = (bravo + arca).associateBy { it.sku }
    val knownSkus: Set<String> get() = bySku.keys

    /** Las 8 etiquetas que más usa el catálogo (las demás se escriben a mano) */
    val knownBadges: List<String> = (bravo + arca).map { it.badge }.filter { it.isNotEmpty() }
        .groupingBy { it }.eachCount().entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .take(8).map { it.key }

    fun products(shop: Shop): List<Product> = if (shop == Shop.BRAVO) bravo else arca
    fun base(sku: String): Product? = bySku[sku]
}

/** Qué tipo de cambio es (la pantalla le pone su ícono) */
enum class ChangeKind { NOTICE, DELIVERY, PRODUCT, HIDDEN }

/** Un cambio pendiente de publicar, contado en palabras */
data class Change(val id: String, val title: String, val detail: String, val kind: ChangeKind)

/** Lo que se escribe en la ficha de un producto */
data class ProductForm(val price: Int, val name: String, val badge: String, val hidden: Boolean, val byWeight: Boolean)

/**
 * Las reglas del borrador, sin pantallas ni nube: igual que DevStore de iOS. Todo devuelve un
 * RemoteContent nuevo; nada se cambia en el lugar.
 */
object Drafting {
    /**
     * Guarda solo lo que difiere del catálogo de la app (lo demás queda como viene). La venta por
     * libra se guarda solo si cambia lo que el pasillo ya decide. null = sin cambios.
     */
    fun patch(base: Product, form: ProductForm): RemoteContent.ProductPatch? {
        val name = form.name.trim()
        val badge = form.badge.trim()
        val patch = RemoteContent.ProductPatch(
            price = form.price.takeIf { it != base.price },
            name = name.takeIf { it != base.name && it.isNotEmpty() },
            badge = badge.takeIf { it != base.badge },
            hidden = true.takeIf { form.hidden },
            byWeight = form.byWeight.takeIf { base.isPricedPerPound && it != base.weighedByDefault },
        )
        return patch.takeUnless { it.isEmpty }
    }

    fun update(draft: RemoteContent, base: Product, form: ProductForm): RemoteContent =
        withPatch(draft, base.sku, patch(base, form))

    fun reset(draft: RemoteContent, sku: String): RemoteContent = withPatch(draft, sku, null)

    private fun withPatch(draft: RemoteContent, sku: String, patch: RemoteContent.ProductPatch?): RemoteContent =
        draft.copy(products = patch?.let { draft.products + (sku to it) } ?: (draft.products - sku))

    /** Envío de una tienda (null = "se confirma al entregar"), dentro del tope */
    fun withDeliveryFee(draft: RemoteContent, shop: Shop, fee: Int?): RemoteContent {
        val fees = draft.deliveryFees.orEmpty() - shop.key +
            listOfNotNull(fee?.let { shop.key to it.coerceIn(0, RemoteContent.MAX_DELIVERY_FEE) })
        return draft.copy(deliveryFees = fees.ifEmpty { null })
    }

    /**
     * Toma lo publicado como base nueva y vuelve a poner encima lo que se editó en este teléfono
     * (si otro publicó desde otro teléfono, no se pierde ni lo suyo ni lo tuyo).
     */
    fun adopt(draft: RemoteContent, published: RemoteContent, incoming: RemoteContent): RemoteContent {
        val edited = draft.products.filter { published.products[it.key] != it.value }
        val removed = published.products.keys.filter { it !in draft.products }
        return incoming.copy(
            notice = if (draft.notice != published.notice) draft.notice else incoming.notice,
            deliveryFees = if (draft.deliveryFees != published.deliveryFees) draft.deliveryFees else incoming.deliveryFees,
            products = incoming.products + edited - removed.toSet(),
        )
    }

    /** La revisión que se sube: validada, con número siguiente y la hora en ISO 8601 sin fracciones */
    fun nextRevision(draft: RemoteContent, published: RemoteContent, knownSkus: Set<String>, now: Instant): RemoteContent? =
        draft.validated(knownSkus)?.copy(
            revision = published.revision + 1,
            updatedAt = now.truncatedTo(ChronoUnit.SECONDS).toString(),
        )

    /** Lo que falta por publicar, en palabras */
    fun changes(draft: RemoteContent, published: RemoteContent, catalog: DevCatalog): List<Change> {
        val notice = listOfNotNull(
            Change("aviso", "Aviso de Inicio", noticeSummary(draft.notice), ChangeKind.NOTICE)
                .takeIf { draft.notice != published.notice },
        )
        val fees = Shop.entries.filter { draft.deliveryFee(it.key) != published.deliveryFee(it.key) }.map { shop ->
            Change(
                "envio.${shop.key}", "Envío de ${shop.shortName}",
                "${feeSummary(published.deliveryFee(shop.key))} → ${feeSummary(draft.deliveryFee(shop.key))}",
                ChangeKind.DELIVERY,
            )
        }
        val products = (draft.products.keys + published.products.keys).sorted()
            .filter { draft.products[it] != published.products[it] }
            .mapNotNull { sku ->
                val base = catalog.base(sku) ?: return@mapNotNull null
                val next = draft.products[sku]
                Change(
                    sku, base.patched(next).name, describe(base, published.products[sku], next),
                    if (next?.hidden == true) ChangeKind.HIDDEN else ChangeKind.PRODUCT,
                )
            }
        return notice + fees + products
    }

    private fun describe(base: Product, old: RemoteContent.ProductPatch?, new: RemoteContent.ProductPatch?): String {
        val before = base.patched(old)
        val after = base.patched(new)
        val wasHidden = old?.hidden == true
        val isHidden = new?.hidden == true
        val parts = listOfNotNull(
            "${Money.rd(before.price)} → ${Money.rd(after.price)}".takeIf { before.price != after.price },
            "nombre nuevo".takeIf { before.name != after.name },
            (if (after.badge.isEmpty()) "sin etiqueta" else "etiqueta «${after.badge}»").takeIf { before.badge != after.badge },
            (if (isHidden) "se oculta" else "vuelve a mostrarse").takeIf { wasHidden != isHidden },
            (if (after.saleUnit == SaleUnit.POUND) "por libra" else "por unidad").takeIf { before.saleUnit != after.saleUnit },
        )
        return parts.ifEmpty { listOf("vuelve al catálogo de la app") }.joinToString(" · ")
    }

    fun feeSummary(fee: Int?): String = fee?.let { if (it == 0) "gratis" else Money.rd(it) } ?: "se confirma al entregar"

    private fun noticeSummary(notice: RemoteContent.Notice?): String = notice?.let { n ->
        if (n.active) "«${n.title.ifEmpty { n.message }}»" else "oculto"
    } ?: "sin aviso"

    /** "Hace 5 minutos", "Ayer"… para la tarjeta de lo publicado. Fecha ilegible = null */
    fun relative(updatedAt: String, now: Instant): String? {
        val then = runCatching { Instant.parse(updatedAt) }.getOrNull() ?: return null
        val minutes = Duration.between(then, now).toMinutes().coerceAtLeast(0)
        val hours = minutes / 60
        val days = hours / 24
        return when {
            minutes < 1 -> "Hace un momento"
            minutes < 60 -> plural(minutes, "minuto")
            hours < 24 -> plural(hours, "hora")
            days == 1L -> "Ayer"
            else -> plural(days, "día")
        }
    }

    private fun plural(n: Long, word: String) = if (n == 1L) "Hace 1 $word" else "Hace $n ${word}s"
}
