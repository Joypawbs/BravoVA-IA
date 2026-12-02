import SwiftUI

/// "Lo del día" (antes "ofertas del día" en la 3.1): cada día de la semana tiene su tema y
/// cinco productos del catálogo que rotan. Se muestran con su precio real: no se inventan
/// descuentos ni precios tachados.
enum DailyPicks {
    /// Tema del día y sus pasillos (de domingo a sábado)
    private struct Day {
        let theme: String
        let categories: Set<String>
    }

    private static let week: [StoreMode: [Day]] = [
        .bravo: [
            Day(theme: "Domingo familiar y de embutidos", categories: ["Embutidos", "Panes y galletas", "Snacks y dulces"]),
            Day(theme: "Lunes de frutas y vegetales", categories: ["Frutas y vegetales"]),
            Day(theme: "Martes de carnes y mariscos", categories: ["Carne res y cerdo", "Pescadería y mariscos"]),
            Day(theme: "Miércoles de despensa y bebidas", categories: ["Alimentación general", "Aceite y vinagres", "Agua y refrescos"]),
            Day(theme: "Jueves de lácteos y panadería", categories: ["Lácteos y huevos", "Panes y galletas"]),
            Day(theme: "Viernes de limpieza y hogar", categories: ["Hogar y limpieza"]),
            Day(theme: "Sábado de hogar y cuidado personal", categories: ["Hogar y limpieza", "Cuidado personal", "Bebés"]),
        ],
        .arca: [
            Day(theme: "Domingo de snacks y premios", categories: ["Alimentos Húmedos y Snacks", "Juguetes y Confort"]),
            Day(theme: "Lunes de aves y exóticos", categories: ["Aves, Peces y Exóticos"]),
            Day(theme: "Martes de alimentos secos", categories: ["Alimentos Secos"]),
            Day(theme: "Miércoles de húmedos y snacks", categories: ["Alimentos Húmedos y Snacks"]),
            Day(theme: "Jueves de salud veterinaria", categories: ["Salud y Cuidado Veterinario", "Farmacia y Suplementos"]),
            Day(theme: "Viernes de arena e higiene", categories: ["Hogar y Arena Sanitaria"]),
            Day(theme: "Sábado de mascotas y hogar", categories: ["Hogar y Arena Sanitaria", "Accesorios y Paseo", "Juguetes y Confort"]),
        ],
    ]
    static let dayNames = ["Domingo", "Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado"]

    static func picks(store: StoreMode, offset: Int, now: Date = .now) -> (title: String, theme: String, items: [Product]) {
        let cal = Calendar(identifier: .gregorian)
        let dayOfYear = (cal.ordinality(of: .day, in: .year, for: now) ?? 1) + offset
        let weekday = ((cal.component(.weekday, from: now) - 1 + offset) % 7 + 7) % 7
        guard let day = week[store]?[weekday] else { return ("", "", []) }
        let pool = Catalog.shared.products(for: store)
        var dayPool = pool.filter { day.categories.contains($0.category) }
        if dayPool.isEmpty { dayPool = pool }
        guard !dayPool.isEmpty else { return ("", "", []) }
        let base = (dayOfYear * 3) % dayPool.count
        let items = (0..<min(5, dayPool.count)).map { dayPool[(base + $0) % dayPool.count] }
        let title = offset == 0 ? "Hoy \(dayNames[weekday].lowercased())" : dayNames[weekday]
        return (title, day.theme, items)
    }
}

struct DailyPicksSection: View {
    @Environment(AppState.self) private var app
    @State private var offset = 0

    var body: some View {
        let day = DailyPicks.picks(store: app.store, offset: offset)
        if !day.items.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .firstTextBaseline) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Lo del día · \(day.title)")
                            .font(.title3.bold())
                            .contentTransition(.opacity)
                        Text(day.theme)
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    HStack(spacing: 4) {
                        Button { change(-1) } label: { Image(systemName: "chevron.left") }
                            .disabled(offset == 0)
                            .accessibilityLabel("Día anterior")
                        Button { change(1) } label: { Image(systemName: "chevron.right") }
                            .disabled(offset == 6)
                            .accessibilityLabel("Día siguiente")
                    }
                    .buttonStyle(.bordered)
                    .buttonBorderShape(.circle)
                    .controlSize(.small)
                }
                .padding(.horizontal)
                ScrollView(.horizontal) {
                    LazyHStack(spacing: 12) {
                        ForEach(day.items) { ProductCard(product: $0) }
                    }
                    .scrollTargetLayout()
                    .padding(.horizontal)
                }
                .scrollIndicators(.hidden)
                .scrollTargetBehavior(.viewAligned)
                // El vidrio del botón "+" sobresale de su marco: sin esto se ve cortado abajo
                .scrollClipDisabled()
            }
            .haptic(.selection, trigger: offset)
        }
    }

    private func change(_ d: Int) {
        withAnimation(.smooth) { offset = min(max(offset + d, 0), 6) }
    }
}

/// "Tu pedido va en camino" / "En ruta" (3.1): aparece mientras hay un pedido en curso.
struct ActiveOrderCard: View {
    @Environment(AppState.self) private var app

    var body: some View {
        if let order = app.activeOrder {
            TimelineView(.periodic(from: .now, by: 30)) { ctx in
                let track = OrderProgress(order: order)
                let stage = track.stage(at: ctx.date)
                Button { app.trackingOrder = order } label: {
                    HStack(spacing: 14) {
                        Image(systemName: track.symbol(stage))
                            .symbolVariant(.fill)
                            .font(.title3)
                            .foregroundStyle(.white)
                            .frame(width: 44, height: 44)
                            .background(app.store.accent, in: .circle)
                        VStack(alignment: .leading, spacing: 4) {
                            Text(stage == .onTheWay ? "Tu pedido va en camino" : track.title(stage)).font(.headline)
                            ProgressView(value: track.progress(at: ctx.date)).tint(app.store.accent)
                            Text("\(order.id) · cerca de las \(track.arrival.formatted(date: .omitted, time: .shortened))")
                                .font(.caption).foregroundStyle(.secondary)
                        }
                        Image(systemName: "chevron.right").foregroundStyle(.tertiary)
                    }
                    .padding(14)
                    .background(.background.secondary, in: .rect(cornerRadius: 18, style: .continuous))
                }
                .buttonStyle(.plain)
                .padding(.horizontal)
            }
        }
    }
}

/// Aviso de "bajó de precio" para los productos con alerta (precio real del catálogo).
struct PriceDropCard: View {
    @Environment(AppState.self) private var app

    var body: some View {
        let drops = app.priceAlerts.drops(in: .shared)
        if !drops.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                Label("Bajaron de precio", systemImage: "bell.badge.fill")
                    .font(.headline)
                    .foregroundStyle(.green)
                ForEach(drops, id: \.0.sku) { drop in
                    let (p, old) = drop
                    Button { app.selectedProduct = p } label: {
                        HStack {
                            Text(p.name).lineLimit(1)
                            Spacer()
                            Text(Money.rd(old)).strikethrough().foregroundStyle(.secondary)
                            Text(Money.rd(p.price)).bold()
                        }
                        .font(.subheadline)
                        .monospacedDigit()
                    }
                    .buttonStyle(.plain)
                }
                Button("Entendido") { drops.forEach { app.priceAlerts.acknowledge($0.0) } }
                    .font(.subheadline.weight(.semibold))
            }
            .padding(14)
            .background(.green.opacity(0.08), in: .rect(cornerRadius: 18, style: .continuous))
            .padding(.horizontal)
        }
    }
}

/// "¿Repetimos tu última compra?" con el último pedido real de esta tienda.
struct RepeatOrderCard: View {
    @Environment(AppState.self) private var app
    @State private var done = false

    var body: some View {
        if let order = app.lastOrder {
            HStack(spacing: 14) {
                Image(systemName: "arrow.clockwise")
                    .font(.title3.weight(.semibold))
                    .foregroundStyle(app.store.accent)
                    .frame(width: 44, height: 44)
                    .background(app.store.accent.opacity(0.12), in: .circle)
                VStack(alignment: .leading, spacing: 2) {
                    Text("¿Repetimos tu última compra?").font(.headline)
                    Text("\(order.itemCount) artículos · \(Money.rd(order.total)) · \(order.date.formatted(.dateTime.day().month()))")
                        .font(.subheadline).foregroundStyle(.secondary)
                }
                Spacer(minLength: 0)
                Button(done ? "Listo" : "Repetir") {
                    app.reorder(order)
                    withAnimation { done = true }
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.small)
                .disabled(done)
            }
            .padding(14)
            .background(.background.secondary, in: .rect(cornerRadius: 18, style: .continuous))
            .padding(.horizontal)
            .haptic(.success, trigger: done)
            // Otra tienda, otro "último pedido"
            .onChange(of: app.store) { done = false }
        }
    }
}

/// Carrusel simple con título (para "Lo de siempre" y "Vistos hace poco").
struct ProductRail: View {
    let title: String
    let subtitle: String
    let items: [Product]

    var body: some View {
        if !items.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(.title3.bold())
                    Text(subtitle).font(.subheadline).foregroundStyle(.secondary)
                }
                .padding(.horizontal)
                ScrollView(.horizontal) {
                    LazyHStack(spacing: 12) {
                        ForEach(items) { ProductCard(product: $0) }
                    }
                    .scrollTargetLayout()
                    .padding(.horizontal)
                }
                .scrollIndicators(.hidden)
                .scrollTargetBehavior(.viewAligned)
                // El vidrio del botón "+" sobresale de su marco: sin esto se ve cortado abajo
                .scrollClipDisabled()
            }
        }
    }
}

/// Combos de temporada de la 3.1 con productos elegidos uno a uno del catálogo real.
/// (Antes se buscaban por palabras y salían cosas como chips en vez de plátano verde,
/// o un jabón "de leche de coco" en las habichuelas con dulce.)
struct SeasonalCombo: Identifiable {
    let id: String
    let title: String
    let subtitle: String
    let skus: [String]

    static let all = [
        SeasonalCombo(id: "sancocho", title: "Todo para el sancocho", subtitle: "Carnes, víveres y sazón",
                      skus: ["BRV-075", "BRV-324", "BRV-085", "BRV-381", "BRV-083", "BRV-087", "BRV-062", "BRV-175"]),
        SeasonalCombo(id: "habichuelas_dulce", title: "Habichuelas con dulce", subtitle: "Para Semana Santa",
                      skus: ["BRV-055", "BRV-099", "BRV-361", "BRV-165", "BRV-060", "BRV-246", "BRV-013"]),
        SeasonalCombo(id: "nochebuena", title: "La cena de Nochebuena", subtitle: "Cerdo, telera y ensalada rusa",
                      skus: ["BRV-319", "BRV-433", "BRV-192", "BRV-191", "BRV-119", "BRV-185", "BRV-184", "BRV-073"]),
        SeasonalCombo(id: "desayuno", title: "Mangú completo", subtitle: "Los tres golpes",
                      skus: ["BRV-083", "BRV-001", "BRV-093", "BRV-096", "BRV-089"]),
    ]

    /// Los productos que siguen en el catálogo (si alguno sale del catálogo, el combo se achica)
    var products: [Product] { skus.compactMap { Catalog.shared.product(sku: $0) } }
}

struct SeasonalCombosSection: View {
    @Environment(AppState.self) private var app
    @State private var added: Set<String> = []

    var body: some View {
        let combos = SeasonalCombo.all.map { ($0, $0.products) }.filter { $0.1.count >= 3 }
        if !combos.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Combos de temporada").font(.title3.bold())
                    Text("Todo lo que necesitas con un toque").font(.subheadline).foregroundStyle(.secondary)
                }
                .padding(.horizontal)
                ScrollView(.horizontal) {
                    LazyHStack(spacing: 12) {
                        ForEach(combos, id: \.0.id) { combo, items in card(combo, items) }
                    }
                    .scrollTargetLayout()
                    .padding(.horizontal)
                }
                .scrollIndicators(.hidden)
                .scrollTargetBehavior(.viewAligned)
                // El vidrio del botón "+" sobresale de su marco: sin esto se ve cortado abajo
                .scrollClipDisabled()
            }
            .haptic(.success, trigger: added.count)
        }
    }

    private func card(_ combo: SeasonalCombo, _ items: [Product]) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(combo.title).font(.headline)
            Text(combo.subtitle).font(.subheadline).foregroundStyle(.secondary)
            HStack(spacing: -10) {
                ForEach(items.prefix(5)) { p in
                    ProductThumb(product: p)
                        .frame(width: 40, height: 40)
                        .background(.background, in: .rect(cornerRadius: 14))
                }
            }
            Text(items.map(\.name).joined(separator: " · "))
                .font(.caption)
                .foregroundStyle(.secondary)
                .lineLimit(2, reservesSpace: true)
            HStack {
                Text(Money.rd(items.reduce(0) { $0 + $1.price }))
                    .font(.subheadline.bold())
                    .monospacedDigit()
                Spacer()
                Button(added.contains(combo.id) ? "Agregado" : "Agregar todo") {
                    items.forEach { app.cart.change($0.sku, by: 1) }
                    withAnimation { _ = added.insert(combo.id) }
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.small)
                // Una vez por combo: tocar de nuevo no duplica el carrito
                .disabled(added.contains(combo.id))
            }
        }
        .padding(14)
        .frame(width: 250, alignment: .leading)
        .background(.background.secondary, in: .rect(cornerRadius: 18, style: .continuous))
        .accessibilityElement(children: .contain)
    }
}
