import Foundation

/// Sincroniza los pedidos con la nube de la cuenta: baja lo de la nube, lo mezcla con lo del
/// teléfono y sube lo que falte. Con la misma cuenta, iOS y Android ven los mismos pedidos y puntos.
@MainActor
final class OrderCloudSync {
    private let orders: OrderHistory
    private let cloud: OrderCloudPort
    private var running = false
    /// La revisión de los pedidos que ya está en la nube (-1 = todavía no se sincronizó)
    private var syncedRevision = -1
    private var generation = 0

    init(orders: OrderHistory, cloud: OrderCloudPort) {
        self.orders = orders
        self.cloud = cloud
    }

    /// Si todo lo de este teléfono ya está en la nube (para no perder nada al cerrar sesión)
    var isUpToDate: Bool { syncedRevision == orders.revision && orders.pendingDeletions.isEmpty }

    @discardableResult
    func sync(uid: String) async -> Bool {
        // Una a la vez: los cambios que lleguen mientras tanto se suben en la siguiente
        guard !running else { return false }
        running = true
        defer { running = false }
        let startGeneration = generation
        let revision = orders.revision
        guard let remote = await cloud.fetch(uid: uid), generation == startGeneration else { return false }
        let result = OrderSync.merge(uid: uid, local: orders.orders, tombstones: orders.pendingDeletions, remote: remote)
        orders.apply(result)
        let pushed = result.push.isEmpty ? true : await cloud.push(uid: uid, orders: result.push)
        guard generation == startGeneration else { return false }
        if pushed {
            orders.forgetDeletions(result.push.filter(\.deleted).map(\.key))
            syncedRevision = revision
        }
        return pushed
    }

    /// Al cerrar sesión: si todo está en la nube, los pedidos de la cuenta salen del teléfono
    func signedOut(uid: String) {
        generation += 1
        if isUpToDate { orders.forget(uid: uid) }
        syncedRevision = -1
    }
}

/// Lo que dispara una sincronización: otra cuenta, la conexión o un cambio en los pedidos
struct CloudSyncTrigger: Equatable {
    let uid: String?
    let online: Bool?
    let revision: Int
}
