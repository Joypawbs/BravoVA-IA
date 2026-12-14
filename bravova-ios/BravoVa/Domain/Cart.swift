import Foundation
import Observation

/// Una línea del carrito con su producto (precios siempre del catálogo)
struct CartLine {
    let product: Product
    /// Unidades, o libras si el producto se vende por peso
    let amount: Double
    /// Lo que se le pide a quien prepara ("maduros", "sin grasa")
    let note: String

    var sale: SaleUnit { product.saleUnit }
    var total: Int { SaleUnit.total(price: product.price, amount: amount) }
    /// "3" o "1½ lb"
    var amountText: String { sale.format(amount) }
    /// "2 × Arroz" o "1½ lb · Yuca"
    var title: String { sale == .pound ? "\(amountText) · \(product.name)" : "\(amountText) × \(product.name)" }
}

/// Carrito: cantidades por SKU y notas para quien prepara, guardadas en el dispositivo.
/// Precios y totales salen siempre del catálogo, nunca se guardan aparte.
@Observable
final class Cart {
    /// SKU → unidades o libras (los carritos de antes, en enteros, se leen igual)
    private(set) var quantities: [String: Double] {
        didSet { save() }
    }
    /// SKU → nota para quien prepara
    private(set) var notes: [String: String] {
        didSet { store.save(notes, key: Self.notesKey) }
    }

    private static let key = "carrito"
    private static let notesKey = "carrito.notas"
    static let noteLimit = 120
    private let store: PersistencePort

    init(store: PersistencePort = Ports.persistence) {
        self.store = store
        let saved = store.load([String: Double].self, key: Self.key) ?? [:]
        let initialQuantities = saved.filter { $0.value > 0 }
        quantities = initialQuantities
        notes = (store.load([String: String].self, key: Self.notesKey) ?? [:]).filter { initialQuantities[$0.key] != nil }
    }

    /// Quita productos que ya no existen o quedaron ocultos (tras cargar el catálogo y las actualizaciones remotas)
    func pruneUnavailable() {
        let validQuantities = quantities.filter { $0.value > 0 && Catalog.shared.availableProduct(sku: $0.key) != nil }
        if validQuantities != quantities { quantities = validQuantities }
        let validNotes = notes.filter { validQuantities[$0.key] != nil }
        if validNotes != notes { notes = validNotes }
    }

    /// Cantidad en su unidad (unidades o libras). Si BravDev cambió cómo se vende, se ajusta al paso
    func quantity(_ sku: String) -> Double {
        guard let raw = quantities[sku] else { return 0 }
        return Self.sale(sku).normalized(raw)
    }

    /// + y −: un paso (1 unidad o ½ lb) por toque
    func step(_ sku: String, by steps: Int) {
        set(sku, to: quantity(sku) + Double(steps) * Self.sale(sku).step)
    }

    /// Suma una cantidad en su unidad (de una lista, un pedido o Bravo IA: 2 = 2 unidades o 2 lb)
    func add(_ sku: String, amount: Double) {
        set(sku, to: quantity(sku) + amount)
    }

    func set(_ sku: String, to amount: Double) {
        let next = Self.sale(sku).normalized(amount)
        quantities[sku] = next == 0 ? nil : next
        if next == 0 { notes[sku] = nil }
    }

    func note(_ sku: String) -> String { notes[sku] ?? "" }

    func setNote(_ sku: String, _ text: String) {
        let clean = String(text.trimmingCharacters(in: .whitespacesAndNewlines).prefix(Self.noteLimit))
        notes[sku] = clean.isEmpty || quantities[sku] == nil ? nil : clean
    }

    /// Cada tienda tiene su parte del carrito: un pedido de Bravo nunca lleva productos de El Arca
    func clear(_ store: StoreMode) {
        quantities = quantities.filter { StoreMode.owning(sku: $0.key) != store }
        notes = notes.filter { StoreMode.owning(sku: $0.key) != store }
    }

    /// Líneas de una tienda con su producto, en orden estable (por nombre).
    func lines(_ store: StoreMode) -> [CartLine] {
        quantities.keys.filter { StoreMode.owning(sku: $0) == store }
            .compactMap { sku in Catalog.shared.availableProduct(sku: sku).map { CartLine(product: $0, amount: quantity(sku), note: note(sku)) } }
            .sorted { $0.product.name < $1.product.name }
    }

    func quantities(_ store: StoreMode) -> [String: Double] {
        Dictionary(uniqueKeysWithValues: lines(store).map { ($0.product.sku, $0.amount) })
    }

    /// Artículos: las unidades, y cada producto pesado cuenta 1
    func itemCount(_ store: StoreMode) -> Int {
        lines(store).reduce(0) { $0 + $1.sale.itemCount($1.amount) }
    }

    func subtotal(_ store: StoreMode) -> Int { lines(store).reduce(0) { $0 + $1.total } }

    /// Hay algo que se pesa en tienda (el total puede variar un poco)
    func hasWeighed(_ store: StoreMode) -> Bool { lines(store).contains { $0.sale == .pound } }

    /// La otra tienda, si tiene productos esperando en el carrito
    func otherStoreWithItems(than store: StoreMode) -> (store: StoreMode, count: Int)? {
        StoreMode.allCases.filter { $0 != store }.map { ($0, itemCount($0)) }.first { $0.1 > 0 }
    }

    private static func sale(_ sku: String) -> SaleUnit { Catalog.shared.product(sku: sku)?.saleUnit ?? .piece }

    private func save() { store.save(quantities, key: Self.key) }
}
