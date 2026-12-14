import SwiftUI
import Observation

enum AppTab: String, Hashable {
    case home, catalog, bravia, bravisima, account
}

enum StoreMode: String, CaseIterable, Identifiable {
    case bravo, arca

    /// Todo lo que distingue a una tienda, en un solo lugar (sin ternarios repartidos)
    struct Profile {
        let title: String
        let shortName: String
        let subtitle: String
        let logo: String
        /// Tamaño del logo en la barra (el de 3.1)
        let logoSize: CGSize
        let accent: Color
        let skuPrefix: String
        let searchPrompt: String
        let braviaTitle: String
        let braviaPitch: String
    }

    private static let profiles: [StoreMode: Profile] = [
        .bravo: Profile(title: "Supermercados Bravo", shortName: "Bravo", subtitle: "Los expertos en vender barato",
                        logo: "logo_bravo", logoSize: CGSize(width: 118, height: 31), accent: Brand.bravoRed,
                        skuPrefix: "BRV", searchPrompt: "Buscar productos o marcas",
                        braviaTitle: "Compra con Bravo IA", braviaPitch: "Pídele recetas o una compra con tu presupuesto."),
        .arca: Profile(title: "El Arca Petshop", shortName: "El Arca", subtitle: "Nutrición y cuidado de mascotas",
                       logo: "logo_arca", logoSize: CGSize(width: 80, height: 34), accent: Brand.arcaTeal,
                       skuPrefix: "ARC", searchPrompt: "Buscar productos o mascotas",
                       braviaTitle: "Asesoría con Bravo IA", braviaPitch: "Pregunta por alimento y cuidado de tu mascota."),
    ]

    /// Tienda guardada como texto en pedidos y conversaciones ("bravo"/"arca")
    static func named(_ raw: String) -> StoreMode { StoreMode(rawValue: raw) ?? .bravo }

    var profile: Profile { Self.profiles[self]! }
    var id: String { rawValue }
    var title: String { profile.title }
    var subtitle: String { profile.subtitle }
    var logo: String { profile.logo }
    var accent: Color { profile.accent }
    var skuPrefix: String { profile.skuPrefix }

    /// Tienda a la que pertenece un SKU ("ARC-012" → El Arca)
    static func owning(sku: String) -> StoreMode {
        allCases.first { sku.hasPrefix($0.skuPrefix) } ?? .bravo
    }
}

/// Estado global de la app. Se irá llenando con el catálogo, el carrito, la cuenta, etc.
@MainActor
@Observable
final class AppState {
    var tab: AppTab
    var store: StoreMode {
        didSet { UserDefaults.standard.set(store.rawValue, forKey: Keys.store) }
    }

    /// Pedidos de la cuenta activa (o los hechos sin sesión cuando no hay sesión iniciada)
    var visibleOrders: [Order] {
        let uid = auth.user?.uid
        return orders.orders.filter { $0.owner == nil || (uid != nil && $0.owner == uid) }
    }

    /// Puntos Bravísima de los pedidos de Bravo hechos en BravoVa (saldo, movimientos y
    /// vencimientos), calculados con el historial real; nunca se siembra un valor de ejemplo.
    var bravisimaPoints: BravisimaPoints.Ledger { BravisimaPoints.ledger(orders: visibleOrders) }

    let cart = Cart()
    let orders = OrderHistory()
    let lists = ShoppingLists()
    let auth = AuthService()
    /// Pedidos (y con ellos los puntos) iguales en iOS y Android con la misma cuenta
    @ObservationIgnored private(set) lazy var orderSync = OrderCloudSync(orders: orders, cloud: FirestoreOrderCloud { [auth] in await auth.idToken() })
    let favorites = Favorites()
    let searches = SearchHistory()
    let priceAlerts = PriceAlerts()
    let addresses = SavedAddresses()
    /// Carrito compartido que llegó por enlace, esperando a que el cliente lo acepte
    var incomingCart: SharedCart?
    /// Ficha de producto abierta (hoja), desde cualquier pestaña
    var selectedProduct: Product? {
        didSet {
            if let p = selectedProduct { rememberViewed(p.sku) } else { zoomSource = nil }
        }
    }
    /// Tarjeta desde la que se abrió la ficha (para el zoom de ida y vuelta)
    var zoomSource: String?

    /// Abre la ficha creciendo desde la tarjeta tocada
    /// Cierra la sesión; si todo ya está en la nube, los pedidos de la cuenta salen del teléfono
    func signOut() {
        if let uid = auth.user?.uid { orderSync.signedOut(uid: uid) }
        auth.signOut()
    }

    func open(_ product: Product, from source: String) {
        zoomSource = source
        selectedProduct = product
    }
    /// Productos vistos hace poco (más reciente primero), guardados en el teléfono
    private(set) var recentSkus: [String] = UserDefaults.standard.stringArray(forKey: "recientes") ?? []
    var showCart = false
    /// Pedir el foco en la búsqueda de Inicio (atajo "Buscar")
    var focusSearch = false
    /// Desplazar Inicio hasta "Lo del día" (enlace bravova://ofertas)
    var scrollToDailyPicks = false
    /// Pregunta que llega por enlace bravova://bravia?q=… para enviarla a Bravo IA
    var braviaPrompt: String?
    /// Pedido cuyo seguimiento se muestra en hoja (desde un enlace o la Live Activity)
    var trackingOrder: Order?
    /// Aviso publicado desde BravDev para Inicio (ver RemoteUpdates)
    var notice: RemoteContent.Notice?

    /// Pedido más reciente que sigue en curso (para "Tu pedido va en camino")
    var activeOrder: Order? { visibleOrders.first { OrderProgress(order: $0).isActive } }
    var showScanner = false

    private enum Keys { static let store = "tienda" }

    init() {
        let defaults = UserDefaults.standard
        store = StoreMode(rawValue: defaults.string(forKey: Keys.store) ?? "") ?? .bravo
        // Las capturas del CI abren cada pestaña con el argumento "-tab <nombre>"
        tab = AppTab(rawValue: defaults.string(forKey: "tab") ?? "") ?? .home
    }

    private func rememberViewed(_ sku: String) {
        recentSkus.removeAll { $0 == sku }
        recentSkus.insert(sku, at: 0)
        if recentSkus.count > 20 { recentSkus.removeLast(recentSkus.count - 20) }
        UserDefaults.standard.set(recentSkus, forKey: "recientes")
    }

    /// "Lo de siempre": lo que más se ha pedido en esta tienda (por cantidad), del historial real.
    func usuals(for targetStore: StoreMode? = nil, limit: Int = 10) -> [Product] {
        let target = targetStore ?? store
        var count: [String: Double] = [:]
        for order in visibleOrders where order.store == target.rawValue {
            for line in order.lines { count[line.sku, default: 0] += line.qty }
        }
        return count.sorted { $0.value == $1.value ? $0.key < $1.key : $0.value > $1.value }
            .compactMap { Catalog.shared.availableProduct(sku: $0.key) }
            .prefix(limit).map { $0 }
    }

    /// Vistos hace poco que pertenecen a la tienda activa y siguen visibles
    var recentProducts: [Product] {
        recentSkus
            .compactMap { Catalog.shared.availableProduct(sku: $0) }
            .filter { StoreMode.owning(sku: $0.sku) == store }
    }

    /// Último pedido de la tienda activa, para "¿Repetimos tu última compra?"
    var lastOrder: Order? { visibleOrders.first { $0.store == store.rawValue } }

    /// Pone en el carrito las líneas del pedido que sigan en el catálogo y cambia a la tienda del
    /// pedido (su carrito es el que se ve). Devuelve cuántas líneas se pusieron.
    @discardableResult
    func reorder(_ order: Order) -> Int {
        store = StoreMode.named(order.store)
        var added = 0
        for line in order.lines where Catalog.shared.availableProduct(sku: line.sku) != nil {
            cart.add(line.sku, amount: line.qty)
            if let note = line.note { cart.setNote(line.sku, note) }
            added += 1
        }
        return added
    }

    // MARK: Se te está acabando

    /// Productos escondidos con "Ahora no" (sku → hasta cuándo)
    private(set) var restockSnoozes: [String: Date] = Ports.persistence.load([String: Date].self, key: "reponer.pospuestos") ?? [:] {
        didSet { Ports.persistence.save(restockSnoozes, key: "reponer.pospuestos") }
    }

    /// Ritmo de compra de cada producto pedido dos veces o más (de las dos tiendas, del historial real)
    var restockForecasts: [Restock.Forecast] {
        Restock.forecasts(Restock.purchases(visibleOrders).filter { Catalog.shared.product(sku: $0.sku) != nil })
    }

    /// Lo que se está acabando en una tienda y todavía no está en el carrito
    func restockDue(in store: StoreMode? = nil, now: Date = .now) -> [Restock.Forecast] {
        let shop = store ?? self.store
        return Restock.due(restockForecasts, store: shop.rawValue, now: now, snoozed: restockSnoozes,
                           inCart: Set(cart.quantities(shop).keys))
    }

    /// Cantidad que se sugiere: la de costumbre, llevada al paso de su unidad (1 o ½ lb)
    func restockAmount(_ f: Restock.Forecast) -> Double {
        Catalog.shared.product(sku: f.sku)?.saleUnit.normalized(f.usualQty) ?? f.usualQty
    }

    /// Un toque: pone en el carrito lo que se está acabando, con la cantidad de costumbre
    @discardableResult
    func addRestock(_ items: [Restock.Forecast]) -> Int {
        items.forEach { cart.add($0.sku, amount: restockAmount($0)) }
        return items.count
    }

    /// "Ahora no": se esconde media vuelta de su ciclo (lo vencido ya no se guarda)
    func snoozeRestock(_ f: Restock.Forecast) {
        let now = Date.now
        var next = restockSnoozes.filter { $0.value > now }
        next[f.sku] = Restock.snoozeUntil(f, now: now)
        restockSnoozes = next
    }

    /// Carrito que llega por enlace: cambia a su tienda y suma lo que sigue en el catálogo
    @discardableResult
    func receive(_ shared: SharedCart) -> Int {
        let lines = shared.lines()
        guard let first = lines.first else { return 0 }
        store = StoreMode.owning(sku: first.product.sku)
        lines.forEach { cart.add($0.product.sku, amount: $0.amount) }
        return lines.count
    }
}

enum AppConfig {
    /// Clave de Gemini inyectada al compilar (Info.plist ← ajuste GEMINI_API_KEY del CI).
    /// Si el secreto trae algo más alrededor (comillas, "GEMINI_API_KEY=", espacios), se toma solo
    /// la parte con forma de clave de Google (AIza + 35 caracteres).
    static let geminiKey: String = {
        let raw = (Bundle.main.object(forInfoDictionaryKey: "BravIAGeminiKey") as? String ?? "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        if let r = raw.range(of: "AIza[0-9A-Za-z_-]{35}", options: .regularExpression) { return String(raw[r]) }
        return raw.trimmingCharacters(in: CharacterSet(charactersIn: "\"' "))
    }()
}
