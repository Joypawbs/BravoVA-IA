import Foundation
import Observation

struct ShoppingList: Codable, Identifiable, Hashable {
    var id = UUID()
    var name: String
    /// SKU → unidades o libras (las listas de antes, en enteros, se leen igual)
    var items: [String: Double] = [:]
    var updated = Date()

    var products: [CartLine] {
        items.compactMap { sku, qty in
            Catalog.shared.availableProduct(sku: sku).map { CartLine(product: $0, amount: $0.saleUnit.normalized(qty), note: "") }
        }
        .sorted { $0.product.name < $1.product.name }
    }
    var total: Int { products.reduce(0) { $0 + $1.total } }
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
    func create(_ name: String, items: [String: Double] = [:]) -> ShoppingList {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        var list = ShoppingList(name: trimmed.isEmpty ? "Mi lista" : trimmed)
        list.items = items.reduce(into: [:]) { acc, entry in
            guard entry.value > 0 else { return }
            let sale = Catalog.shared.product(sku: entry.key)?.saleUnit ?? .piece
            let normalized = sale.normalized(entry.value)
            if normalized > 0 { acc[entry.key] = normalized }
        }
        lists.insert(list, at: 0)
        return list
    }

    func add(_ sku: String, qty: Double = 1, to listID: UUID) {
        guard qty > 0, let i = lists.firstIndex(where: { $0.id == listID }) else { return }
        let sale = Catalog.shared.product(sku: sku)?.saleUnit ?? .piece
        let next = sale.normalized(lists[i].items[sku, default: 0] + qty)
        guard next > 0 else { return }
        lists[i].items[sku] = next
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
