import SwiftUI
import UserNotifications

/// Avisos locales de la 3.1 (sin servidor): las etapas estimadas del pedido se programan al
/// confirmarlo. La pantalla "Avisos" muestra los que ya llegaron.
struct AppNotice: Codable, Identifiable, Hashable {
    var id = UUID()
    let title: String
    let body: String
    let date: Date
    var orderId: String?
}

enum Notifier {
    static let enabledKey = "ajustes.avisosPedido"
    static let restockKey = "ajustes.avisosReponer"
    /// Un solo aviso de "se te está acabando" pendiente a la vez: cada vez se reemplaza
    private static let restockID = "reponer"
    private static let restockAction = "agregar"
    private static let feedKey = "avisos"

    static var isEnabled: Bool { UserDefaults.standard.object(forKey: enabledKey) as? Bool ?? true }

    /// Programa "preparando", "en camino" y "entregado/listo" según las estimaciones del pedido.
    static func schedule(for order: Order) async {
        // Sin conexión no se programa nada: se hace cuando el pedido se confirme
        guard isEnabled, !order.isWaitingForConnection else { return }
        let center = UNUserNotificationCenter.current()
        guard (try? await center.requestAuthorization(options: [.alert, .sound, .badge])) == true else { return }
        let track = OrderProgress(order: order)
        var items: [(Date, String, String)] = [
            (order.startedAt.addingTimeInterval(120), "Preparando tu pedido", "Estamos armando tu pedido \(order.id).")
        ]
        if order.mode == .delivery {
            items.append((order.startedAt.addingTimeInterval(OrderProgress.prepMinutes * 60), "Tu pedido va en camino",
                          "Llega cerca de las \(track.arrival.formatted(date: .omitted, time: .shortened))."))
        }
        items.append((track.arrival, order.mode == .pickup ? "Listo para recoger" : "Pedido entregado",
                      order.mode == .pickup ? "Tu pedido \(order.id) está listo en \(order.branch)." : "¿Cómo te fue? Califica tu entrega en Mis pedidos."))
        var feed = load()
        for (date, title, body) in items {
            let content = UNMutableNotificationContent()
            content.title = title
            content.body = body
            content.sound = .default
            content.userInfo = ["url": "bravova://pedido/\(order.id)"]
            let interval = max(1, date.timeIntervalSinceNow)
            let request = UNNotificationRequest(identifier: "\(order.id)-\(title)", content: content,
                                                trigger: UNTimeIntervalNotificationTrigger(timeInterval: interval, repeats: false))
            try? await center.add(request)
            feed.insert(AppNotice(title: title, body: body, date: date, orderId: order.id), at: 0)
        }
        save(Array(feed.prefix(60)))
    }

    /// Pedido borrado: sus avisos pendientes ya no deben llegar
    static func cancel(for order: Order) async {
        let center = UNUserNotificationCenter.current()
        let ids = await center.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix("\(order.id)-") }
        center.removePendingNotificationRequests(withIdentifiers: ids)
        save(load().filter { $0.orderId != order.id })
    }

    static var restockEnabled: Bool { UserDefaults.standard.object(forKey: restockKey) as? Bool ?? true }

    /// El botón "Añadir al carrito" del aviso de "se te está acabando" (recompra en un toque)
    static func registerCategories() {
        let add = UNNotificationAction(identifier: restockAction, title: "Añadir al carrito", options: [.foreground])
        UNUserNotificationCenter.current().setNotificationCategories([
            UNNotificationCategory(identifier: restockID, actions: [add], intentIdentifiers: []),
        ])
    }

    /// "Se te está acabando": deja programado solo el próximo aviso (reemplaza el anterior). Se
    /// recalcula al abrir la app y con cada pedido, así que siempre va con el historial al día.
    /// No pide permiso: si el cliente nunca aceptó avisos (se piden al hacer un pedido), no se programa.
    static func scheduleRestock(_ reminder: Restock.Reminder?) async {
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [restockID])
        guard restockEnabled, let reminder,
              await center.notificationSettings().authorizationStatus == .authorized else { return }
        let names = reminder.skus.compactMap { Catalog.shared.product(sku: $0)?.name }
        guard let first = names.first else { return }
        let content = UNMutableNotificationContent()
        content.title = "Se te está acabando"
        content.body = names.count == 1 ? "\(first). Tócalo para pedirlo de nuevo."
            : "\(first) y \(names.count - 1) más. Tócalo para pedirlos de nuevo."
        content.sound = .default
        content.categoryIdentifier = restockID
        content.userInfo = ["url": "bravova://reponer?tienda=\(reminder.store)",
                            "addUrl": "bravova://reponer?tienda=\(reminder.store)&agregar=1"]
        let parts = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: reminder.at)
        let request = UNNotificationRequest(identifier: restockID, content: content,
                                            trigger: UNCalendarNotificationTrigger(dateMatching: parts, repeats: false))
        try? await center.add(request)
    }

    static func load() -> [AppNotice] { Ports.persistence.load([AppNotice].self, key: feedKey) ?? [] }

    static func save(_ feed: [AppNotice]) { Ports.persistence.save(feed, key: feedKey) }
}

/// Abre bravova://pedido al tocar un aviso.
final class NoticeDelegate: NSObject, UNUserNotificationCenterDelegate {
    static let shared = NoticeDelegate()

    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification) async
        -> UNNotificationPresentationOptions { [.banner, .sound] }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        let info = response.notification.request.content.userInfo
        // "Añadir al carrito" del aviso de reponer lleva su propio enlace
        let key = response.actionIdentifier == "agregar" ? "addUrl" : "url"
        if let s = info[key] as? String,
           let url = URL(string: s), let action = RouteAction(url: url) {
            await MainActor.run { Router.shared.pending = action }
        }
    }
}

struct NoticesView: View {
    @Environment(AppState.self) private var app
    @AppStorage(Notifier.enabledKey) private var enabled = true
    @AppStorage(Notifier.restockKey) private var restock = true
    @State private var feed = Notifier.load()

    var body: some View {
        let arrived = feed.filter { $0.date <= .now }
        List {
            Section {
                Toggle("Avisos del pedido", isOn: $enabled)
            } footer: {
                Text("Te avisamos cuando tu pedido se prepara, sale y llega (según el tiempo estimado).")
            }
            Section {
                Toggle("Se te está acabando", isOn: $restock)
            } footer: {
                Text("Te avisamos cuando algo que compras seguido está por acabarse, según cada cuánto lo pides.")
            }
            if arrived.isEmpty {
                ContentUnavailableView("Sin avisos", systemImage: "bell",
                                       description: Text("Aquí verás los avisos de tus pedidos."))
            } else {
                ForEach(arrived) { n in
                    Button {
                        if let id = n.orderId, let o = app.orders.orders.first(where: { $0.id == id }) { app.trackingOrder = o }
                    } label: {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(n.title).font(.headline).foregroundStyle(.primary)
                            Text(n.body).font(.subheadline).foregroundStyle(.secondary)
                            Text(n.date.formatted(.relative(presentation: .named))).font(.caption).foregroundStyle(.tertiary)
                        }
                    }
                }
                .onDelete { idx in
                    let ids = Set(idx.map { arrived[$0].id })
                    feed.removeAll { ids.contains($0.id) }
                    Notifier.save(feed)
                }
            }
        }
        .navigationTitle("Avisos")
        .onChange(of: enabled) { _, on in
            if !on { UNUserNotificationCenter.current().removeAllPendingNotificationRequests() }
        }
    }
}
