import Foundation
import Observation

struct ShoppingList: Codable, Identifiable, Hashable {
    var id = UUID()
    var name: String
    /// SKU → cantidad
    var items: [String: Int] = [:]
    var updated = Date()

    var products: [(product: Product, qty: Int)] {
        items.compactMap { sku, qty in Catalog.shared.product(sku: sku).map { ($0, qty) } }
            .sorted { $0.product.name < $1.product.name }
    }
    var total: Int { products.reduce(0) { $0 + $1.product.price * $1.qty } }
}

/// Listas de compra guardadas en el teléfono.
@Observable
final class ShoppingLists {
    private(set) var lists: [ShoppingList] { didSet { save() } }
    private static let key = "listas"
    private let store: PersistencePort

    init(store: PersistencePort = Ports.persistence) {
        self.store = store
        lists = store.load([ShoppingList].self, key: Self.key) ?? []
    }

    @discardableResult
    func create(_ name: String, items: [String: Int] = [:]) -> ShoppingList {
        var list = ShoppingList(name: name.trimmingCharacters(in: .whitespaces))
        list.items = items.filter { $0.value > 0 }
        lists.insert(list, at: 0)
        return list
    }

    func add(_ sku: String, qty: Int = 1, to listID: UUID) {
        guard qty > 0, let i = lists.firstIndex(where: { $0.id == listID }) else { return }
        lists[i].items[sku, default: 0] += qty
        lists[i].updated = .now
    }

    func remove(_ sku: String, from listID: UUID) {
        guard let i = lists.firstIndex(where: { $0.id == listID }) else { return }
        lists[i].items[sku] = nil
        lists[i].updated = .now
    }

    func delete(_ listID: UUID) { lists.removeAll { $0.id == listID } }

    func rename(_ listID: UUID, to name: String) {
        let n = name.trimmingCharacters(in: .whitespaces)
        guard !n.isEmpty, let i = lists.firstIndex(where: { $0.id == listID }) else { return }
        lists[i].name = n
        lists[i].updated = .now
    }

    func list(_ id: UUID) -> ShoppingList? { lists.first { $0.id == id } }

    private func save() { store.save(lists, key: Self.key) }
}
