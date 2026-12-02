import SwiftUI

/// "Se me olvidó algo": buscar y sumar productos a un pedido que todavía se está preparando.
struct AddToOrderView: View {
    let order: Order
    @Environment(AppState.self) private var app
    @Environment(\.dismiss) private var dismiss
    @State private var query = ""
    /// Lo sumado en esta hoja (SKU → cantidad), para mostrarlo y vibrar
    @State private var added: [String: Double] = [:]

    private var store: StoreMode { StoreMode.named(order.store) }
    private var live: Order { app.orders.orders.first { $0.id == order.id } ?? order }

    /// Con búsqueda, los resultados; sin ella, lo que más compras en esta tienda
    private var products: [Product] {
        query.isBlank ? app.usuals(limit: 12).filter { StoreMode.owning(sku: $0.sku) == store }
                      : Array(Catalog.shared.search(query, in: store).prefix(40))
    }

    var body: some View {
        NavigationStack {
            Group {
                if !OrderProgress(order: live).acceptsAdditions {
                    ContentUnavailableView("Tu pedido ya salió", systemImage: "scooter",
                                           description: Text("Ya no se le pueden sumar productos. Puedes hacer un pedido nuevo."))
                } else {
                    List {
                        Section {
                            ForEach(products) { product in
                                HStack(spacing: Space.m) {
                                    ProductRow(product: product)
                                    Button {
                                        app.orders.add(product, amount: product.saleUnit.step, to: order.id)
                                        added[product.sku, default: 0] += product.saleUnit.step
                                        Haptics.shared.play(.addToCart)
                                    } label: {
                                        if let n = added[product.sku] {
                                            Text("+\(product.saleUnit.format(n))")
                                                .font(.subheadline.bold())
                                                .monospacedDigit()
                                                .contentTransition(.numericText())
                                        } else {
                                            Image(systemName: "plus").font(.subheadline.bold())
                                        }
                                    }
                                    .buttonStyle(.glassProminent)
                                    .accessibilityLabel("Sumar \(product.name) al pedido")
                                }
                            }
                        } header: {
                            Text(query.isBlank ? "Lo que más compras" : "Resultados")
                        } footer: {
                            Text("Se suma al pedido \(order.id) con el precio de hoy, mientras se prepara.")
                        }
                    }
                    .listStyle(.insetGrouped)
                }
            }
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: store.profile.searchPrompt)
            .navigationTitle("Sumar al pedido")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Listo") { dismiss() } }
            }
            .safeAreaInset(edge: .bottom) {
                if !added.isEmpty {
                    Text("Nuevo total: \(live.hasWeighed ? "≈ " : "")\(Money.rd(live.total))")
                        .font(.headline)
                        .monospacedDigit()
                        .contentTransition(.numericText())
                        .padding(.horizontal, Space.l).padding(.vertical, Space.m)
                        .glassEffect(.regular, in: .capsule)
                        .padding(.bottom, Space.s)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                }
            }
            .motion(Motion.snappy, value: added)
        }
        .presentationDragIndicator(.visible)
    }
}
