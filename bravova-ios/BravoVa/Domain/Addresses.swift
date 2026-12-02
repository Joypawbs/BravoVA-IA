import Foundation
import Observation

/// Punto exacto de entrega marcado en el mapa
struct DeliveryPoint: Codable, Hashable {
    let latitude: Double
    let longitude: Double
}

/// Dirección guardada ("Casa", "Trabajo") con su referencia y, si se marcó, el punto en el mapa
struct SavedAddress: Codable, Identifiable, Hashable {
    var id = UUID()
    var name: String
    var text: String
    var reference = ""
    var point: DeliveryPoint?

    var title: String { name.isBlank ? "Dirección" : name }
}

/// Direcciones de entrega guardadas en el teléfono. Cada pedido dice a cuál va: nunca se
/// manda en silencio a la primera que se guardó.
@Observable
final class SavedAddresses {
    private(set) var all: [SavedAddress] { didSet { save() } }
    /// La que se propone al confirmar (la última usada)
    private(set) var preferredID: UUID? { didSet { store.set(preferredID?.uuidString, forKey: Self.preferredKey) } }

    private static let key = "direcciones"
    private static let preferredKey = "direcciones.preferida"
    /// Donde la 4.2 guardaba una sola dirección escrita
    private static let legacyKey = "entrega.direccion"
    private let store: PersistencePort

    init(store: PersistencePort = Ports.persistence) {
        self.store = store
        var saved = store.load([SavedAddress].self, key: Self.key) ?? []
        // La dirección escrita en versiones anteriores pasa a ser la primera guardada
        if saved.isEmpty, let old = store.object(forKey: Self.legacyKey) as? String, !old.isBlank {
            saved = [SavedAddress(name: "Mi dirección", text: old.trimmingCharacters(in: .whitespacesAndNewlines))]
        }
        all = saved
        let preferred = (store.object(forKey: Self.preferredKey) as? String).flatMap(UUID.init(uuidString:))
        preferredID = saved.contains { $0.id == preferred } ? preferred : saved.first?.id
        if !saved.isEmpty { save() }
    }

    var preferred: SavedAddress? { all.first { $0.id == preferredID } ?? all.first }

    func address(_ id: UUID?) -> SavedAddress? { all.first { $0.id == id } }

    /// Guarda una nueva o los cambios de una existente
    func upsert(_ address: SavedAddress) {
        var clean = address
        clean.name = clean.name.trimmingCharacters(in: .whitespacesAndNewlines)
        clean.text = clean.text.trimmingCharacters(in: .whitespacesAndNewlines)
        clean.reference = clean.reference.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.text.isEmpty else { return }
        if let i = all.firstIndex(where: { $0.id == clean.id }) { all[i] = clean } else { all.append(clean) }
        if preferredID == nil { preferredID = clean.id }
    }

    func remove(_ id: UUID) {
        all.removeAll { $0.id == id }
        if preferredID == id { preferredID = all.first?.id }
    }

    func prefer(_ id: UUID) { if all.contains(where: { $0.id == id }) { preferredID = id } }

    private func save() { store.save(all, key: Self.key) }
}
