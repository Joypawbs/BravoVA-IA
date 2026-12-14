import Foundation

/// Carrito compartido por enlace (WhatsApp, Mensajes): solo SKUs y cantidades, nada personal.
/// Formato del código: "BRV-001*2,BRV-085*1.5". El enlace web abre BravoVa en el otro iPhone.
struct SharedCart: Identifiable, Equatable {
    struct Item: Equatable {
        let sku: String
        let amount: Double
    }

    let items: [Item]

    static let maxItems = 80
    /// Página pública que pasa el enlace a la app (docs/carrito.html, en GitHub Pages)
    private static let web = "https://joypawbs.github.io/BravoVA-IA/carrito.html"

    var id: String { code }

    init(lines: [CartLine]) {
        items = lines.prefix(Self.maxItems).map { Item(sku: $0.product.sku, amount: $0.amount) }
    }

    /// Lee un código; descarta lo que no tenga forma de SKU o cantidad válida
    init?(code: String) {
        let parsed = code.split(separator: ",").prefix(Self.maxItems).compactMap { part -> Item? in
            let pieces = part.split(separator: "*")
            let sku = String(pieces.first ?? "").trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
            guard pieces.count == 2,
                  sku.range(of: #"^(BRV|ARC)-\d{3,6}$"#, options: .regularExpression) != nil,
                  let amount = Double(pieces[1].trimmingCharacters(in: .whitespaces)), amount > 0, amount <= 99 else { return nil }
            return Item(sku: sku, amount: amount)
        }
        guard !parsed.isEmpty else { return nil }
        items = parsed
    }

    var code: String {
        // %g con punto decimal siempre: "2" o "1.5"
        items.map { "\($0.sku)*\(String(format: "%g", $0.amount))" }.joined(separator: ",")
    }

    var webURL: URL? {
        var c = URLComponents(string: Self.web)
        c?.queryItems = [URLQueryItem(name: "c", value: code)]
        return c?.url
    }

    /// Lo que sigue a la venta en el catálogo, todo de una sola tienda (la del primer producto)
    func lines() -> [CartLine] {
        let found = items.compactMap { item in
            Catalog.shared.availableProduct(sku: item.sku).map { CartLine(product: $0, amount: $0.saleUnit.normalized(item.amount), note: "") }
        }
        guard let store = found.first.map({ StoreMode.owning(sku: $0.product.sku) }) else { return [] }
        return found.filter { StoreMode.owning(sku: $0.product.sku) == store }
    }
}
