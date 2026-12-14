import SwiftUI

/// BravDev: la app para administrar BravoVa desde el iPhone. Cambia precios, nombres,
/// etiquetas, venta por libra, el envío y el aviso de Inicio, y los publica en la nube;
/// BravoVa los aplica sin reinstalar.
@main
struct BravDevApp: App {
    @State private var store = DevStore()
    @State private var lock = AppLock()
    @State private var lockWindow = LockWindow()
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            DevRoot()
                // Debajo del candado la app sigue viva (no se pierde lo que se estaba escribiendo),
                // pero no se ve ni se puede tocar. Esta tapa cubre los primeros instantes,
                // antes de que exista la ventana del candado.
                .accessibilityHidden(!lock.isUnlocked)
                .overlay {
                    if !lock.isUnlocked { Color(.systemBackground).ignoresSafeArea() }
                }
                .environment(store)
                .environment(lock)
                .tint(Brand.bravoRed)
                .fontDesign(.rounded)
                .task(id: lock.isUnlocked) {
                    if lock.isUnlocked { await store.reload() }
                }
                .onAppear { syncLockWindow(phase: phase) }
                .onChange(of: phase, initial: true) { _, now in
                    syncLockWindow(phase: now)
                    switch now {
                    case .active: Task { await lock.unlockIfPending() }
                    case .background: lock.lock()
                    default: break
                    }
                }
                .onChange(of: lock.state) { syncLockWindow(phase: phase) }
        }
    }

    private func syncLockWindow(phase: ScenePhase) {
        lockWindow.update(locked: !lock.isUnlocked, covered: phase != .active, lock: lock)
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
            // "aviso" se queda como nombre interno: lo usan las capturas del CI (-tab aviso)
            Tab("Tienda", systemImage: "storefront", value: DevTab.aviso) { NoticeScreen() }
            Tab("Publicar", systemImage: "icloud.and.arrow.up", value: DevTab.publicar) { PublishScreen() }
                .badge(store.changes.count)
            Tab("Ajustes", systemImage: "gearshape", value: DevTab.ajustes) { DevSettingsScreen() }
        }
        .tabBarMinimizeBehavior(.onScrollDown)
    }
}
