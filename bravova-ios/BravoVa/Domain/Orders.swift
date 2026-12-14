import Foundation
import Observation

enum FulfillmentMode: String, Codable, CaseIterable, Identifiable {
    case pickup, delivery
    var id: String { rawValue }
    var title: String { self == .pickup ? "Recoger en sucursal" : "Entrega a domicilio" }
    var symbol: String { self == .pickup ? "bag" : "box.truck" }
}

/// Formas de pago, las mismas de la app original: la billetera del teléfono y tarjeta. Efectivo y
/// tarjeta al recibir ya no se ofrecen; siguen aquí solo para leer los pedidos viejos.
enum PaymentOption: String, Codable, CaseIterable, Identifiable {
    case applePay, googlePay, card, cash, cardOnDelivery
    var id: String { rawValue }

    /// Lo que se ofrece en iOS (Google Pay es solo de Android)
    static let offered: [PaymentOption] = [.applePay, .card]

    private static let titles: [PaymentOption: String] = [
        .applePay: "Apple Pay", .googlePay: "Google Pay", .card: "Tarjeta de crédito o débito",
        .cash: "Efectivo", .cardOnDelivery: "Tarjeta al recibir",
    ]
    private static let symbols: [PaymentOption: String] = [
        .applePay: "wallet.pass", .googlePay: "wallet.pass", .card: "creditcard",
        .cash: "banknote", .cardOnDelivery: "creditcard",
    ]
    var title: String { Self.titles[self] ?? rawValue }
    var symbol: String { Self.symbols[self] ?? "creditcard" }
}

/// Opciones del pago de la 3.1 (horario, referencia, propina, comprobante fiscal, quien recibe).
struct OrderExtras: Codable, Hashable {
    var slot = OrderExtras.slots[0]
    var reference = ""
    var tip = 0
    /// B02 consumidor final, B01 crédito fiscal (pide RNC)
    var ncf = "B02"
    var rnc = ""
    /// Para quien paga desde el exterior: quién recibe en RD
    var recipient = ""
    var recipientPhone = ""
    var substitution = "similar"
    /// Envío publicado desde BravDev al confirmar (nil = se confirmaba al entregar)
    var deliveryFee: Int? = nil

    static let slots = ["Lo antes posible", "Hoy 2:00–4:00 pm", "Hoy 4:00–6:00 pm", "Hoy 6:00–8:00 pm", "Mañana 8:00–10:00 am"]
    static let tips = [0, 50, 100, 150]
}

struct OrderLine: Codable, Hashable {
    let sku: String
    let name: String
    /// Unidades, o libras si se vendía por peso (los pedidos de antes, en enteros, se leen igual)
    var qty: Double
    /// Precio por unidad o por libra
    let unitPrice: Int
    /// Opcionales para leer los pedidos de antes de la 4.3
    var byWeight: Bool? = nil
    var note: String? = nil
    /// Se añadió con el pedido ya hecho ("se me olvidó")
    var addedLater: Bool? = nil

    var sale: SaleUnit { byWeight == true ? .pound : .piece }
    var total: Int { SaleUnit.total(price: unitPrice, amount: qty) }
    /// "2 × Arroz" o "1½ lb · Yuca"
    var title: String { sale == .pound ? "\(sale.format(qty)) · \(name)" : "\(sale.format(qty)) × \(name)" }
}

/// Pedido guardado en el teléfono. BravoVa todavía no envía pedidos al sistema de la tienda,
/// así que el pedido es tu lista confirmada con precios del catálogo, lista para comprar.
struct Order: Codable, Identifiable, Hashable {
    let id: String
    let date: Date
    let store: String
    let mode: FulfillmentMode
    let branch: String
    let address: String
    let payment: PaymentOption
    var lines: [OrderLine]
    /// Opcional para que los pedidos guardados antes de la 3.2.1 se sigan leyendo
    var extras: OrderExtras?
    /// Calificación de la entrega (1–5), si el cliente la dio
    var rating: Int?
    /// Hecho sin conexión: espera a que vuelva internet para confirmarse (opcionales para leer
    /// los pedidos guardados antes de la 4.1)
    var waiting: Bool?
    var confirmedAt: Date?
    /// Código de 4 cifras para quien recibe (4.3)
    var pin: String?
    /// Punto exacto de entrega marcado en el mapa (4.3)
    var latitude: Double?
    var longitude: Double?
    /// Puntos Bravísima canjeados en este pedido, 1 punto = RD$1 (4.4)
    var pointsUsed: Int?
    /// Cuenta dueña del pedido (nil = hecho sin sesión) y cuándo cambió: para la nube (4.7)
    var owner: String?
    var updatedAt: Date?

    var isWaitingForConnection: Bool { waiting == true }
    /// Desde cuándo corre el seguimiento: al confirmarse, no al guardarse sin conexión
    var startedAt: Date { confirmedAt ?? date }
    var hasWeighed: Bool { lines.contains { $0.sale == .pound } }

    var subtotal: Int { lines.reduce(0) { $0 + $1.total } }
    var deliveryFee: Int { mode == .delivery ? extras?.deliveryFee ?? 0 : 0 }
    /// Lo que se descontó con puntos Bravísima
    var pointsDiscount: Int { pointsUsed ?? 0 }
    var total: Int { max(0, subtotal + (extras?.tip ?? 0) + deliveryFee - pointsDiscount) }
    var itemCount: Int { lines.reduce(0) { $0 + $1.sale.itemCount($1.qty) } }
    /// Bravísimo Club: 1 punto por cada RD$100 pagados (estimado; el club acredita en caja)
    var earnedPoints: Int { BravisimaPoints.earned(subtotal: subtotal, used: pointsDiscount) }
}

@Observable
final class OrderHistory {
    private(set) var orders: [Order] {
        didSet {
            save()
            if !applyingCloud { revision += 1 }
        }
    }
    /// Sube con cada cambio hecho en este teléfono (no con lo que llega de la nube): avisa que hay que sincronizar
    private(set) var revision = 0
    /// Pedidos borrados que la nube todavía no sabe (clave → cuándo, en milisegundos)
    private(set) var pendingDeletions: [String: Int64]
    private var applyingCloud = false
    private static let deletedKey = "pedidos.borrados"
    private static let key = "pedidos"
    private let store: PersistencePort

    init(store: PersistencePort = Ports.persistence) {
        self.store = store
        pendingDeletions = store.load([String: Int64].self, key: Self.deletedKey) ?? [:]
        orders = store.load([Order].self, key: Self.key) ?? []
    }

    @discardableResult
    func place(cart: Cart, store: StoreMode, mode: FulfillmentMode, branch: String,
               address: String, payment: PaymentOption, extras: OrderExtras? = nil,
               point: DeliveryPoint? = nil, online: Bool = true, pointsUsed: Int = 0,
               owner: String? = nil) -> Order {
        let lines = cart.lines(store).map(Self.line)
        // Número corto y único entre los pedidos guardados (se usa para borrar, calificar y seguir)
        var number = Int(Date().timeIntervalSince1970) % 1_000_000
        while orders.contains(where: { $0.id == "BV-\(number)" }) { number = (number + 1) % 1_000_000 }
        var order = Order(id: "BV-\(number)", date: .now, store: store.rawValue, mode: mode,
                          branch: branch, address: address, payment: payment, lines: lines, extras: extras)
        order.waiting = !online
        order.confirmedAt = online ? .now : nil
        order.pin = String(format: "%04d", Int.random(in: 0...9999))
        order.latitude = mode == .delivery ? point?.latitude : nil
        order.longitude = mode == .delivery ? point?.longitude : nil
        order.pointsUsed = pointsUsed > 0 ? pointsUsed : nil
        order.owner = owner
        order.updatedAt = .now
        orders.insert(order, at: 0)
        cart.clear(store)
        return order
    }

    /// "Se me olvidó": suma un producto a un pedido que todavía se está preparando. Si ya estaba,
    /// se suma a su línea; el total se recalcula con el precio de ahora.
    func add(_ product: Product, amount: Double, to orderID: String) {
        guard let i = orders.firstIndex(where: { $0.id == orderID }) else { return }
        let sale = product.saleUnit
        if let j = orders[i].lines.firstIndex(where: { $0.sku == product.sku }) {
            orders[i].lines[j].qty = sale.normalized(orders[i].lines[j].qty + amount)
            orders[i].lines[j].byWeight = sale == .pound ? true : nil
        } else {
            var line = Self.line(CartLine(product: product, amount: sale.normalized(amount), note: ""))
            line.addedLater = true
            orders[i].lines.append(line)
        }
        orders[i].updatedAt = .now
    }

    private static func line(_ l: CartLine) -> OrderLine {
        OrderLine(sku: l.product.sku, name: l.product.name, qty: l.amount, unitPrice: l.product.price,
                  byWeight: l.sale == .pound ? true : nil, note: l.note.isEmpty ? nil : l.note)
    }

    /// Volvió la conexión: confirma los pedidos que esperaban y los devuelve (para avisos y vibración)
    @discardableResult
    func confirmWaiting(now: Date = .now) -> [Order] {
        let ids = orders.indices.filter { orders[$0].isWaitingForConnection }
        for i in ids {
            orders[i].waiting = false
            orders[i].confirmedAt = now
            orders[i].updatedAt = now
        }
        return ids.map { orders[$0] }
    }

    func remove(_ order: Order) {
        let k = OrderSync.key(order)
        pendingDeletions[k] = OrderSync.millis(.now)
        orders.removeAll { OrderSync.key($0) == k || $0.id == order.id }
    }

    func rate(_ order: Order, stars: Int) {
        let k = OrderSync.key(order)
        guard let i = orders.firstIndex(where: { OrderSync.key($0) == k })
                ?? orders.firstIndex(where: { $0.id == order.id }) else { return }
        orders[i].rating = min(max(stars, 1), 5)
        orders[i].updatedAt = .now
    }

    /// Deja los pedidos como quedaron al mezclar con la nube (sin contar como cambio de este teléfono)
    func apply(_ result: OrderSync.Result) {
        guard result.changed else { return }
        applyingCloud = true
        orders = result.orders
        applyingCloud = false
    }

    /// La nube ya sabe de estos borrados
    func forgetDeletions(_ keys: [String]) {
        keys.forEach { pendingDeletions[$0] = nil }
        save()
    }

    /// Al cerrar sesión: quita del teléfono los pedidos de esa cuenta (siguen en su nube)
    func forget(uid: String) {
        guard orders.contains(where: { $0.owner == uid }) else { return }
        applyingCloud = true
        orders.removeAll { $0.owner == uid }
        applyingCloud = false
    }

    private func save() {
        store.save(orders, key: Self.key)
        store.save(pendingDeletions, key: Self.deletedKey)
    }
}
