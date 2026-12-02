import Foundation
import Observation

/// Carrito: cantidades por SKU, guardadas en el dispositivo. Precios y totales salen siempre
/// del catálogo, nunca se guardan aparte.
@Observable
final class Cart {
    private(set) var quantities: [String: Int] {
        didSet { save() }
    }

    private static let key = "carrito"
    private let store: PersistencePort

    init(store: PersistencePort = Ports.persistence) {
        self.store = store
        let saved = store.load([String: Int].self, key: Self.key) ?? [:]
        quantities = saved.filter { $0.value > 0 && Catalog.shared.product(sku: $0.key) != nil }
    }

    func quantity(_ sku: String) -> Int { quantities[sku] ?? 0 }

    func change(_ sku: String, by delta: Int) {
        let next = max(0, min(99, quantity(sku) + delta))
        quantities[sku] = next == 0 ? nil : next
    }

    func set(_ sku: String, to qty: Int) {
        quantities[sku] = qty <= 0 ? nil : min(99, qty)
    }

    /// Cada tienda tiene su parte del carrito: un pedido de Bravo nunca lleva productos de El Arca
    func clear(_ store: StoreMode) {
        quantities = quantities.filter { StoreMode.owning(sku: $0.key) != store }
    }

    /// Líneas de una tienda con su producto, en orden estable (por nombre).
    func lines(_ store: StoreMode) -> [(product: Product, qty: Int)] {
        quantities.filter { StoreMode.owning(sku: $0.key) == store }
            .compactMap { sku, qty in Catalog.shared.product(sku: sku).map { ($0, qty) } }
            .sorted { $0.product.name < $1.product.name }
    }

    func quantities(_ store: StoreMode) -> [String: Int] {
        quantities.filter { StoreMode.owning(sku: $0.key) == store }
    }

    func itemCount(_ store: StoreMode) -> Int {
        quantities.filter { StoreMode.owning(sku: $0.key) == store }.values.reduce(0, +)
    }

    func subtotal(_ store: StoreMode) -> Int { lines(store).reduce(0) { $0 + $1.product.price * $1.qty } }

    /// La otra tienda, si tiene productos esperando en el carrito
    func otherStoreWithItems(than store: StoreMode) -> (store: StoreMode, count: Int)? {
        StoreMode.allCases.filter { $0 != store }.map { ($0, itemCount($0)) }.first { $0.1 > 0 }
    }

    private func save() { store.save(quantities, key: Self.key) }
}
