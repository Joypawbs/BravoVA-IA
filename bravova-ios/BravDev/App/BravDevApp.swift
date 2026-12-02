import SwiftUI

/// BravDev: la app para administrar BravoVa desde el iPhone. Cambia precios, nombres,
/// etiquetas y el aviso de Inicio, y los publica en la nube; BravoVa los aplica sin reinstalar.
@main
struct BravDevApp: App {
    @State private var store = DevStore()
    @State private var lock = AppLock()
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            DevRoot()
                // Debajo del candado la app sigue viva (no se pierde lo que se estaba escribiendo),
                // pero no se ve ni se puede tocar
                .accessibilityHidden(!lock.isUnlocked)
                .overlay { cover }
                .environment(store)
                .environment(lock)
                .tint(Brand.bravoRed)
                .fontDesign(.rounded)
                .task { await store.reload() }
                .onChange(of: phase, initial: true) { _, now in
                    switch now {
                    case .active: Task { await lock.unlockIfPending() }
                    case .background: lock.lock()
                    default: break
                    }
                }
        }
    }

    /// Bloqueada: pantalla del candado. Abierta pero fuera de primer plano (selector de apps,
    /// Centro de control): una tapa lisa para que no se vean precios ni el token.
    @ViewBuilder private var cover: some View {
        if !lock.isUnlocked {
            LockScreen()
        } else if phase != .active {
            Color(.systemBackground).ignoresSafeArea()
        }
    }
}

enum DevTab: String { case productos, aviso, publicar, ajustes }

struct DevRoot: View {
    @Environment(DevStore.self) private var store
    // Capturas del CI: -tab publicar · -sku BRV-001 abre la ficha de ese producto
    @State private var tab = DevTab(rawValue: UserDefaults.standard.string(forKey: "tab") ?? "") ?? .productos

    var body: some View {
        TabView(selection: $tab) {
            Tab("Productos", systemImage: "shippingbox", value: DevTab.productos) { ProductsScreen() }
            Tab("Aviso", systemImage: "megaphone", value: DevTab.aviso) { NoticeScreen() }
            Tab("Publicar", systemImage: "icloud.and.arrow.up", value: DevTab.publicar) { PublishScreen() }
                .badge(store.changes.count)
            Tab("Ajustes", systemImage: "gearshape", value: DevTab.ajustes) { DevSettingsScreen() }
        }
        .tabBarMinimizeBehavior(.onScrollDown)
    }
}
