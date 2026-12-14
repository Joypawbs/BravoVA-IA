import SwiftUI
import UIKit
import UserNotifications

/// Acciones que llegan de fuera de la app: enlaces bravova:// y atajos del ícono (3D Touch).
enum RouteAction: Equatable {
    case search, bravisima, reorder, cart, home, offers
    case bravia(String?)
    case product(String)
    /// Un pedido concreto (desde su aviso) o, sin número, el que va en curso
    case order(String?)
    /// Carrito que alguien compartió
    case sharedCart(SharedCart)
    /// "Se te está acabando" (desde su aviso): abre Inicio en esa tienda; con add, lo pone en el carrito
    case restock(store: String?, add: Bool)

    /// bravova://bravia?q=…, bravova://carrito, bravova://carrito?c=BRV-001*2,…, bravova://buscar,
    /// bravova://bravisima, bravova://repetir, bravova://producto/BRV-001, bravova://pedido/BV-123456,
    /// bravova://reponer?tienda=bravo (&agregar=1 lo pone en el carrito)
    init?(url: URL) {
        guard url.scheme == "bravova" else { return nil }
        let host = url.host() ?? ""
        let query = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems ?? []
        let q = query.first { $0.name == "q" }?.value
        let path = url.pathComponents.dropFirst().first.flatMap { $0.isEmpty ? nil : $0 }
        switch host {
        case "bravia": self = .bravia(q)
        case "carrito":
            let shared = query.first { $0.name == "c" }?.value.flatMap(SharedCart.init(code:))
            self = shared.map(RouteAction.sharedCart) ?? .cart
        case "buscar": self = .search
        case "bravisima": self = .bravisima
        case "repetir": self = .reorder
        case "pedido": self = .order(path)
        case "reponer":
            self = .restock(store: query.first { $0.name == "tienda" }?.value,
                            add: query.first { $0.name == "agregar" }?.value == "1")
        case "ofertas": self = .offers
        case "inicio": self = .home
        case "producto":
            guard let sku = path else { return nil }
            self = .product(sku)
        default: return nil
        }
    }

    init?(shortcut: String) {
        switch shortcut {
        case "buscar": self = .search
        case "bravisima": self = .bravisima
        case "repetir": self = .reorder
        default: return nil
        }
    }
}

@MainActor
@Observable
final class Router {
    static let shared = Router()
    var pending: RouteAction?
}

/// Recibe los atajos del ícono (al abrir en frío y con la app ya abierta).
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication, configurationForConnecting session: UISceneSession,
                     options: UIScene.ConnectionOptions) -> UISceneConfiguration {
        if let item = options.shortcutItem, let action = RouteAction(shortcut: item.type) {
            Task { @MainActor in Router.shared.pending = action }
        }
        UNUserNotificationCenter.current().delegate = NoticeDelegate.shared
        Notifier.registerCategories()
        let config = UISceneConfiguration(name: nil, sessionRole: session.role)
        config.delegateClass = SceneDelegate.self
        return config
    }
}

final class SceneDelegate: NSObject, UIWindowSceneDelegate {
    func windowScene(_ windowScene: UIWindowScene, performActionFor shortcutItem: UIApplicationShortcutItem,
                     completionHandler: @escaping (Bool) -> Void) {
        let action = RouteAction(shortcut: shortcutItem.type)
        Task { @MainActor in Router.shared.pending = action }
        completionHandler(action != nil)
    }
}

extension AppState {
    /// Ejecuta una acción del enrutador.
    func perform(_ action: RouteAction) {
        selectedProduct = nil
        showCart = false
        incomingCart = nil
        trackingOrder = nil
        showScanner = false
        switch action {
        case .search:
            tab = .home
            focusSearch = true
        case .bravisima:
            tab = .bravisima
        case .cart:
            showCart = true
        case .sharedCart(let shared):
            incomingCart = shared
        case .home:
            tab = .home
        case .offers:
            tab = .home
            scrollToDailyPicks = true
        case .order(let id):
            let exact = id.flatMap { id in visibleOrders.first { $0.id == id } }
            if let o = exact ?? activeOrder ?? visibleOrders.first { trackingOrder = o } else { tab = .account }
        case .reorder:
            if let order = lastOrder ?? visibleOrders.first {
                reorder(order)
                showCart = true
            } else {
                tab = .account
            }
        case .restock(let shop, let add):
            if let shop { store = StoreMode.named(shop) }
            tab = .home
            // Desde el botón del aviso: todo al carrito de una vez y se abre para revisarlo
            if add, addRestock(restockDue()) > 0 { showCart = true }
        case .bravia(let q):
            tab = .bravia
            if let q, !q.isBlank { braviaPrompt = q }
        case .product(let sku):
            if let p = Catalog.shared.availableProduct(sku: sku) {
                store = StoreMode.owning(sku: p.sku)
                selectedProduct = p
            }
        }
    }
}
