import SwiftUI
import MapKit
import ActivityKit

/// Etapas del pedido. BravoVa no recibe la ubicación del repartidor, así que la etapa se
/// estima con la hora del pedido y el tiempo de la ruta de Apple Maps (y se dice así).
struct OrderProgress {
    enum Stage: Int, CaseIterable { case waiting, received, preparing, onTheWay, done }

    let order: Order
    var travelMinutes: Int = 20
    static let prepMinutes = 25.0

    func stage(at now: Date = .now) -> Stage {
        if order.isWaitingForConnection { return .waiting }
        let m = now.timeIntervalSince(order.startedAt) / 60
        if m < 2 { return .received }
        if m < Self.prepMinutes { return .preparing }
        if order.mode == .pickup { return .done }
        return m < Self.prepMinutes + Double(travelMinutes) ? .onTheWay : .done
    }

    func progress(at now: Date = .now) -> Double {
        guard !order.isWaitingForConnection else { return 0 }
        let total = Self.prepMinutes + (order.mode == .pickup ? 0 : Double(travelMinutes))
        return min(max(now.timeIntervalSince(order.startedAt) / 60 / total, 0), 1)
    }

    var arrival: Date {
        order.startedAt.addingTimeInterval((Self.prepMinutes + (order.mode == .pickup ? 0 : Double(travelMinutes))) * 60)
    }

    func title(_ s: Stage) -> String {
        switch s {
        case .waiting: "Esperando conexión"
        case .received: "Pedido recibido"
        case .preparing: "Preparando tu pedido"
        case .onTheWay: "En camino"
        case .done: order.mode == .pickup ? "Listo para recoger" : "Entregado"
        }
    }

    func symbol(_ s: Stage) -> String {
        switch s {
        case .waiting: "wifi.slash"
        case .received: "checkmark.seal"
        case .preparing: "basket"
        case .onTheWay: "scooter"
        case .done: order.mode == .pickup ? "bag" : "house"
        }
    }

    var stages: [Stage] {
        let base: [Stage] = order.mode == .pickup ? [.received, .preparing, .done] : [.received, .preparing, .onTheWay, .done]
        return order.isWaitingForConnection ? [.waiting] + base : base
    }
    /// En curso: esperando conexión (sin límite) o confirmado hace menos de 6 horas
    var isActive: Bool {
        order.isWaitingForConnection || (stage() != .done && Date.now.timeIntervalSince(order.startedAt) < 6 * 3600)
    }

    /// "Se me olvidó algo": se puede sumar mientras el pedido no ha salido
    static func allowsAdditions(in stage: Stage) -> Bool { [.waiting, .received, .preparing].contains(stage) }
    var acceptsAdditions: Bool { Self.allowsAdditions(in: stage()) }
}

struct TrackingView: View {
    let order: Order
    @Environment(AppState.self) private var app
    @State private var origin: MKMapItem?
    @State private var destination: MKMapItem?
    @State private var route: MKRoute?
    @State private var position: MapCameraPosition = .automatic
    @State private var travel = 20

    var body: some View {
        // El pedido vivo del historial: si estaba esperando conexión, aquí se ve confirmarse
        let live = app.orders.orders.first { $0.id == order.id } ?? order
        let track = OrderProgress(order: live, travelMinutes: travel)
        TimelineView(.periodic(from: .now, by: 30)) { ctx in
            let stage = track.stage(at: ctx.date)
            List {
                Section {
                    Map(position: $position) {
                        if let origin { Marker(origin.name ?? "Sucursal", systemImage: "storefront", coordinate: origin.location.coordinate).tint(app.store.accent) }
                        if let destination { Marker("Entrega", systemImage: "house.fill", coordinate: destination.location.coordinate) }
                        if let route { MapPolyline(route).stroke(app.store.accent, lineWidth: 5) }
                    }
                    .frame(height: 240)
                    .listRowInsets(EdgeInsets())
                }
                Section {
                    ForEach(track.stages, id: \.self) { s in
                        let reached = s.rawValue <= stage.rawValue
                        Label {
                            Text(track.title(s)).fontWeight(s == stage ? .semibold : .regular)
                        } icon: {
                            Image(systemName: track.symbol(s))
                                .symbolVariant(reached ? .fill : .none)
                                .foregroundStyle(reached ? app.store.accent : .secondary)
                        }
                    }
                    if stage != .done && stage != .waiting {
                        LabeledContent(order.mode == .pickup ? "Listo cerca de las" : "Llega cerca de las",
                                       value: track.arrival.formatted(date: .omitted, time: .shortened))
                    }
                } header: {
                    Text("Estado")
                } footer: {
                    Text(stage == .waiting
                         ? "Lo hiciste sin conexión. Se confirma solo en cuanto vuelva internet (con BravoVa abierta) y desde ese momento empieza el seguimiento."
                         : "Estimado con la hora del pedido y la ruta de Apple Maps. La tienda confirma por teléfono si hay cambios.")
                }
                if OrderProgress.allowsAdditions(in: stage) {
                    Section {
                        Button { adding = true } label: {
                            Label("Se me olvidó algo", systemImage: "cart.badge.plus")
                        }
                    } footer: {
                        Text("Mientras se prepara puedes sumar productos a este pedido.")
                    }
                }
                if let pin = live.pin {
                    DeliveryCodeSection(pin: pin)
                }
                Section {
                    if let origin {
                        Button { origin.openInMaps(launchOptions: [MKLaunchOptionsDirectionsModeKey: MKLaunchOptionsDirectionsModeDriving]) } label: {
                            Label(order.mode == .pickup ? "Cómo llegar a la sucursal" : "Ver la sucursal en Mapas", systemImage: "map")
                        }
                    }
                    ShareLink(item: shareText(track.title(stage), track.arrival, pin: live.pin)) {
                        Label("Compartir por WhatsApp", systemImage: "square.and.arrow.up")
                    }
                }
            }
            .onChange(of: stage, initial: true) { _, s in LiveOrder.update(order: live, track: track, stage: s) }
            .onChange(of: travel) { _, _ in LiveOrder.update(order: live, track: track, stage: track.stage()) }
        }
        .navigationTitle("Pedido \(order.id)")
        .navigationBarTitleDisplayMode(.inline)
        .task { await locate() }
        .sheet(isPresented: $adding) { AddToOrderView(order: order) }
    }

    @State private var adding = false

    /// Para quien recibe (por ejemplo, si pagas desde el exterior): estado, hora y código
    private func shareText(_ stage: String, _ arrival: Date, pin: String?) -> String {
        let code = pin.map { " Código de entrega: \($0)." } ?? ""
        let etaLabel = order.mode == .pickup ? "Listo cerca de las" : "Llega cerca de las"
        return "Mi pedido \(order.id) de \(StoreMode.named(order.store).profile.shortName): \(stage). \(etaLabel) \(arrival.formatted(date: .omitted, time: .shortened)).\(code)"
    }

    /// Busca la sucursal y la dirección en Apple Maps y calcula la ruta en carro.
    private func locate() async {
        let region = MKCoordinateRegion(center: .init(latitude: 18.47, longitude: -69.93),
                                        span: .init(latitudeDelta: 1.5, longitudeDelta: 1.5))
        // Sucursal elegida si la hay; si no, el nombre completo de la tienda
        let store = StoreMode.named(order.store)
        let branchQuery = store == .bravo && !order.branch.isBlank ? "Supermercados \(order.branch)" : store.title
        origin = await search(branchQuery, region)
        // La puerta marcada en el mapa manda; si no se marcó, se busca lo escrito
        if order.mode == .delivery, let lat = order.latitude, let lon = order.longitude {
            destination = MKMapItem(location: CLLocation(latitude: lat, longitude: lon), address: nil)
        } else if order.mode == .delivery, !order.address.isBlank {
            destination = await search(order.address + ", República Dominicana", region)
        }
        guard let origin else { return }
        if let destination {
            let req = MKDirections.Request()
            req.source = origin
            req.destination = destination
            req.transportType = .automobile
            if let r = try? await MKDirections(request: req).calculate().routes.first {
                route = r
                travel = max(5, Int(r.expectedTravelTime / 60))
                position = .rect(r.polyline.boundingMapRect.insetBy(dx: -800, dy: -800))
            }
        } else {
            position = .item(origin)
        }
    }

    private func search(_ q: String, _ region: MKCoordinateRegion) async -> MKMapItem? {
        let req = MKLocalSearch.Request()
        req.naturalLanguageQuery = q
        req.region = region
        return try? await MKLocalSearch(request: req).start().mapItems.first
    }
}

/// Pedido en vivo en la pantalla de bloqueo y la Dynamic Island (se actualiza mientras la app corre).
enum LiveOrder {
    static func update(order: Order, track: OrderProgress, stage: OrderProgress.Stage) {
        // Sin confirmar todavía no hay tiempos reales que mostrar en la pantalla de bloqueo
        guard stage != .waiting, ActivityAuthorizationInfo().areActivitiesEnabled else { return }
        let eta = max(0, Int(track.arrival.timeIntervalSinceNow / 60))
        let state = BravoDeliveryAttributes.ContentState(stage: track.title(stage), etaMinutes: eta,
                                                         progress: track.progress(), arrival: track.arrival)
        let content = ActivityContent(state: state, staleDate: track.arrival.addingTimeInterval(1800))
        Task {
            if let current = Activity<BravoDeliveryAttributes>.activities.first(where: { $0.attributes.orderId == order.id }) {
                if stage == .done { await current.end(content, dismissalPolicy: .after(.now.addingTimeInterval(900))) }
                else { await current.update(content) }
            } else if stage != .done {
                let attrs = BravoDeliveryAttributes(orderId: order.id, branch: order.mode == .pickup ? order.branch : "Entrega a domicilio")
                _ = try? Activity.request(attributes: attrs, content: content)
            }
        }
    }

    /// Quita el pedido de la pantalla de bloqueo (al borrarlo de la cuenta)
    static func end(orderId: String) {
        Task {
            for activity in Activity<BravoDeliveryAttributes>.activities where activity.attributes.orderId == orderId {
                await activity.end(nil, dismissalPolicy: .immediate)
            }
        }
    }
}
