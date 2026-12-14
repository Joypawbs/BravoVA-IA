import SwiftUI

/// Los 750 productos del catálogo, por tienda, con búsqueda y filtro de los que tienen cambios
struct ProductsScreen: View {
    @Environment(DevStore.self) private var store
    @State private var shop = DevStore.Shop.bravo
    @State private var query = ""
    @State private var onlyEdited = false
    @State private var editing: Product?
    @State private var handledLaunchSku = false

    private var rows: [Product] {
        let words = query.folded.split(separator: " ").map(String.init)
        return store.products(shop).filter { p in
            let current = store.current(p)
            let text = "\(current.name) \(p.sku) \(p.category)".folded
            let matches = words.allSatisfy { text.contains($0) }
            let edited = store.draft.products[p.sku] != nil
            return matches && (!onlyEdited || edited)
        }
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Picker("Tienda", selection: $shop) {
                        ForEach(DevStore.Shop.allCases) { Text($0.shortName).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets())
                }
                Section {
                    ForEach(rows) { product in
                        Button { editing = product } label: { ProductRow(product: product) }
                            .buttonStyle(.plain)
                    }
                } header: {
                    Text("\(rows.count) productos")
                } footer: {
                    if rows.isEmpty {
                        Text(onlyEdited ? "No hay productos con cambios en \(shop.shortName)." : "Nada coincide con «\(query)».")
                    }
                }
            }
            .navigationTitle("Productos")
            .searchable(text: $query, prompt: "Nombre, SKU o pasillo")
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Toggle(isOn: $onlyEdited.animation(.snappy)) {
                        Label("Solo con cambios", systemImage: "line.3.horizontal.decrease")
                    }
                    .toggleStyle(.button)
                }
            }
            .sheet(item: $editing) { ProductEditor(product: $0) }
            .onAppear(perform: openFromLaunchArgument)
        }
    }

    private func openFromLaunchArgument() {
        guard !handledLaunchSku, editing == nil,
              let sku = UserDefaults.standard.string(forKey: "sku"),
              let p = store.base(sku) else { return }
        handledLaunchSku = true
        shop = p.sku.hasPrefix("ARC-") ? .arca : .bravo
        editing = p
    }
}

/// Fila: foto, nombre, SKU y pasillo, precio (con el anterior tachado si cambió) y estado
struct ProductRow: View {
    @Environment(DevStore.self) private var store
    let product: Product

    var body: some View {
        let current = store.current(product)
        let hidden = store.isHidden(product.sku)
        HStack(spacing: 12) {
            ProductPhoto(sku: product.sku, size: 52)
                .opacity(hidden ? 0.4 : 1)
            VStack(alignment: .leading, spacing: 3) {
                Text(current.name).font(.subheadline.weight(.medium)).lineLimit(2)
                Text("\(product.sku) · \(product.category)").font(.caption).foregroundStyle(.secondary).lineLimit(1)
                HStack(spacing: 6) {
                    if hidden { Tag(text: "Oculto", symbol: "eye.slash", color: .secondary) }
                    if !current.badge.isEmpty { Tag(text: current.badge, symbol: nil, color: Brand.bravoRed) }
                    if current.saleUnit == .pound { Tag(text: "Por libra", symbol: "scalemass", color: .secondary) }
                    if store.isEdited(product.sku) { Tag(text: "Sin publicar", symbol: "circle.fill", color: .orange) }
                }
            }
            Spacer(minLength: 8)
            VStack(alignment: .trailing, spacing: 2) {
                Text(Money.rd(current.price)).font(.subheadline.weight(.semibold)).monospacedDigit()
                if current.price != product.price {
                    Text(Money.rd(product.price)).font(.caption).strikethrough().foregroundStyle(.secondary).monospacedDigit()
                }
            }
        }
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

/// Etiqueta pequeña tipo cápsula
struct Tag: View {
    let text: String
    let symbol: String?
    let color: Color

    var body: some View {
        HStack(spacing: 3) {
            if let symbol { Image(systemName: symbol).font(.system(size: 7, weight: .bold)) }
            Text(text)
        }
        .font(.caption2.weight(.semibold))
        .foregroundStyle(color)
        .padding(.horizontal, 6)
        .padding(.vertical, 2)
        .background(color.opacity(0.12), in: Capsule())
    }
}

/// La foto de cada producto (fotos.json, el mismo de BravoVa: sku → url); se lee una vez
enum ProductPhotoURLs {
    static let all: [String: String?] = {
        guard let url = Bundle.main.url(forResource: "fotos", withExtension: "json"),
              let data = try? Data(contentsOf: url) else { return [:] }
        return (try? JSONDecoder().decode([String: String?].self, from: data)) ?? [:]
    }()
}

/// Foto del producto: la misma que muestra BravoVa
struct ProductPhoto: View {
    let sku: String
    let size: CGFloat

    private var url: URL? { (ProductPhotoURLs.all[sku] ?? nil).flatMap(URL.init(string:)) }

    var body: some View {
        AsyncImage(url: url, transaction: Transaction(animation: .easeOut(duration: 0.2))) { phase in
            switch phase {
            case .success(let image): image.resizable().scaledToFit()
            default: Image(systemName: "bag").font(.system(size: size * 0.35)).foregroundStyle(.tertiary)
            }
        }
        .frame(width: size, height: size)
        .padding(4)
        .background(.background.secondary, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }
}
