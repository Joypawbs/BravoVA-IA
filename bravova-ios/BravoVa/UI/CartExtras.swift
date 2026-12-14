import SwiftUI

/// Nota para quien prepara el pedido ("maduros", "sin grasa"), con ideas según el pasillo.
struct NoteEditor: View {
    let product: Product
    @Environment(AppState.self) private var app
    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    @FocusState private var focused: Bool

    /// Ideas para escribir más rápido (se pueden cambiar a mano)
    private static let ideas: [String: [String]] = [
        "Frutas y vegetales": ["Maduros", "Verdes", "Para hoy", "Para la semana", "Pequeños", "Grandes"],
        "Víveres": ["Maduros", "Verdes", "Pequeños", "Grandes", "Para hervir"],
        "Pollo y aves": ["Sin piel", "En trozos", "En filete", "Con hueso", "Para guisar"],
        "Pescados y mariscos": ["Limpio", "En filete", "Sin espinas", "Entero"],
        "Embutidos": ["En lonjas finas", "En lonjas gruesas", "En un pedazo"],
        "Lácteos": ["En lonjas finas", "En un pedazo", "Fecha de vencimiento lejana"],
    ]
    private static let general = ["Fecha de vencimiento lejana", "Empaque en buen estado"]
    private var ideas: [String] { Self.ideas[product.category] ?? Self.general }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    HStack(spacing: Space.m) {
                        ProductThumb(product: product).frame(width: 48, height: 48)
                        Text(product.name).font(.subheadline.weight(.semibold)).lineLimit(2)
                    }
                }
                Section {
                    TextField("Ej.: maduros, para hoy", text: $text, axis: .vertical)
                        .lineLimit(2...4)
                        .focused($focused)
                        .onChange(of: text) { _, t in
                            if t.count > Cart.noteLimit { text = String(t.prefix(Cart.noteLimit)) }
                        }
                    ScrollView(.horizontal) {
                        HStack(spacing: Space.s) {
                            ForEach(ideas, id: \.self) { idea in
                                Button(idea) { append(idea) }
                                    .buttonStyle(.bordered)
                                    .tint(app.store.accent)
                            }
                        }
                        .controlSize(.small)
                    }
                    .scrollIndicators(.hidden)
                } header: {
                    Text("Para quien prepara tu pedido")
                } footer: {
                    Text("\(text.count)/\(Cart.noteLimit) · Va junto a este producto en tu pedido.")
                        .monospacedDigit()
                }
                if !app.cart.note(product.sku).isEmpty {
                    Section {
                        Button("Quitar la nota", role: .destructive) {
                            app.cart.setNote(product.sku, "")
                            dismiss()
                        }
                    }
                }
            }
            .keyboardDismissable()
            .navigationTitle("Nota")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancelar", role: .cancel) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Listo") {
                        app.cart.setNote(product.sku, text)
                        Haptics.shared.play(.addToCart)
                        dismiss()
                    }
                }
            }
            .onAppear {
                text = app.cart.note(product.sku)
                focused = text.isEmpty
            }
        }
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
    }

    /// Añade la idea al final, separada por coma, sin repetirla
    private func append(_ idea: String) {
        guard !text.localizedCaseInsensitiveContains(idea) else { return }
        let base = text.trimmingCharacters(in: .whitespacesAndNewlines)
        text = String((base.isEmpty ? idea : "\(base), \(idea.lowercased())").prefix(Cart.noteLimit))
    }
}

/// Compartir el carrito por WhatsApp o Mensajes: la lista en texto y un enlace que lo abre en
/// BravoVa en el otro iPhone (solo productos y cantidades, nada personal)
struct ShareCartButton: View {
    let lines: [CartLine]
    @Environment(AppState.self) private var app

    var body: some View {
        let shared = SharedCart(lines: lines)
        ShareLink(item: text(shared), subject: Text("Carrito de \(app.store.profile.shortName)")) {
            Image(systemName: "square.and.arrow.up")
        }
        .accessibilityLabel("Compartir carrito")
    }

    private func text(_ shared: SharedCart) -> String {
        let items = lines.map { "• \($0.title) – \(Money.rd($0.total))" }
        let total = lines.reduce(0) { $0 + $1.total }
        let link = shared.webURL.map { ["", "Ábrelo en BravoVa: \($0.absoluteString)"] } ?? []
        return (["🛒 Carrito de \(app.store.profile.shortName)"] + items + ["Total: \(Money.rd(total))"] + link)
            .joined(separator: "\n")
    }
}

/// Carrito que alguien te compartió: se ve antes de sumarlo al tuyo
struct IncomingCartView: View {
    let shared: SharedCart
    @Environment(AppState.self) private var app
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let lines = shared.lines()
        NavigationStack {
            Group {
                if lines.isEmpty {
                    ContentUnavailableView("Nada para añadir", systemImage: "cart.badge.questionmark",
                                           description: Text("Los productos de este carrito ya no están en el catálogo."))
                } else {
                    List {
                        Section {
                            ForEach(lines, id: \.product.sku) { line in
                                HStack(spacing: Space.m) {
                                    ProductThumb(product: line.product).frame(width: 48, height: 48)
                                    Text(line.title).font(.subheadline).lineLimit(2)
                                    Spacer(minLength: 4)
                                    Text(Money.rd(line.total)).font(.subheadline.weight(.semibold)).monospacedDigit()
                                }
                            }
                        } header: {
                            Text("\(lines.count) \(lines.count == 1 ? "producto" : "productos") de \(StoreMode.owning(sku: lines[0].product.sku).profile.shortName)")
                        } footer: {
                            Text("Se suman a lo que ya tengas en el carrito, con los precios de hoy.")
                        }
                    }
                    .safeAreaInset(edge: .bottom) {
                        Button {
                            app.receive(shared)
                            Haptics.shared.play(.bulkAdd)
                            dismiss()
                            // Una hoja a la vez: el carrito sube cuando esta termina de bajar
                            Task {
                                try? await Task.sleep(for: .milliseconds(450))
                                app.showCart = true
                            }
                        } label: {
                            Label("Añadir al carrito · \(Money.rd(lines.reduce(0) { $0 + $1.total }))", systemImage: "cart.badge.plus")
                                .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.glassProminent)
                        .controlSize(.large)
                        .padding()
                    }
                }
            }
            .navigationTitle("Carrito compartido")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(role: .close) { dismiss() } }
            }
        }
        .presentationDragIndicator(.visible)
    }
}
