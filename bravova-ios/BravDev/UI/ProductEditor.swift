import SwiftUI

/// Ficha para cambiar un producto. Los cambios van al borrador; se publican desde "Publicar".
struct ProductEditor: View {
    @Environment(DevStore.self) private var store
    @Environment(\.dismiss) private var dismiss
    let product: Product

    @State private var price = 0
    @State private var name = ""
    @State private var badge = ""
    @State private var visible = true
    @State private var byWeight = false
    @State private var saved = false

    private var priceValid: Bool { (1...1_000_000).contains(price) }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    HStack(spacing: 14) {
                        ProductPhoto(sku: product.sku, size: 84)
                        VStack(alignment: .leading, spacing: 4) {
                            Text(product.sku).font(.caption.monospaced()).foregroundStyle(.secondary)
                            Text(product.category).font(.subheadline)
                            Text(product.unit).font(.caption).foregroundStyle(.secondary)
                        }
                    }
                    .listRowBackground(Color.clear)
                }

                Section {
                    LabeledContent("Precio (RD$)") {
                        TextField("Precio", value: $price, format: .number)
                            .keyboardType(.numberPad)
                            .multilineTextAlignment(.trailing)
                            .monospacedDigit()
                    }
                    if price != product.price {
                        LabeledContent("En el catálogo de la app", value: Money.rd(product.price))
                            .foregroundStyle(.secondary)
                    }
                } header: {
                    Text("Precio")
                } footer: {
                    if !priceValid { Text("El precio tiene que ser mayor que cero.").foregroundStyle(.red) }
                }

                Section("Cómo se ve") {
                    TextField("Nombre", text: $name, axis: .vertical)
                        .lineLimit(1...3)
                    TextField("Etiqueta (por ejemplo Oferta)", text: $badge)
                    if !store.knownBadges.isEmpty {
                        ScrollView(.horizontal) {
                            HStack(spacing: 8) {
                                ForEach(["Sin etiqueta"] + store.knownBadges, id: \.self) { option in
                                    let value = option == "Sin etiqueta" ? "" : option
                                    Button(option) { badge = value }
                                        .buttonStyle(.bordered)
                                        .tint(badge == value ? Brand.bravoRed : .secondary)
                                        .controlSize(.small)
                                }
                            }
                        }
                        .scrollIndicators(.hidden)
                    }
                }

                // Solo lo que tiene precio por libra se puede pedir al peso
                if product.isPricedPerPound {
                    Section {
                        Toggle("Se vende por libra", isOn: $byWeight)
                    } footer: {
                        Text((byWeight ? "El cliente lo pide de ½ en ½ lb y se pesa al preparar."
                                       : "El cliente lo pide por unidades de 1 lb.")
                             + " En su pasillo lo normal es \(product.weighedByDefault ? "por libra" : "por unidad").")
                    }
                }

                Section {
                    Toggle("Mostrar en la tienda", isOn: $visible)
                } footer: {
                    Text(visible ? "Los clientes lo ven y lo pueden pedir."
                         : "Oculto: no sale en el catálogo, la búsqueda ni Bravo IA. Los pedidos ya hechos lo conservan.")
                }

                if store.draft.products[product.sku] != nil {
                    Section {
                        Button("Volver al catálogo de la app", role: .destructive) {
                            store.reset(product.sku)
                            dismiss()
                        }
                    }
                }
            }
            .keyboardDismissable()
            .navigationTitle(name.isEmpty ? product.name : name)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancelar", role: .cancel) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Listo") {
                        store.update(product.sku, price: price, name: name, badge: badge, hidden: !visible, byWeight: byWeight)
                        saved = true
                        dismiss()
                    }
                    .disabled(!priceValid)
                }
            }
            .sensoryFeedback(.success, trigger: saved)
            .onAppear(perform: load)
        }
        .presentationDetents([.large])
    }

    private func load() {
        let current = store.current(product)
        price = current.price
        name = current.name
        badge = current.badge
        visible = !store.isHidden(product.sku)
        byWeight = current.saleUnit == .pound
    }
}
