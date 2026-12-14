import SwiftUI

/// Vista rápida de la 3.1 al mantener presionado: el menú contextual nativo de iOS con una
/// vista previa del producto y las acciones Agregar, Favorito, Compartir y Ver ficha.
struct ProductActions: ViewModifier {
    let product: Product
    @Environment(AppState.self) private var app

    func body(content: Content) -> some View {
        content.contextMenu {
            Button { app.cart.step(product.sku, by: 1) } label: {
                Label("Agregar al carrito", systemImage: "cart.badge.plus")
            }
            Button { app.favorites.toggle(product.sku) } label: {
                app.favorites.contains(product.sku)
                    ? Label("Quitar de favoritos", systemImage: "heart.slash")
                    : Label("Agregar a favoritos", systemImage: "heart")
            }
            ShareLink(item: product.shareText) { Label("Compartir", systemImage: "square.and.arrow.up") }
            Button { app.selectedProduct = product } label: { Label("Ver ficha", systemImage: "doc.text") }
        } preview: {
            QuickPreview(product: product)
        }
    }
}

extension View {
    func productActions(_ product: Product) -> some View { modifier(ProductActions(product: product)) }
}

extension Product {
    /// Texto para compartir por WhatsApp u otra app (solo datos del catálogo).
    var shareText: String {
        "\(name) (\(saleUnit == .pound ? "por libra" : unit)) – \(Money.rd(price)) en BravoVa"
    }
}

private struct QuickPreview: View {
    let product: Product

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            ProductThumb(product: product)
                .frame(width: 260, height: 200)
            Text(product.name).font(.headline).lineLimit(2)
            HStack {
                Text(product.unitText).foregroundStyle(.secondary)
                Spacer()
                Text(Money.rd(product.price)).font(.headline).monospacedDigit()
            }
            if let per = product.unitPriceText {
                Text(per).font(.footnote).foregroundStyle(.secondary)
            }
        }
        .padding(16)
        .frame(width: 292)
    }
}

/// Corazón de favorito para poner sobre una foto.
struct FavoriteButton: View {
    let sku: String
    @Environment(AppState.self) private var app

    var body: some View {
        let on = app.favorites.contains(sku)
        Button {
            app.favorites.toggle(sku)
            if !on { Haptics.shared.play(.favorite) }
        } label: {
            Image(systemName: on ? "heart.fill" : "heart")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(on ? Color.red : Color.secondary)
                .frame(width: 30, height: 30)
                .background(.regularMaterial, in: .circle)
                .contentTransition(.symbolEffect(.replace))
                // Al marcarlo, el corazón late una vez
                .symbolEffect(.bounce.up, value: on)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(on ? "Quitar de favoritos" : "Agregar a favoritos")
    }
}

/// Lista de favoritos (desde Cuenta).
struct FavoritesView: View {
    @Environment(AppState.self) private var app

    var body: some View {
        let items = app.favorites.skus.compactMap { Catalog.shared.availableProduct(sku: $0) }
        Group {
            if items.isEmpty {
                ContentUnavailableView("Sin favoritos", systemImage: "heart",
                                       description: Text("Mantén presionado un producto o toca el corazón para guardarlo aquí."))
            } else {
                List {
                    ForEach(items) { TappableProductRow(product: $0) }
                        .onDelete { idx in idx.map { items[$0].sku }.forEach { app.favorites.toggle($0) } }
                }
                .listStyle(.plain)
            }
        }
        .navigationTitle("Favoritos")
    }
}

extension Product {
    private static let unitPattern = try! NSRegularExpression(
        pattern: #"^(?:(\d+)\s*[x×]\s*)?(\d+(?:\.\d+)?)\s*([a-z][a-z\s\.]*)$"#
    )
    private static let fluidOzCategories: Set<String> = [
        "Aceites y vinagres", "Agua y refrescos", "Bodega (Vinos 3X2)",
        "Jugos", "Salsa y aderezos", "Higiene caninos", "Higiene felinos",
    ]
    private static let liquidHints = [
        "aceite", "agua", "jugo", "nectar", "refresco", "malt", "vino", "vinagre",
        "shampoo", "champu", "acondicionador", "colonia", "locion", "salsa", "aderezo",
        "ketchup", "sirop", "caldo", "leche", "bebida", "cerveza", "sidra", "miel",
    ]

    /// Precio por libra o litro, calculado con la unidad del catálogo ("2.2 Lb",
    /// "32 Oz", "2kg", "1.5 L", "500 Ml", "170 Gr"). Nil si la unidad no trae cantidad.
    var unitPriceText: String? {
        guard let (per, kind) = comparable, per > 0 else { return nil }
        let label = kind == "lb" ? "libra" : "litro"
        return "\(Money.rd(Int((Double(price) / per).rounded()))) por \(label)"
    }

    /// Cantidad comparable (en libras o litros) para buscar la opción más barata.
    var comparable: (value: Double, kind: String)? {
        let normalized = unit.lowercased()
            .replacingOccurrences(of: ",", with: ".")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let ns = normalized as NSString
        guard let match = Self.unitPattern.firstMatch(in: normalized, range: NSRange(location: 0, length: ns.length)) else {
            return nil
        }
        let multRange = match.range(at: 1)
        let count = multRange.location != NSNotFound ? (Double(ns.substring(with: multRange)) ?? 1) : 1
        guard count > 0,
              let qty = Double(ns.substring(with: match.range(at: 2))), qty > 0 else { return nil }
        let a = count * qty
        let u = ns.substring(with: match.range(at: 3))
            .replacingOccurrences(of: ".", with: " ")
            .split(separator: " ")
            .joined(separator: " ")
        switch u {
        case "lb", "lbs", "libra", "libras": return (a, "lb")
        case "kg", "kilo", "kilos": return (a * 2.2046, "lb")
        case "gr", "g", "grs", "gramo", "gramos": return (a / 453.6, "lb")
        case "l", "lt", "lts", "litro", "litros": return (a, "l")
        case "ml", "cc": return (a / 1000, "l")
        case "fl oz", "oz fl", "floz": return (a / 33.814, "l")
        case "oz", "onza", "onzas":
            let foldedName = name.folded
            let isFluid = Self.fluidOzCategories.contains(category)
                || Self.liquidHints.contains(where: { foldedName.contains($0) })
            return isFluid ? (a / 33.814, "l") : (a / 16, "lb")
        default: return nil
        }
    }
}
