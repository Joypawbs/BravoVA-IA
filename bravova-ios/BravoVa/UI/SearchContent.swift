import SwiftUI

/// Búsqueda de la 3.1 en nativo: sin tildes, recientes, sugerencias y filtros (pasillo y precio).
/// Se pone dentro de una vista con `.searchable`; muestra `content` cuando no se busca.
struct SearchContainer<Content: View>: View {
    @Binding var query: String
    @ViewBuilder var content: Content
    @Environment(\.isSearching) private var isSearching

    var body: some View {
        if !query.isEmpty {
            SearchResults(query: query)
        } else if isSearching {
            SearchStart(query: $query)
        } else {
            content
        }
    }
}

enum SearchSort: String, CaseIterable, Identifiable {
    case relevance = "Relevancia", priceUp = "Menor precio", priceDown = "Mayor precio"
    var id: String { rawValue }

    /// La relevancia ya viene ordenada del catálogo; el precio se ordena aquí
    func apply(_ products: [Product]) -> [Product] {
        switch self {
        case .relevance: return products
        case .priceUp: return products.sorted { $0.price < $1.price }
        case .priceDown: return products.sorted { $0.price > $1.price }
        }
    }
}

private struct SearchStart: View {
    @Binding var query: String
    @Environment(AppState.self) private var app

    private static let suggestions: [StoreMode: [String]] = [
        .bravo: ["Arroz", "Pollo", "Leche", "Plátano", "Café", "Detergente", "Pan", "Huevos"],
        .arca: ["Alimento para perro", "Arena", "Snacks", "Collar", "Gato", "Juguete"],
    ]
    private var suggestions: [String] { Self.suggestions[app.store] ?? [] }

    var body: some View {
        List {
            if !app.searches.terms.isEmpty {
                Section {
                    ForEach(app.searches.terms, id: \.self) { term in
                        Button { query = term } label: {
                            Label(term, systemImage: "clock.arrow.circlepath")
                        }
                        .foregroundStyle(.primary)
                    }
                } header: {
                    HStack {
                        Text("Recientes")
                        Spacer()
                        Button("Borrar") { Motion.run { app.searches.clear() } }
                            .font(.footnote)
                    }
                }
            }
            Section("Sugerencias") {
                ForEach(suggestions, id: \.self) { s in
                    Button { query = s } label: { Label(s, systemImage: "magnifyingglass") }
                        .foregroundStyle(.primary)
                }
            }
        }
        .listStyle(.insetGrouped)
    }
}

private struct SearchResults: View {
    let query: String
    @Environment(AppState.self) private var app
    @State private var sort = SearchSort.relevance
    @State private var section: String?
    /// Solo la marca propia de Bravo
    @State private var ownBrand = false

    var body: some View {
        let all = Catalog.shared.search(query, in: app.store)
        let sections = Array(Set(all.map(\.category))).sorted()
        // El filtro de marca solo sale si cambia algo: hay de las dos en los resultados
        let brandFilter = app.store == .bravo && all.contains(where: \.isBravo) && !all.allSatisfy(\.isBravo)
        let sorted = sort.apply(all.filter {
            (section == nil || $0.category == section) && (!ownBrand || !brandFilter || $0.isBravo)
        })
        Group {
            if all.isEmpty {
                ContentUnavailableView.search(text: query)
            } else {
                List {
                    Section {
                        ForEach(sorted) { TappableProductRow(product: $0) }
                    } header: {
                        filters(sections, brandFilter: brandFilter, count: sorted.count)
                    }
                }
                .listStyle(.plain)
            }
        }
        .onSubmit(of: .search) {
            if !all.isEmpty { app.searches.add(query) }
        }
        .onChange(of: query) { section = nil }
        .onChange(of: app.store) { section = nil }
    }

    private func filters(_ sections: [String], brandFilter: Bool, count: Int) -> some View {
        ScrollView(.horizontal) {
            HStack(spacing: 8) {
                Menu {
                    Picker("Ordenar", selection: $sort) {
                        ForEach(SearchSort.allCases) { Text($0.rawValue).tag($0) }
                    }
                } label: {
                    Label(sort.rawValue, systemImage: "arrow.up.arrow.down")
                }
                .buttonStyle(.bordered)
                if brandFilter {
                    Button { Motion.run(Motion.smooth) { ownBrand.toggle() } } label: {
                        Label("Marca Bravo", systemImage: ownBrand ? "checkmark" : "star")
                    }
                    .buttonStyle(.bordered)
                    .tint(ownBrand ? app.store.accent : .secondary)
                    .fontWeight(ownBrand ? .semibold : .regular)
                    .accessibilityAddTraits(ownBrand ? .isSelected : [])
                }
                if sections.count > 1 {
                    ForEach(sections, id: \.self) { s in
                        let on = section == s
                        Button(s) { Motion.run(Motion.smooth) { section = on ? nil : s } }
                            .buttonStyle(.bordered)
                            .tint(on ? app.store.accent : .secondary)
                            .fontWeight(on ? .semibold : .regular)
                    }
                }
                Text("\(count) resultados")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .monospacedDigit()
            }
            .controlSize(.small)
            .padding(.vertical, 6)
        }
        .scrollIndicators(.hidden)
        .textCase(nil)
    }
}
