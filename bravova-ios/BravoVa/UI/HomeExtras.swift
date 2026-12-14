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
            Day(theme: "Domingo familiar y de embutidos", categories: ["Embutidos", "Panes y galletas", "Picaderas, Snacks, Chips"]),
            Day(theme: "Lunes de frutas y vegetales", categories: ["Frutas y vegetales", "Víveres"]),
            Day(theme: "Martes de pollo y mariscos", categories: ["Pollo y aves", "Pescados y mariscos"]),
            Day(theme: "Miércoles de despensa y bebidas", categories: ["Alimentación general", "Aceites y vinagres", "Agua y refrescos"]),
            Day(theme: "Jueves de lácteos y panadería", categories: ["Lácteos", "Panes y galletas"]),
            Day(theme: "Viernes de bodega y picaderas", categories: ["Bodega (Vinos 3X2)", "Picaderas, Snacks, Chips", "Aceitunas y encurtidos"]),
            Day(theme: "Sábado de cocina, bebés y vida sana", categories: ["Desechables", "Bebés", "Vida sana", "Comida mascotas"]),
        ],
        .arca: [
            Day(theme: "Domingo de treats y accesorios", categories: ["Treats caninos", "Accesorios caninos", "Accesorios felinos y otros"]),
            Day(theme: "Lunes de acuario y otras mascotas", categories: ["Acuario", "Alimentos otras mascotas"]),
            Day(theme: "Martes de nutrición canina", categories: ["Pro Plan caninos", "Royal Canin caninos", "Taste of the Wild caninos"]),
            Day(theme: "Miércoles de gatos felices", categories: ["Alimentos felinos", "Accesorios felinos y otros"]),
            Day(theme: "Jueves de salud y bienestar", categories: ["Salud y bienestar"]),
            Day(theme: "Viernes de higiene y cuidado", categories: ["Higiene caninos", "Higiene felinos"]),
            Day(theme: "Sábado de ofertas y paseos", categories: ["OFERTAS", "Accesorios caninos", "Treats caninos"]),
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
            VStack(alignment: .leading, spacing: Space.m) {
                SectionHeader(title: "Lo del día · \(day.title)", subtitle: day.theme) {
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
                Carousel(items: day.items) { ProductCard(product: $0) }
                    // Cada día entra deslizándose desde el lado hacia el que se avanza
                    .id(offset)
                    .transition(.asymmetric(insertion: .move(edge: forward ? .trailing : .leading).combined(with: .opacity),
                                            removal: .opacity))
            }
            .haptic(.selection, trigger: offset)
        }
    }

    @State private var forward = true

    private func change(_ d: Int) {
        forward = d > 0
        Motion.run(Motion.smooth) { offset = min(max(offset + d, 0), 6) }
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
                if stage != .done {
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
                                Text(stage == .waiting
                                     ? "\(order.id) · se confirma al volver internet"
                                     : "\(order.id) · cerca de las \(track.arrival.formatted(date: .omitted, time: .shortened))")
                                    .font(.caption).foregroundStyle(.secondary)
                            }
                            Image(systemName: "chevron.right").foregroundStyle(.tertiary)
                        }
                        .padding(Space.m + 2)
                        .surface(Radius.card, tint: app.store.accent)
                    }
                    .pressable()
                    .padding(.horizontal)
                    // Cada vez que el pedido avanza de etapa se siente un doble toque
                    .onChange(of: stage) { Haptics.shared.play(.stageChange) }
                }
            }
        }
    }
}

/// Aviso de "bajó de precio" para los productos con alerta (precio real del catálogo).
/// Aviso de la tienda publicado desde BravDev (horarios, ofertas, cierres). Se puede cerrar;
/// vuelve a salir solo si el aviso cambia.
struct NoticeCard: View {
    @Environment(AppState.self) private var app
    @AppStorage("aviso.cerrado") private var dismissed = ""

    var body: some View {
        if let notice = app.notice, notice.active, key(notice) != dismissed {
            HStack(alignment: .top, spacing: Space.m) {
                Image(systemName: "megaphone.fill")
                    .font(.title3)
                    .foregroundStyle(app.store.accent)
                    .symbolEffect(.bounce, options: .nonRepeating)
                VStack(alignment: .leading, spacing: 4) {
                    if !notice.title.isEmpty { Text(notice.title).font(.headline) }
                    if !notice.message.isEmpty {
                        Text(notice.message).font(.subheadline).foregroundStyle(.secondary)
                    }
                }
                Spacer(minLength: 0)
                Button {
                    Motion.run(Motion.snappy) { dismissed = key(notice) }
                } label: {
                    Image(systemName: "xmark").font(.footnote.weight(.bold)).foregroundStyle(.secondary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Cerrar aviso")
            }
            .padding(Space.m + 2)
            .surface(Radius.card, tint: app.store.accent)
            .padding(.horizontal)
            .transition(.move(edge: .top).combined(with: .opacity))
        }
    }

    private func key(_ n: RemoteContent.Notice) -> String { n.title + "|" + n.message }
}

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
            .padding(Space.m + 2)
            .surface(Radius.card, tint: .green)
            .padding(.horizontal)
        }
    }
}

/// "Se te está acabando": lo que se compra con regularidad y, según cada cuánto se pide, está por
/// acabarse (ver Domain/Restock.swift). Cada producto se suma con su cantidad de costumbre, o todo
/// de un toque; "Ahora no" lo esconde media vuelta de su ciclo.
struct RestockCard: View {
    @Environment(AppState.self) private var app

    var body: some View {
        // Se recalcula con cada cambio del carrito, los pedidos o "Ahora no" (los días cambian despacio)
        let now = Date.now
        let due = app.restockDue(now: now)
        if !due.isEmpty { card(due, now: now) }
    }

    private func card(_ due: [Restock.Forecast], now: Date) -> some View {
        let shown = Array(due.prefix(4))
        let total = due.reduce(0) { sum, f in
            sum + (Catalog.shared.product(sku: f.sku).map { SaleUnit.total(price: $0.price, amount: app.restockAmount(f)) } ?? 0)
        }
        return VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                Image(systemName: "arrow.triangle.2.circlepath").foregroundStyle(app.store.accent)
                VStack(alignment: .leading, spacing: 0) {
                    Text("Se te está acabando").font(.headline)
                    Text("Según cada cuánto lo pides").font(.caption).foregroundStyle(.secondary)
                }
            }
            ForEach(shown) { f in
                if let p = Catalog.shared.product(sku: f.sku) { row(f, p, now: now) }
            }
            if due.count > shown.count {
                Text("Y \(due.count - shown.count) más").font(.caption).foregroundStyle(.secondary)
            }
            if due.count > 1 {
                Button {
                    app.addRestock(due)
                    Haptics.shared.play(.bulkAdd)
                } label: {
                    Label("Agregar todo · \(Money.rd(total))", systemImage: "cart.badge.plus")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.small)
            }
        }
        .padding(Space.m + 2)
        .surface(Radius.card, tint: app.store.accent)
        .padding(.horizontal)
        .transition(.opacity)
    }

    private func row(_ f: Restock.Forecast, _ p: Product, now: Date) -> some View {
        let amount = app.restockAmount(f)
        return HStack(spacing: 10) {
            Button { app.selectedProduct = p } label: {
                HStack(spacing: 10) {
                    ProductThumb(product: p)
                        .frame(width: 40, height: 40)
                        .background(.background, in: .rect(cornerRadius: 12))
                    VStack(alignment: .leading, spacing: 1) {
                        Text(p.name).font(.subheadline).lineLimit(1)
                        Text("\(Restock.status(f.daysLeft(now))) · cada ~\(f.everyDays) días")
                            .font(.caption).foregroundStyle(.secondary)
                    }
                    Spacer(minLength: 0)
                }
                .contentShape(.rect)
            }
            .buttonStyle(.plain)
            Button {
                Motion.run(Motion.snappy) { app.snoozeRestock(f) }
            } label: {
                Image(systemName: "xmark").font(.footnote.weight(.bold)).foregroundStyle(.tertiary)
                    .frame(width: 28, height: 28)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Ahora no: \(p.name)")
            Button("+\(p.saleUnit.format(amount))") {
                Motion.run(Motion.snappy) { _ = app.addRestock([f]) }
                Haptics.shared.play(.addToCart)
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.small)
            .accessibilityLabel("Agregar \(p.saleUnit.format(amount)) de \(p.name) al carrito")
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
                    Haptics.shared.play(.bulkAdd)
                    Motion.run(Motion.bouncy) { done = true }
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.small)
                .disabled(done)
            }
            .padding(Space.m + 2)
            .surface(Radius.card)
            .padding(.horizontal)
            // Otra tienda, otro pedido o carrito vaciado: vuelve a dejar repetir
            .onChange(of: app.store) { done = false }
            .onChange(of: app.lastOrder?.id) { done = false }
            .onChange(of: app.cart.itemCount(app.store) == 0) { _, empty in if empty { done = false } }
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
            VStack(alignment: .leading, spacing: Space.m) {
                SectionHeader(title, subtitle: subtitle)
                Carousel(items: items) { ProductCard(product: $0) }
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
        SeasonalCombo(id: "sancocho", title: "Todo para el sancocho", subtitle: "Pollo, víveres y sazón",
                      skus: ["BRV-6607", "BRV-2441", "BRV-2060", "BRV-8481", "BRV-32304", "BRV-5206", "BRV-25300"]),
        SeasonalCombo(id: "habichuelas_dulce", title: "Habichuelas con dulce", subtitle: "Para Semana Santa",
                      skus: ["BRV-32620", "BRV-28363", "BRV-31186", "BRV-4717", "BRV-29866", "BRV-2210", "BRV-4555"]),
        SeasonalCombo(id: "nochebuena", title: "La cena de Nochebuena", subtitle: "Telera, ensalada rusa, uvas y sidra",
                      skus: ["BRV-32656", "BRV-4787", "BRV-2860", "BRV-27306", "BRV-5787", "BRV-14198", "BRV-2827"]),
        SeasonalCombo(id: "desayuno", title: "Mangú completo", subtitle: "Los tres golpes",
                      skus: ["BRV-8481", "BRV-1389", "BRV-2617", "BRV-30158", "BRV-7556"]),
    ]

    /// Los productos que siguen en el catálogo (si alguno sale del catálogo, el combo se achica)
    var products: [Product] { skus.compactMap { Catalog.shared.availableProduct(sku: $0) } }
}

struct SeasonalCombosSection: View {
    @Environment(AppState.self) private var app
    @State private var added: Set<String> = []

    var body: some View {
        let combos = SeasonalCombo.all.map { ($0, $0.products) }.filter { $0.1.count >= 3 }
        if !combos.isEmpty {
            VStack(alignment: .leading, spacing: Space.m) {
                SectionHeader("Combos de temporada", subtitle: "Todo lo que necesitas con un toque")
                Carousel(items: combos.map(ResolvedCombo.init)) { card($0.combo, $0.items) }
            }
            .onChange(of: app.store) { added.removeAll() }
            .onChange(of: app.cart.itemCount(app.store) == 0) { _, empty in if empty { added.removeAll() } }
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
                    items.forEach { app.cart.add($0.sku, amount: 1) }
                    Haptics.shared.play(.bulkAdd)
                    Motion.run(Motion.bouncy) { _ = added.insert(combo.id) }
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.small)
                // Una vez por combo: tocar de nuevo no duplica el carrito
                .disabled(added.contains(combo.id))
            }
        }
        .padding(Space.l)
        .frame(width: 250, alignment: .leading)
        .surface(Radius.panel)
        .accessibilityElement(children: .contain)
    }
}

/// Combo con sus productos ya resueltos (para el carrusel)
private struct ResolvedCombo: Identifiable {
    let combo: SeasonalCombo
    let items: [Product]
    var id: String { combo.id }
    init(_ pair: (SeasonalCombo, [Product])) { (combo, items) = pair }
}
