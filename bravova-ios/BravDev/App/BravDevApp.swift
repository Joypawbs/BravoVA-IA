import SwiftUI

/// BravDev: la app para administrar BravoVa desde el iPhone. Cambia precios, nombres,
/// etiquetas y el aviso de Inicio, y los publica en la nube; BravoVa los aplica sin reinstalar.
@main
struct BravDevApp: App {
    @State private var store = DevStore()

    var body: some Scene {
        WindowGroup {
            DevRoot()
                .environment(store)
                .tint(Brand.bravoRed)
                .fontDesign(.rounded)
                .task { await store.reload() }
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
