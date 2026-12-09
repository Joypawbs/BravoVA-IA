package com.aistudio.bravova.app

import com.aistudio.bravova.domain.OrderCloudPort
import com.aistudio.bravova.domain.OrderHistory
import com.aistudio.bravova.domain.OrderSync
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Sincroniza los pedidos con la nube de la cuenta: baja lo de la nube, lo mezcla con lo del
 * teléfono y sube lo que falte. Con la misma cuenta, iOS y Android ven los mismos pedidos y puntos.
 */
class OrderCloudSync(private val orders: OrderHistory, private val cloud: OrderCloudPort) {
    private val lock = Mutex()

    /** La revisión de los pedidos que ya está en la nube (-1 = todavía no se sincronizó) */
    private var syncedRevision = -1

    /** Si todo lo de este teléfono ya está en la nube (para no perder nada al cerrar sesión) */
    val isUpToDate: Boolean get() = syncedRevision == orders.revision && orders.pendingDeletions.isEmpty()

    suspend fun sync(uid: String): Boolean = lock.withLock {
        val revision = orders.revision
        val remote = cloud.fetch(uid) ?: return false
        val result = OrderSync.merge(uid, orders.orders.toList(), orders.pendingDeletions, remote)
        orders.apply(result)
        val pushed = result.push.isEmpty() || cloud.push(uid, result.push)
        if (pushed) {
            orders.forgetDeletions(result.push.filter { it.deleted }.map { it.key })
            syncedRevision = revision
        }
        pushed
    }

    /** Al cerrar sesión: si todo está en la nube, los pedidos de la cuenta salen del teléfono */
    fun signedOut(uid: String) {
        if (isUpToDate) orders.forget(uid)
        syncedRevision = -1
    }
}
