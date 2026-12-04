package com.aistudio.bravova.dev.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.aistudio.bravova.dev.domain.Change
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
import com.aistudio.bravova.domain.Product
import com.aistudio.bravova.domain.RemoteContent
import com.aistudio.bravova.domain.patched
import java.time.Instant

/** Cómo está la conexión con lo publicado */
sealed interface Connection {
    data object Loading : Connection
    data object Ready : Connection
    /** Repositorio listo pero sin nada publicado todavía */
    data object NothingPublished : Connection
    data class Failed(val error: CloudError) : Connection
}

sealed interface PublishState {
    data object Idle : PublishState
    data object Publishing : PublishState
    data class Done(val revision: Int) : PublishState
    data class Failed(val error: CloudError) : PublishState
}

/**
 * Estado de BravDev, igual que en iOS. Se edita un borrador (guardado en este teléfono, sobrevive a
 * cerrar la app) y se publica de una vez como una revisión nueva en la nube.
 */
class DevStore(
    val catalog: DevCatalog,
    private val cloud: Cloud,
    private val vault: TokenStore,
    private val disk: DraftDisk,
    private val clock: () -> Instant = Instant::now,
) {
    private var publishedState by mutableStateOf(disk.load(BASE_KEY) ?: RemoteContent.EMPTY)
    private var draftState by mutableStateOf(disk.load(DRAFT_KEY) ?: publishedState)

    /** Última revisión publicada que se conoce (guardada: es la base del borrador) */
    var published: RemoteContent
        get() = publishedState
        private set(value) {
            publishedState = value
            disk.save(BASE_KEY, value)
        }

    var draft: RemoteContent
        get() = draftState
        private set(value) {
            draftState = value
            disk.save(DRAFT_KEY, value)
        }

    private var publishedSha: String? = null
    var connection by mutableStateOf<Connection>(Connection.Loading)
        private set
    var publishState by mutableStateOf<PublishState>(PublishState.Idle)
        private set
    var hasToken by mutableStateOf(vault.token != null)
        private set

    val token: String? get() = vault.token
    val changes: List<Change> get() = Drafting.changes(draft, published, catalog)

    // Productos

    /** El producto como quedará al publicar el borrador */
    fun current(product: Product): Product = product.patched(draft.products[product.sku])
    fun isHidden(sku: String): Boolean = draft.products[sku]?.hidden == true
    fun isEdited(sku: String): Boolean = draft.products[sku] != published.products[sku]
    fun hasPatch(sku: String): Boolean = sku in draft.products

    fun update(sku: String, form: ProductForm) {
        catalog.base(sku)?.let { draft = Drafting.update(draft, it, form) }
    }

    fun reset(sku: String) {
        draft = Drafting.reset(draft, sku)
    }

    // Tienda

    fun setNotice(notice: RemoteContent.Notice?) {
        draft = draft.copy(notice = notice)
    }

    /** Envío del borrador para una tienda (null = "se confirma al entregar") */
    fun deliveryFee(shop: Shop): Int? = draft.deliveryFee(shop.key)

    fun setDeliveryFee(shop: Shop, fee: Int?) {
        draft = Drafting.withDeliveryFee(draft, shop, fee)
    }

    fun discardChanges() {
        draft = published
    }

    // Nube

    /** Lee lo publicado. Si el borrador partía de una revisión vieja, se conservan las ediciones de aquí */
    suspend fun reload() {
        connection = Connection.Loading
        connection = try {
            val snapshot = cloud.read(vault.token)
            adopt(snapshot ?: Snapshot(RemoteContent.EMPTY, null))
            if (snapshot == null) Connection.NothingPublished else Connection.Ready
        } catch (failure: CloudFailure) {
            Connection.Failed(failure.error)
        }
    }

    private fun adopt(snapshot: Snapshot) {
        val next = Drafting.adopt(draft, published, snapshot.content)
        published = snapshot.content
        publishedSha = snapshot.sha
        draft = next
    }

    suspend fun publish() {
        val token = vault.token ?: return run { publishState = PublishState.Failed(CloudError.NoToken) }
        val next = Drafting.nextRevision(draft, published, catalog.knownSkus, clock()) ?: return
        publishState = PublishState.Publishing
        try {
            publishedSha = cloud.write(next, publishedSha, token)
            published = next
            draft = next
            connection = Connection.Ready
            publishState = PublishState.Done(next.revision)
        } catch (failure: CloudFailure) {
            publishState = PublishState.Failed(failure.error)
            if (failure.error == CloudError.Conflict) reload()
        }
    }

    // Token

    /** Guarda el token y comprueba que pueda publicar. null = listo */
    suspend fun saveToken(token: String): CloudError? {
        vault.save(token)
        val saved = vault.token
        hasToken = saved != null
        saved ?: return CloudError.NoToken
        return try {
            cloud.checkAccess(saved)
            reload()
            null
        } catch (failure: CloudFailure) {
            failure.error
        }
    }

    fun removeToken() {
        vault.remove()
        hasToken = false
    }

    private companion object {
        const val DRAFT_KEY = "bravdev.borrador"
        const val BASE_KEY = "bravdev.publicado"
    }
}
