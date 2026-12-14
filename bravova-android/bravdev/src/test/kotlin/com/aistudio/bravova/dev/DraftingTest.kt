package com.aistudio.bravova.dev

import com.aistudio.bravova.dev.app.Connection
import com.aistudio.bravova.dev.app.DevStore
import com.aistudio.bravova.dev.app.PublishState
import com.aistudio.bravova.dev.domain.ChangeKind
import com.aistudio.bravova.dev.domain.Cloud
import com.aistudio.bravova.dev.domain.CloudError
import com.aistudio.bravova.dev.domain.CloudFailure
import com.aistudio.bravova.dev.domain.DevCatalog
import com.aistudio.bravova.dev.domain.DraftDisk
import com.aistudio.bravova.dev.domain.Drafting
import com.aistudio.bravova.dev.domain.ProductForm
import com.aistudio.bravova.dev.domain.Shop
import com.aistudio.bravova.dev.domain.Snapshot
import com.aistudio.bravova.dev.domain.TokenStore
import com.aistudio.bravova.domain.CatalogFile
import com.aistudio.bravova.domain.Product
import com.aistudio.bravova.domain.RemoteContent
import com.aistudio.bravova.domain.isPricedPerPound
import com.aistudio.bravova.domain.weighedByDefault
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Reglas del borrador y de la publicación de BravDev, con el catálogo real de la app */
class DraftingTest {
    private val catalog = DevCatalog(
        javaClass.classLoader!!.getResourceAsStream("catalogo.json")!!.bufferedReader().use {
            Json { ignoreUnknownKeys = true }.decodeFromString<CatalogFile>(it.readText())
        },
    )
    private val product: Product = catalog.bravo.first { !it.isPricedPerPound }
    private val pound: Product = catalog.bravo.first { it.isPricedPerPound }
    private fun form(p: Product) = ProductForm(p.price, p.name, p.badge, hidden = false, byWeight = p.weighedByDefault)

    @Test fun `el catálogo trae las dos tiendas`() {
        assertTrue(catalog.bravo.isNotEmpty() && catalog.arca.isNotEmpty())
        assertTrue(catalog.knownBadges.size <= 8)
    }

    @Test fun `sin cambios no se guarda nada`() {
        assertNull(Drafting.patch(product, form(product)))
        assertNull(Drafting.patch(product, form(product).copy(name = "  ${product.name} ")))
        // La venta por libra igual a la del pasillo no cuenta como cambio
        assertNull(Drafting.patch(pound, form(pound)))
    }

    @Test fun `solo se guarda lo que cambia`() {
        val patch = Drafting.patch(product, form(product).copy(price = product.price + 10, hidden = true))!!
        assertEquals(product.price + 10, patch.price)
        assertEquals(true, patch.hidden)
        assertNull(patch.name)
        assertNull(patch.byWeight)
        assertEquals(!pound.weighedByDefault, Drafting.patch(pound, form(pound).copy(byWeight = !pound.weighedByDefault))!!.byWeight)
    }

    @Test fun `el envío se limita al tope y vacío lo quita`() {
        val withFee = Drafting.withDeliveryFee(RemoteContent.EMPTY, Shop.BRAVO, 99_999)
        assertEquals(RemoteContent.MAX_DELIVERY_FEE, withFee.deliveryFee("bravo"))
        assertNull(Drafting.withDeliveryFee(withFee, Shop.BRAVO, null).deliveryFees)
    }

    @Test fun `los cambios se cuentan en palabras`() {
        val draft = Drafting.update(RemoteContent.EMPTY, product, form(product).copy(price = product.price + 5))
            .copy(notice = RemoteContent.Notice("Cerrado el lunes", "", active = true))
            .let { Drafting.withDeliveryFee(it, Shop.ARCA, 0) }
        val changes = Drafting.changes(draft, RemoteContent.EMPTY, catalog)
        assertEquals(listOf(ChangeKind.NOTICE, ChangeKind.DELIVERY, ChangeKind.PRODUCT), changes.map { it.kind })
        assertEquals("«Cerrado el lunes»", changes[0].detail)
        assertEquals("se confirma al entregar → gratis", changes[1].detail)
        assertTrue(changes[2].detail.contains("→"))
    }

    @Test fun `lo publicado por otro se conserva y lo mío va encima`() {
        val mine = Drafting.update(RemoteContent.EMPTY, product, form(product).copy(price = 1))
        val theirs = RemoteContent(revision = 4, products = mapOf(pound.sku to RemoteContent.ProductPatch(price = 2)))
        val merged = Drafting.adopt(mine, RemoteContent.EMPTY, theirs)
        assertEquals(1, merged.products[product.sku]?.price)
        assertEquals(2, merged.products[pound.sku]?.price)
        assertEquals(4, merged.revision)
    }

    @Test fun `el JSON se lee desde iOS`() {
        val next = Drafting.nextRevision(
            Drafting.update(RemoteContent.EMPTY, product, form(product).copy(price = 7)),
            RemoteContent.EMPTY, catalog.knownSkus, Instant.parse("2026-12-04T15:30:12.345Z"),
        )!!
        val text = next.encodedForCloud()
        val keys = Json.parseToJsonElement(text).jsonObject.keys
        // Swift exige estas claves (no usa los valores por defecto al leer)
        assertTrue(keys.containsAll(listOf("schema", "revision", "updatedAt", "products")))
        assertEquals("2026-12-04T15:30:12Z", next.updatedAt)
        assertEquals(1, next.revision)
        // Y la app de Android lo vuelve a leer igual
        assertEquals(next, RemoteContent.json.decodeFromString<RemoteContent>(text))
        // Aun vacío lleva products
        assertTrue(Json.parseToJsonElement(RemoteContent.EMPTY.encodedForCloud()).jsonObject.containsKey("products"))
    }

    @Test fun `hace cuánto se publicó`() {
        val now = Instant.parse("2026-12-04T12:00:00Z")
        assertEquals("Hace un momento", Drafting.relative("2026-12-04T11:59:40Z", now))
        assertEquals("Hace 5 minutos", Drafting.relative("2026-12-04T11:55:00Z", now))
        assertEquals("Hace 1 hora", Drafting.relative("2026-12-04T11:00:00Z", now))
        assertEquals("Ayer", Drafting.relative("2026-12-03T10:00:00Z", now))
        assertNull(Drafting.relative("", now))
    }

    // Estado completo con una nube de mentira (nunca se toca el repositorio de datos real)

    private class FakeCloud(var remote: Snapshot?, var conflict: Boolean = false) : Cloud {
        var writes = 0
        override suspend fun read(token: String?) = remote
        override suspend fun write(content: RemoteContent, replacing: String?, token: String): String {
            if (conflict) throw CloudFailure(CloudError.Conflict)
            writes++
            remote = Snapshot(content, "sha$writes")
            return "sha$writes"
        }
        override suspend fun checkAccess(token: String) = Unit
    }

    private class MemoryVault(override var token: String?) : TokenStore {
        override fun save(token: String) { this.token = token.trim().ifEmpty { null } }
        override fun remove() { token = null }
    }

    private class MemoryDisk : DraftDisk {
        val saved = mutableMapOf<String, RemoteContent>()
        override fun load(key: String) = saved[key]
        override fun save(key: String, content: RemoteContent) { saved[key] = content }
    }

    @Test fun `publicar sube la revisión siguiente y deja todo publicado`() = runBlocking {
        val cloud = FakeCloud(Snapshot(RemoteContent(revision = 3, updatedAt = "2026-12-01T00:00:00Z"), "sha0"))
        val store = DevStore(catalog, cloud, MemoryVault("token"), MemoryDisk()) { Instant.parse("2026-12-04T00:00:00Z") }
        store.reload()
        assertEquals(Connection.Ready, store.connection)
        store.update(product.sku, form(product).copy(price = 9))
        assertEquals(1, store.changes.size)
        store.publish()
        assertEquals(PublishState.Done(4), store.publishState)
        assertEquals(0, store.changes.size)
        assertEquals(9, cloud.remote!!.content.products[product.sku]?.price)
    }

    @Test fun `sin token no publica y con conflicto recarga`() = runBlocking {
        val cloud = FakeCloud(null)
        val vault = MemoryVault(null)
        val store = DevStore(catalog, cloud, vault, MemoryDisk())
        store.update(product.sku, form(product).copy(price = 9))
        store.publish()
        assertEquals(PublishState.Failed(CloudError.NoToken), store.publishState)
        vault.token = "token"
        cloud.conflict = true
        store.publish()
        assertEquals(PublishState.Failed(CloudError.Conflict), store.publishState)
        assertEquals(Connection.NothingPublished, store.connection)
        // El cambio sigue en el borrador
        assertNotNull(store.draft.products[product.sku])
        assertEquals(0, cloud.writes)
    }

    @Test fun `la etiqueta vacía borra la etiqueta del catálogo sin descartarse`() {
        val content = RemoteContent(
            revision = 1,
            products = mapOf(product.sku to RemoteContent.ProductPatch(badge = "")),
        )
        val validated = content.validated(catalog.knownSkus)!!
        assertEquals("", validated.products[product.sku]?.badge)
    }
}
