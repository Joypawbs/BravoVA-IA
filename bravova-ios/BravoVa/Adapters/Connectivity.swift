import Foundation
import Network
import Observation

/// ¿Hay internet? Lo dice el sistema (NWPathMonitor) y cambia en vivo. Se usa para guardar un
/// pedido como "Esperando conexión" y confirmarlo solo en cuanto vuelve la red.
@MainActor
@Observable
final class Connectivity {
    static let shared = Connectivity()

    private(set) var isOnline = true
    private let monitor = NWPathMonitor()

    private init() {
        monitor.pathUpdateHandler = { [weak self] path in
            let online = path.status == .satisfied
            Task { @MainActor in self?.isOnline = online }
        }
        monitor.start(queue: DispatchQueue(label: "bravova.conexion"))
    }
}
