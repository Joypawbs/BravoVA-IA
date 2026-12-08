import SwiftUI

/// Ficha de producto en hoja: foto, precio, descripción real (descripciones.json) y cantidad.
struct ProductDetailView: View {
    let product: Product
    @Environment(AppState.self) private var app
    @Environment(\.dismiss) private var dismiss
    @State private var zoom = false
    @State private var page = 0
    private var photos: [URL] { Catalog.shared.photoURLs(for: product) }

    private var info: ProductDescription? { Catalog.shared.description(for: product.sku) }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    Group {
                        PhotoCarousel(product: product, photos: photos, page: $page)
                            .frame(maxWidth: .infinity)
                            .frame(height: 240)
                            // Escenario suave con el color del producto detrás de la foto de estudio
                            // (se apaga antes del borde: sin rectángulo visible)
                            .background {
                                RadialGradient(colors: [(Color(hexString: product.colorHex) ?? app.store.accent).opacity(0.16), .clear],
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
                        if !product.badge.isBlank {
                            Text(product.badge)
                                .font(.caption.weight(.bold))
                                .foregroundStyle(app.store.accent)
                        }
                        Text(product.name)
                            .font(.title2.bold())
                        Text("\(product.unitText) · \(product.category)")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                        Text(Money.rd(product.price))
                            .font(.title.bold())
                            .monospacedDigit()
                            .padding(.top, 4)
                        if product.saleUnit == .pound {
                            Label("Lo pides de ½ en ½ lb. Se pesa al preparar tu pedido.", systemImage: "scalemass")
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                        } else if let per = product.unitPriceText {
                            Text(per).font(.subheadline).foregroundStyle(.secondary)
                        }
                    }

                    CheaperOption(product: product)

                    Toggle(isOn: Binding(get: { app.priceAlerts.isWatching(product.sku) },
                                         set: { _ in app.priceAlerts.toggle(product) })) {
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

                    NutritionCard(product: product)

                    SaveToListMenu(sku: product.sku)

                    Button {
                        dismiss()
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
                    let fav = app.favorites.contains(product.sku)
                    Button { app.favorites.toggle(product.sku) } label: {
                        Image(systemName: fav ? "heart.fill" : "heart")
                    }
                    .accessibilityLabel(fav ? "Quitar de favoritos" : "Agregar a favoritos")
                    ShareLink(item: product.shareText) { Image(systemName: "square.and.arrow.up") }
                        .accessibilityLabel("Compartir")
                }
            }
            .fullScreenCover(isPresented: $zoom) { PhotoZoomView(product: product, url: photos.indices.contains(page) ? photos[page] : nil) }
        }
        .presentationDragIndicator(.visible)
    }

    private var purchaseBar: some View {
        let qty = app.cart.quantity(product.sku)
        let weighed = product.saleUnit == .pound
        return HStack(spacing: 12) {
            if qty > 0 {
                QuantityControl(sku: product.sku)
                Spacer()
                Text((weighed ? "≈ " : "") + Money.rd(SaleUnit.total(price: product.price, amount: qty)))
                    .font(.headline)
                    .monospacedDigit()
                    .contentTransition(.numericText())
            } else {
                Button {
                    app.cart.step(product.sku, by: 1)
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
