import SwiftUI
import MapKit

/// Mis direcciones (Cuenta): casa, trabajo… cada una con su referencia y su punto en el mapa.
struct AddressesView: View {
    @Environment(AppState.self) private var app

    var body: some View {
        Group {
            if app.addresses.all.isEmpty {
                ContentUnavailableView {
                    Label("Sin direcciones", systemImage: "mappin.and.ellipse")
                } description: {
                    Text("Guarda dónde recibes tus pedidos y marca tu puerta en el mapa.")
                } actions: {
                    NavigationLink { AddressEditor(address: nil) } label: { Text("Añadir dirección") }
                        .buttonStyle(.glassProminent)
                }
            } else {
                List {
                    ForEach(app.addresses.all) { address in
                        NavigationLink { AddressEditor(address: address) } label: { AddressRow(address: address) }
                    }
                    .onDelete { idx in idx.map { app.addresses.all[$0].id }.forEach(app.addresses.remove) }
                }
            }
        }
        .navigationTitle("Mis direcciones")
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                NavigationLink { AddressEditor(address: nil) } label: { Image(systemName: "plus") }
                    .accessibilityLabel("Nueva dirección")
            }
        }
    }
}

struct AddressRow: View {
    let address: SavedAddress

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 6) {
                Text(address.title).font(.headline)
                if address.point != nil {
                    Image(systemName: "mappin.circle.fill")
                        .foregroundStyle(.secondary)
                        .accessibilityLabel("Con punto en el mapa")
                }
            }
            Text(address.text).font(.subheadline).foregroundStyle(.secondary).lineLimit(2)
        }
    }
}

/// Crear o cambiar una dirección. El punto se marca tocando el mapa, buscando lo escrito o con la
/// ubicación actual; así no depende de cómo se escriba la dirección.
struct AddressEditor: View {
    let address: SavedAddress?
    var onSave: (SavedAddress) -> Void = { _ in }
    @Environment(AppState.self) private var app
    @Environment(\.dismiss) private var dismiss
    @State private var draft = SavedAddress(name: "", text: "")
    @State private var camera: MapCameraPosition = .region(Self.santoDomingo)
    @State private var locating = false
    @State private var hint: String?

    private static let santoDomingo = MKCoordinateRegion(center: .init(latitude: 18.4861, longitude: -69.9312),
                                                         span: .init(latitudeDelta: 0.12, longitudeDelta: 0.12))

    var body: some View {
        Form {
            Section {
                TextField("Nombre (Casa, Trabajo…)", text: $draft.name)
                TextField("Dirección: calle, número, sector", text: $draft.text, axis: .vertical)
                    .textContentType(.fullStreetAddress)
                    .lineLimit(2...4)
                TextField("Referencia (ej. frente al colmado, portón verde)", text: $draft.reference, axis: .vertical)
                    .lineLimit(1...3)
            }
            Section {
                MapReader { proxy in
                    Map(position: $camera) {
                        if let p = draft.point {
                            Marker(draft.title, systemImage: "house.fill",
                                   coordinate: CLLocationCoordinate2D(latitude: p.latitude, longitude: p.longitude))
                                .tint(app.store.accent)
                        }
                    }
                    .onTapGesture { screen in
                        guard let c = proxy.convert(screen, from: .local) else { return }
                        Motion.run(Motion.snappy) { draft.point = DeliveryPoint(latitude: c.latitude, longitude: c.longitude) }
                        Haptics.shared.play(.addToCart)
                    }
                }
                .frame(height: 240)
                .listRowInsets(EdgeInsets())
                Button { Task { await findTypedAddress() } } label: {
                    Label("Buscar lo escrito en el mapa", systemImage: "magnifyingglass")
                }
                .disabled(draft.text.isBlank)
                Button { Task { await useCurrentLocation() } } label: {
                    HStack {
                        Label("Usar mi ubicación actual", systemImage: "location")
                        if locating { Spacer(); ProgressView() }
                    }
                }
                .disabled(locating)
            } header: {
                Text("Tu puerta en el mapa")
            } footer: {
                Text(hint ?? (draft.point == nil
                              ? "Toca el mapa donde está tu puerta. Es opcional, pero evita vueltas."
                              : "Punto marcado. Toca otro lugar del mapa para moverlo."))
            }
        }
        .keyboardDismissable()
        .navigationTitle(address == nil ? "Nueva dirección" : draft.title)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button("Guardar") {
                    app.addresses.upsert(draft)
                    onSave(draft)
                    dismiss()
                }
                .disabled(draft.text.isBlank)
            }
        }
        .onAppear {
            guard let address else { return }
            draft = address
            if let p = address.point { camera = .region(Self.region(around: p)) }
        }
    }

    private static func region(around p: DeliveryPoint) -> MKCoordinateRegion {
        MKCoordinateRegion(center: .init(latitude: p.latitude, longitude: p.longitude),
                           span: .init(latitudeDelta: 0.004, longitudeDelta: 0.004))
    }

    /// Busca lo escrito en Apple Maps y pone ahí el punto (se puede mover tocando el mapa)
    private func findTypedAddress() async {
        let request = MKLocalSearch.Request()
        request.naturalLanguageQuery = draft.text + ", República Dominicana"
        request.region = Self.santoDomingo
        guard let item = try? await MKLocalSearch(request: request).start().mapItems.first else {
            hint = "No se encontró en el mapa. Toca el mapa donde está tu puerta."
            return
        }
        place(item.location.coordinate)
        hint = "Revisa que el punto esté en tu puerta; si no, toca el lugar correcto."
    }

    private func useCurrentLocation() async {
        locating = true
        defer { locating = false }
        guard let c = await CurrentLocation.once() else {
            hint = "No se pudo leer tu ubicación. Revisa el permiso en Ajustes › BravoVa › Ubicación."
            return
        }
        place(c)
        hint = nil
    }

    private func place(_ c: CLLocationCoordinate2D) {
        let point = DeliveryPoint(latitude: c.latitude, longitude: c.longitude)
        Motion.run(Motion.smooth) {
            draft.point = point
            camera = .region(Self.region(around: point))
        }
    }
}
