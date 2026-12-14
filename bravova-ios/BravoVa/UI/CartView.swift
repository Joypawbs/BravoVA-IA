import SwiftUI

/// Carrito en hoja. El total sale del catálogo; "Continuar" lleva a confirmar con Face ID.
/// Tocar un producto abre su ficha; cada uno puede llevar una nota para quien prepara.
struct CartView: View {
    @Environment(AppState.self) private var app
    @Environment(\.dismiss) private var dismiss
    /// Ficha abierta desde el carrito (hoja propia: el carrito ya es una hoja)
    @State private var detail: Product?
    @State private var noteFor: Product?

    /// Solo lo de la tienda activa: cada tienda se paga por separado
    private var lines: [CartLine] { app.cart.lines(app.store) }

    /// "Tienes 3 artículos en El Arca": cambia de tienda sin cerrar el carrito
    @ViewBuilder private var otherStoreNotice: some View {
        if let other = app.cart.otherStoreWithItems(than: app.store) {
            Button {
                Motion.run(Motion.smooth) { app.store = other.store }
            } label: {
                Label("Tienes \(other.count) \(other.count == 1 ? "artículo" : "artículos") en \(other.store.profile.shortName). Ver ese carrito",
                      systemImage: "arrow.left.arrow.right")
                    .font(.subheadline)
            }
            .tint(other.store.accent)
        }
    }

    var body: some View {
        NavigationStack {
            Group {
                if lines.isEmpty {
                    ContentUnavailableView {
                        Label("Tu carrito está vacío", systemImage: "cart")
                    } description: {
                        Text("Añade productos desde Inicio, el Catálogo o Bravo IA.")
                    } actions: {
                        Button("Ver catálogo") { dismiss(); app.tab = .catalog }
                            .buttonStyle(.glassProminent)
                        otherStoreNotice
                    }
                } else {
                    List {
                        Section {
                            otherStoreNotice
                        }
                        Section {
                            ForEach(lines, id: \.product.sku) { line in
                                CartRow(line: line, open: { detail = line.product }, editNote: { noteFor = line.product })
                                    .swipeActions {
                                        Button("Quitar", systemImage: "trash", role: .destructive) {
                                            remove([line], label: line.product.name)
                                        }
                                    }
                                    .swipeActions(edge: .leading) {
                                        Button("Nota", systemImage: "text.bubble") { noteFor = line.product }
                                            .tint(app.store.accent)
                                    }
                            }
                        } footer: {
                            if app.cart.hasWeighed(app.store) {
                                Label("Lo que se vende por libra se pesa al preparar: el total puede variar un poco.",
                                      systemImage: "scalemass")
                            }
                        }
                        Section {
                            Picker(selection: $substitution) {
                                ForEach(SubstitutionPref.allCases) { pref in
                                    VStack(alignment: .leading) {
                                        Text(pref.title)
                                        Text(pref.detail).font(.caption).foregroundStyle(.secondary)
                                    }
                                    .tag(pref)
                                }
                            } label: {
                                Label("Si algo se agota", systemImage: "arrow.triangle.swap")
                            }
                            .pickerStyle(.navigationLink)
                        }
                        Section {
                            LabeledContent("Artículos", value: "\(app.cart.itemCount(app.store))")
                            LabeledContent("Subtotal") {
                                Text((app.cart.hasWeighed(app.store) ? "≈ " : "") + Money.rd(app.cart.subtotal(app.store)))
                                    .font(.headline)
                                    .monospacedDigit()
                                    .foregroundStyle(.primary)
                            }
                            if app.store == .bravo {
                                LabeledContent {
                                    Text("\(app.cart.subtotal(app.store) / 100) pts").monospacedDigit()
                                } label: {
                                    Label("Bravísima estimados", systemImage: "creditcard")
                                }
                            }
                        } footer: {
                            Text(app.store == .bravo
                                 ? "Los precios son los del catálogo de la app y pueden variar en tienda. Bravísimo Club da 1 punto por cada RD$100; los acredita la caja."
                                 : "Los precios son los del catálogo de la app y pueden variar en tienda.")
                        }
                    }
                    .safeAreaInset(edge: .bottom) {
                        NavigationLink {
                            CheckoutView()
                        } label: {
                            Text("Continuar")
                                .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.glassProminent)
                        .controlSize(.large)
                        .padding()
                    }
                }
            }
            .navigationTitle("Carrito de \(app.store.profile.shortName)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(role: .close) { dismiss() }
                }
                if !lines.isEmpty {
                    ToolbarItem(placement: .primaryAction) {
                        ShareCartButton(lines: lines)
                    }
                    ToolbarItem(placement: .destructiveAction) {
                        Button("Vaciar", role: .destructive) {
                            remove(lines, label: "Todo el carrito")
                        }
                    }
                }
            }
            .overlay(alignment: .bottom) { undoBanner }
            .haptic(.impact(weight: .light), trigger: undo?.id)
            .sheet(item: $detail) { ProductDetailView(product: $0) }
            .sheet(item: $noteFor) { NoteEditor(product: $0) }
        }
        .presentationDragIndicator(.visible)
    }

    // MARK: Deshacer (como en la 3.1)

    @AppStorage("sustitucion") private var substitution: SubstitutionPref = .similar
    @State private var undo: UndoItem?

    struct UndoItem: Equatable {
        let id = UUID()
        let label: String
        let amounts: [String: Double]
        let notes: [String: String]
    }

    private func remove(_ lines: [CartLine], label: String) {
        let item = UndoItem(label: label,
                            amounts: Dictionary(lines.map { ($0.product.sku, $0.amount) }, uniquingKeysWith: +),
                            notes: Dictionary(lines.filter { !$0.note.isEmpty }.map { ($0.product.sku, $0.note) }, uniquingKeysWith: { a, _ in a }))
        Motion.run(Motion.smooth) {
            lines.forEach { app.cart.set($0.product.sku, to: 0) }
            undo = item
        }
        Task {
            try? await Task.sleep(for: .seconds(5))
            if undo?.id == item.id { Motion.run { undo = nil } }
        }
    }

    @ViewBuilder private var undoBanner: some View {
        if let undo {
            HStack {
                Text("Quitaste: \(undo.label)").lineLimit(1)
                Spacer()
                Button("Deshacer") {
                    Motion.run(Motion.smooth) {
                        undo.amounts.forEach { app.cart.set($0.key, to: $0.value) }
                        undo.notes.forEach { app.cart.setNote($0.key, $0.value) }
                        self.undo = nil
                    }
                }
                .fontWeight(.semibold)
            }
            .font(.subheadline)
            .padding(.horizontal, 16).padding(.vertical, 12)
            .glassEffect(.regular, in: .capsule)
            .padding(.horizontal)
            .padding(.bottom, lines.isEmpty ? 16 : 90)
            .transition(.move(edge: .bottom).combined(with: .opacity))
        }
    }
}

/// Fila del carrito: foto y nombre abren la ficha; debajo, la nota para quien prepara
private struct CartRow: View {
    let line: CartLine
    let open: () -> Void
    let editNote: () -> Void
    @Environment(AppState.self) private var app

    var body: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 6) {
                Button(action: open) {
                    HStack(spacing: 12) {
                        ProductThumb(product: line.product)
                            .frame(width: 56, height: 56)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(line.product.name)
                                .font(.subheadline.weight(.semibold))
                                .lineLimit(2)
                                .multilineTextAlignment(.leading)
                            Text(price)
                                .font(.subheadline.bold())
                                .monospacedDigit()
                                .contentTransition(.numericText())
                        }
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityHint("Abre la ficha del producto")
                Button(action: editNote) {
                    Label(line.note.isEmpty ? "Añadir nota" : line.note,
                          systemImage: line.note.isEmpty ? "plus.bubble" : "text.bubble.fill")
                        .font(.caption)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                        .foregroundStyle(line.note.isEmpty ? app.store.accent : .secondary)
                }
                .buttonStyle(.borderless)
                .padding(.leading, 68)
                .accessibilityLabel(line.note.isEmpty ? "Añadir nota para quien prepara" : "Nota: \(line.note)")
            }
            Spacer(minLength: 4)
            QuantityControl(sku: line.product.sku, compact: true)
        }
    }

    /// "RD$590" por unidad; "≈ RD$98 · 1½ lb" lo que se pesa
    private var price: String {
        line.sale == .pound ? "≈ \(Money.rd(line.total)) · \(line.amountText)" : Money.rd(line.total)
    }
}

/// Qué hacer si un producto se agota mientras se prepara el pedido (3.1).
enum SubstitutionPref: String, CaseIterable, Identifiable {
    case similar, call, none
    var id: String { rawValue }
    var title: String {
        switch self { case .similar: "Cambiar por similar"; case .call: "Llamarme"; case .none: "No cambiar" }
    }
    var detail: String {
        switch self {
        case .similar: "Mismo tipo, igual o menor precio"
        case .call: "El preparador te consulta antes"
        case .none: "Se quita y se descuenta del total"
        }
    }
}
