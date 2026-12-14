import SwiftUI

/// Ficha de producto en hoja: foto, precio, descripción real (descripciones.json) y cantidad.
struct ProductDetailView: View {
    let product: Product
    @Environment(AppState.self) private var app
    @Environment(\.dismiss) private var dismiss
    @State private var current: Product
    @State private var zoom = false
    @State private var page = 0

    init(product: Product) {
        self.product = product
        _current = State(initialValue: product)
    }

    private var photos: [URL] { Catalog.shared.photoURLs(for: current) }
    private var info: ProductDescription? { Catalog.shared.description(for: current.sku) }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    Group {
                        PhotoCarousel(product: current, photos: photos, page: $page)
                            .frame(maxWidth: .infinity)
                            .frame(height: 240)
                            // Escenario suave con el color del producto detrás de la foto de estudio
                            // (se apaga antes del borde: sin rectángulo visible)
                            .background {
                                RadialGradient(colors: [(Color(hexString: current.colorHex) ?? app.store.accent).opacity(0.16), .clear],
                                               center: .center, startRadius: 8, endRadius: 118)
                            }
                            .overlay(alignment: .bottomTrailing) {
                                Image(systemName: "arrow.up.left.and.arrow.down.right")
                                    .font(.footnote.weight(.semibold))
                                    .padding(8)
                                    .background(.regularMaterial, in: .circle)
                                    .padding(10)
                            }
                    }
                    // Toque: ampliar la foto que se ve (deslizar cambia de foto)
                    .contentShape(.rect)
                    .onTapGesture { zoom = true }
                    .accessibilityAddTraits(.isButton)
                    .accessibilityLabel("Ampliar foto")

                    VStack(alignment: .leading, spacing: 6) {
                        if !current.badge.isBlank {
                            Text(current.badge)
                                .font(.caption.weight(.bold))
                                .foregroundStyle(app.store.accent)
                        }
                        Text(current.name)
                            .font(.title2.bold())
                        Text("\(current.unitText) · \(current.category)")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                        Text(Money.rd(current.price))
                            .font(.title.bold())
                            .monospacedDigit()
                            .padding(.top, 4)
                        if current.saleUnit == .pound {
                            Label("Lo pides de ½ en ½ lb. Se pesa al preparar tu pedido.", systemImage: "scalemass")
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                        } else if let per = current.unitPriceText {
                            Text(per).font(.subheadline).foregroundStyle(.secondary)
                        }
                    }

                    CheaperOption(product: current) { alt in
                        Motion.run(Motion.smooth) {
                            current = alt
                            page = 0
                        }
                    }

                    Toggle(isOn: Binding(get: { app.priceAlerts.isWatching(current.sku) },
                                         set: { _ in app.priceAlerts.toggle(current) })) {
                        Label("Avísame si baja de precio", systemImage: "bell.badge")
                    }
                    .tint(app.store.accent)

                    if let info {
                        VStack(alignment: .leading, spacing: 10) {
                            Text(info.summary)
                                .font(.body)
                            if !info.highlights.isEmpty {
                                VStack(alignment: .leading, spacing: 6) {
                                    ForEach(info.highlights, id: \.self) { h in
                                        Label(h, systemImage: "checkmark.circle.fill")
                                            .font(.subheadline)
                                            .symbolRenderingMode(.hierarchical)
                                    }
                                }
                            }
                            if !info.tip.isBlank {
                                Label(info.tip, systemImage: "lightbulb")
                                    .font(.subheadline)
                                    .foregroundStyle(.secondary)
                                    .padding(12)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .surface(Radius.small)
                            }
                        }
                    }

                    SaveToListMenu(sku: current.sku)

                    Button {
                        dismiss()
                        app.showCart = false
                        app.showScanner = false
                        app.selectedProduct = nil
                        app.tab = .bravia
                    } label: {
                        Label("Preguntar a Bravo IA", systemImage: "sparkles")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.glass)
                    .controlSize(.large)
                }
                .padding()
            }
            .safeAreaInset(edge: .bottom) { purchaseBar }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(role: .close) { dismiss() }
                }
                ToolbarItemGroup(placement: .primaryAction) {
                    let fav = app.favorites.contains(current.sku)
                    Button { app.favorites.toggle(current.sku) } label: {
                        Image(systemName: fav ? "heart.fill" : "heart")
                    }
                    .accessibilityLabel(fav ? "Quitar de favoritos" : "Agregar a favoritos")
                    ShareLink(item: current.shareText) { Image(systemName: "square.and.arrow.up") }
                        .accessibilityLabel("Compartir")
                }
            }
            .fullScreenCover(isPresented: $zoom) { PhotoZoomView(product: current, url: photos.indices.contains(page) ? photos[page] : nil) }
            .onChange(of: product.sku) { _, _ in
                current = product
                page = 0
            }
        }
        .presentationDragIndicator(.visible)
    }

    private var purchaseBar: some View {
        let qty = app.cart.quantity(current.sku)
        let weighed = current.saleUnit == .pound
        return HStack(spacing: 12) {
            if qty > 0 {
                QuantityControl(sku: current.sku)
                Spacer()
                Text((weighed ? "≈ " : "") + Money.rd(SaleUnit.total(price: current.price, amount: qty)))
                    .font(.headline)
                    .monospacedDigit()
                    .contentTransition(.numericText())
            } else {
                Button {
                    app.cart.step(current.sku, by: 1)
                    Haptics.shared.play(.addToCart)
                } label: {
                    Label(weighed ? "Añadir ½ lb al carrito" : "Añadir al carrito", systemImage: "cart.badge.plus")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.glassProminent)
                .controlSize(.large)
            }
        }
        .padding(.horizontal)
        .padding(.vertical, 10)
        .background(.bar)
        .motion(Motion.snappy, value: qty)
    }
}
