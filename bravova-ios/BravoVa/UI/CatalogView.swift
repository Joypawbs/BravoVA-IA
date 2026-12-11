import SwiftUI

/// Catálogo: secciones de la tienda activa y búsqueda nativa (la barra de búsqueda del sistema,
/// con Liquid Glass en iOS 26).
struct CatalogView: View {
    @Environment(AppState.self) private var app
    @State private var query = ""
    private let catalog = Catalog.shared

    var body: some View {
        NavigationStack {
            Group {
                if catalog.products(for: app.store).isEmpty {
                    ContentUnavailableView("Catálogo no disponible", systemImage: "exclamationmark.triangle",
                                           description: Text("No se pudieron cargar los productos."))
                } else {
                    SearchContainer(query: $query) { sectionsList }
                }
            }
            .safeAreaInset(edge: .bottom) { CartSummaryBar() }
            .navigationTitle("Catálogo")
            .searchable(text: $query, prompt: app.store.profile.searchPrompt)
            .toolbar {
                StoreLogoToolbarItem()
                ToolbarItem(placement: .topBarTrailing) { CartToolbarButton() }
            }
            .navigationDestination(for: CatalogSection.self) { SectionProductsView(section: $0) }
            .onChange(of: query) { _, q in Easter.shared.check(q) }
        }
    }

    private var sectionsList: some View {
        List(catalog.sections(for: app.store)) { section in
            NavigationLink(value: section) {
                HStack {
                    Label(section.name, systemImage: SectionIcon.symbol(for: section.iconType))
                    Spacer()
                    Text("\(count(section))")
                        .foregroundStyle(.secondary)
                        .monospacedDigit()
                }
            }
        }
    }

    private func count(_ section: CatalogSection) -> Int {
        catalog.products(in: section.id, store: app.store).count
    }
}

struct SectionProductsView: View {
    let section: CatalogSection
    @Environment(AppState.self) private var app

    var body: some View {
        let items = Catalog.shared.products(in: section.id, store: app.store)
        Group {
            if items.isEmpty {
                ContentUnavailableView("Sin productos", systemImage: "tray",
                                       description: Text("Esta sección todavía no tiene productos."))
            } else {
                List(items) { TappableProductRow(product: $0) }
                    .listStyle(.plain)
            }
        }
        .safeAreaInset(edge: .bottom) { CartSummaryBar() }
        .navigationTitle(section.name)
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// Fila que abre la ficha del producto, con su control de cantidad a la derecha.
struct TappableProductRow: View {
    let product: Product
    @Environment(AppState.self) private var app
    @State private var zoomID = UUID().uuidString

    var body: some View {
        HStack {
            Button { app.open(product, from: zoomID) } label: { ProductRow(product: product) }
                .pressable()
                .zoomSource(zoomID)
                .productActions(product)
            QuantityControl(sku: product.sku, compact: true)
        }
    }
}

struct ProductRow: View {
    let product: Product

    var body: some View {
        HStack(spacing: 12) {
            ProductThumb(product: product)
                .frame(width: 64, height: 64)
            VStack(alignment: .leading, spacing: 2) {
                Text(product.name)
                    .font(.body.weight(.semibold))
                    .lineLimit(2)
                Text(product.unitText)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                Text(Money.rd(product.price))
                    .font(.body.weight(.bold))
                    .monospacedDigit()
            }
            Spacer(minLength: 0)
        }
        .padding(.vertical, 4)
        .accessibilityElement(children: .combine)
    }
}

/// Foto del producto como en la 3.0: sin fondo, recortada y centrada (ProductPhotos).
/// Si no hay foto o falla, el ícono del pasillo sobre un tono suave (sin inventar fotos).
struct ProductThumb: View {
    let product: Product
    @AppStorage(Settings.dataSaver) private var dataSaver = false
    @Environment(\.colorScheme) private var scheme
    @State private var image: UIImage?
    @State private var failed = false

    /// Las fotos de estudio vienen dentro de la app: se ven siempre, también sin conexión y con
    /// ahorro de datos (que solo evita bajar las que no están incluidas)
    private let url: URL?

    /// `url`: otra foto del producto (carrusel de la ficha); si no, la principal
    init(product: Product, url: URL? = nil) {
        self.product = product
        self.url = url ?? Catalog.shared.photoURL(for: product)
        // Si ya está en caché se muestra de una vez, sin parpadeo al hacer scroll
        _image = State(initialValue: self.url.flatMap { ProductPhotos.shared.cached($0) })
    }


    var body: some View {
        let tint = Color(hexString: product.colorHex) ?? .gray
        ZStack {
            // Las fotos vienen recortadas sobre fondo blanco (ProductPhotos): van en una tarjeta clara.
            // En modo oscuro la superficie es oscura, así que ponemos la tarjeta blanca detrás de la foto
            // para que el fondo no se transparente a través del producto. En claro ya se ven sobre blanco.
            if url != nil && !failed && scheme == .dark {
                RoundedRectangle(cornerRadius: Radius.small, style: .continuous).fill(Color.white)
            }
            if url == nil || failed {
                RoundedRectangle(cornerRadius: Radius.small, style: .continuous).fill(tint.opacity(0.10))
                Image(systemName: SectionIcon.symbol(for: product.artType))
                    .font(.title2)
                    .foregroundStyle(tint)
            } else if let image {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFit()
                    .transition(.opacity)
            } else {
                // Mientras carga: mancha suave y quieta del color del producto
                RadialGradient(colors: [tint.opacity(0.14), .clear], center: .center, startRadius: 0, endRadius: 70)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .accessibilityHidden(true)
        .task(id: "\(url?.absoluteString ?? "")|\(dataSaver)") {
            guard let url else { return }
            if let hit = ProductPhotos.shared.cached(url) { image = hit; return }
            let loaded = await ProductPhotos.shared.image(for: url, allowNetwork: !dataSaver)
            Motion.run(Motion.fade) {
                image = loaded
                failed = loaded == nil
            }
        }
    }
}

/// Bloque de esqueleto: gris del sistema, estático. Se adapta solo al modo oscuro.
struct SkeletonBlock: View {
    var cornerRadius: CGFloat = 10

    var body: some View {
        RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
            .fill(.quaternary)
            .accessibilityHidden(true)
    }
}
