import SwiftUI

/// Inicio: búsqueda, acceso a todas las categorías, carruseles por pasillo y Brav IA.
/// Todo sale del catálogo real; no hay ofertas ni descuentos inventados.
struct HomeView: View {
    @Environment(AppState.self) private var app
    @State private var query = ""
    @FocusState private var searchFocused: Bool
    private let catalog = Catalog.shared

    /// Todos los pasillos de la tienda, como en la 3.1 (los 750 productos se ven desde Inicio)
    private var homeSections: [CatalogSection] { catalog.sections(for: app.store) }

    var body: some View {
        NavigationStack {
            SearchContainer(query: $query) { content }
            .safeAreaInset(edge: .bottom) { CartSummaryBar() }
            // El logo ya dice la tienda: el título solo queda para el botón "atrás" y VoiceOver
            .navigationTitle(app.store.profile.shortName)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar(removing: .title)
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always),
                        prompt: app.store.profile.searchPrompt)
            .searchFocused($searchFocused)
            .onChange(of: app.focusSearch, initial: true) { _, want in
                if want { searchFocused = true; app.focusSearch = false }
            }
            .toolbar {
                StoreLogoToolbarItem()
                ToolbarItemGroup(placement: .topBarTrailing) {
                    Button { app.showScanner = true } label: { Image(systemName: "barcode.viewfinder") }
                        .accessibilityLabel("Escanear código de barras")
                    CartToolbarButton()
                }
            }
            .navigationDestination(for: CatalogSection.self) { SectionProductsView(section: $0) }
            .onChange(of: query) { _, q in Easter.shared.check(q) }
        }
    }

    private var content: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 24) {
                NoticeCard()
                allCategories
                ActiveOrderCard()
                PriceDropCard()
                RepeatOrderCard()
                ProductRail(title: "Lo de siempre", subtitle: "Lo que más pides aquí", items: app.usuals())
                ProductRail(title: "Vistos hace poco", subtitle: "Para retomar donde ibas",
                            items: Array(app.recentProducts.prefix(10)))
                DailyPicksSection()
                if app.store == .bravo { SeasonalCombosSection() }
                ForEach(homeSections) { section in
                    let items = catalog.products(in: section.id, store: app.store)
                    if !items.isEmpty { carousel(section, items) }
                }
                braviaBanner
            }
            .padding(.vertical, 12)
            .id(refreshID)
        }
        .scrollIndicators(.hidden)
        // Deslizar para actualizar: vuelve a descargar las fotos y recalcula avisos y pedidos
        .refreshable {
            URLCache.shared.removeAllCachedResponses()
            ProductPhotos.shared.clear()
            refreshID = UUID()
        }
    }

    @State private var refreshID = UUID()

    private var allCategories: some View {
        NavigationLink {
            CategoriesGrid()
        } label: {
            HStack {
                Text("Todas las categorías")
                    .font(.headline)
                Spacer()
                Image(systemName: "square.grid.2x2.fill")
                    .font(.title2)
            }
            .foregroundStyle(.white)
            .padding(.horizontal, Space.xl)
            .frame(height: 64)
            .background {
                // Degradado de la tienda con un brillo diagonal suave: la pieza de marca de Inicio
                RoundedRectangle(cornerRadius: Radius.card, style: .continuous)
                    .fill(app.store.accent.gradient)
                    .overlay {
                        RoundedRectangle(cornerRadius: Radius.card, style: .continuous)
                            .fill(LinearGradient(colors: [.white.opacity(0.22), .clear, .black.opacity(0.08)],
                                                 startPoint: .topLeading, endPoint: .bottomTrailing))
                    }
                    .shadow(color: app.store.accent.opacity(0.35), radius: 14, y: 6)
            }
        }
        .pressable()
        .padding(.horizontal)
        .accessibilityHint("Abre la lista de pasillos")
    }

    private func carousel(_ section: CatalogSection, _ items: [Product]) -> some View {
        VStack(alignment: .leading, spacing: Space.m) {
            SectionHeader(title: section.name, count: items.count) {
                NavigationLink(value: section) {
                    Text("Ver todos")
                        .font(.subheadline.weight(.semibold))
                }
            }
            Carousel(items: items) { ProductCard(product: $0) }
        }
    }

    private var braviaBanner: some View {
        Button {
            app.tab = .bravia
        } label: {
            HStack(spacing: 14) {
                Image(systemName: "sparkles")
                    .font(.title2)
                    .foregroundStyle(app.store.accent)
                    .frame(width: 44, height: 44)
                    .glassEffect(.regular, in: .circle)
                VStack(alignment: .leading, spacing: 2) {
                    Text(app.store.profile.braviaTitle)
                        .font(.headline)
                    Text(app.store.profile.braviaPitch)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.leading)
                }
                Spacer(minLength: 0)
                Image(systemName: "chevron.right")
                    .foregroundStyle(.tertiary)
            }
            .padding(Space.l)
            .glassEffect(.regular.interactive(), in: .rect(cornerRadius: Radius.panel, style: .continuous))
        }
        .pressable()
        .padding(.horizontal)
    }

}

/// Cuadrícula de pasillos (igual que el catálogo, en formato de tarjetas).
struct CategoriesGrid: View {
    @Environment(AppState.self) private var app

    var body: some View {
        ScrollView {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 12)], spacing: 12) {
                ForEach(Catalog.shared.sections(for: app.store)) { s in
                    NavigationLink(value: s) {
                        VStack(alignment: .leading, spacing: 10) {
                            Image(systemName: SectionIcon.symbol(for: s.iconType))
                                .font(.title2)
                                .foregroundStyle(app.store.accent)
                            Text(s.name)
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(.primary)
                                .multilineTextAlignment(.leading)
                                .lineLimit(2, reservesSpace: true)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(Space.m + 2)
                        .surface(Radius.card)
                    }
                    .pressable()
                }
            }
            .padding()
        }
        .navigationTitle("Categorías")
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// Tarjeta vertical de producto con botón para añadir y cambiar la cantidad.
struct ProductCard: View {
    let product: Product
    @Environment(AppState.self) private var app
    /// Id propio de esta tarjeta para el zoom hacia la ficha
    @State private var zoomID = UUID().uuidString

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Button { app.open(product, from: zoomID) } label: {
                VStack(alignment: .leading, spacing: 6) {
                    ProductThumb(product: product)
                        .frame(width: 140, height: 120)
                        .zoomSource(zoomID)
                        .overlay(alignment: .topTrailing) { FavoriteButton(sku: product.sku).padding(6) }
                    Text(product.name)
                        .font(.subheadline.weight(.semibold))
                        .lineLimit(2, reservesSpace: true)
                        .multilineTextAlignment(.leading)
                    Text(product.unit)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            }
            .pressable()
            .productActions(product)
            HStack {
                Text(Money.rd(product.price))
                    .font(.subheadline.bold())
                    .monospacedDigit()
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
                    .layoutPriority(1)
                Spacer(minLength: 4)
                QuantityControl(sku: product.sku, compact: true)
            }
        }
        .frame(width: 140)
    }
}

/// "+" para añadir; con cantidad, "− n +". Vibración suave en cada cambio.
struct QuantityControl: View {
    let sku: String
    var compact = false
    @Environment(AppState.self) private var app

    /// Cambia la cantidad con su patrón háptico: firme al sumar, apagado al quitar
    private func change(_ delta: Int) {
        app.cart.change(sku, by: delta)
        Haptics.shared.play(delta > 0 ? .addToCart : .removeFromCart)
    }

    var body: some View {
        let qty = app.cart.quantity(sku)
        Group {
            if qty == 0 {
                Button { change(1) } label: {
                    Image(systemName: "plus")
                        .font(.subheadline.bold())
                        .frame(width: compact ? 30 : 40, height: compact ? 30 : 40)
                }
                .buttonStyle(.glassProminent)
                .buttonBorderShape(.circle)
                .accessibilityLabel("Añadir al carrito")
            } else {
                HStack(spacing: compact ? 6 : 12) {
                    Button { change(-1) } label: {
                        Image(systemName: qty == 1 ? "trash" : "minus")
                            .contentTransition(.symbolEffect(.replace))
                    }
                    .accessibilityLabel(qty == 1 ? "Quitar del carrito" : "Quitar uno")
                    Text("\(qty)")
                        .font(.subheadline.bold())
                        .monospacedDigit()
                        .frame(minWidth: 16)
                        .contentTransition(.numericText())
                    Button { change(1) } label: { Image(systemName: "plus") }
                        .accessibilityLabel("Añadir uno")
                }
                .font(.subheadline.weight(.semibold))
                .padding(.horizontal, compact ? 8 : 14)
                .padding(.vertical, compact ? 6 : 10)
                .glassEffect(.regular.interactive(), in: .capsule)
            }
        }
        .motion(Motion.snappy, value: qty)
    }
}

/// Botón del carrito para la barra superior, con el número de artículos.
struct CartToolbarButton: View {
    @Environment(AppState.self) private var app

    var body: some View {
        Button { app.showCart = true } label: {
            let count = app.cart.itemCount(app.store)
            HStack(spacing: 4) {
                // El carrito salta cada vez que entra algo
                Image(systemName: count > 0 ? "cart.fill" : "cart")
                    .symbolEffect(.bounce.down, value: count)
                    .contentTransition(.symbolEffect(.replace))
                if count > 0 {
                    Text("\(count)")
                        .font(.subheadline.bold())
                        .monospacedDigit()
                        .contentTransition(.numericText(value: Double(count)))
                }
            }
            .motion(Motion.snappy, value: count)
        }
        .accessibilityLabel("Carrito, \(app.cart.itemCount(app.store)) artículos")
    }
}
