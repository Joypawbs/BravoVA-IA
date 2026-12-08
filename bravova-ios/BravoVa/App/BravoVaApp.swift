import SwiftUI

@main
struct BravoVaApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var delegate
    @State private var app = AppState()
    @State private var ready = false

    var body: some Scene {
        WindowGroup {
            ZStack {
                if ready { RootView() } else { StartupSkeleton() }
                // Huevos de pascua por encima de todo (pestañas y barra incluidas)
                EasterOverlay().zIndex(10)
            }
                .task {
                    // Primero se pinta el esqueleto; luego se lee el catálogo (750 productos)
                    await Task.yield()
                    _ = Catalog.shared
                    // Lo publicado desde BravDev: hasta 1 s de espera; si tarda, entra en el próximo arranque
                    await RemoteUpdates.refresh(app, waitingAtMost: 1)
                    Motion.run(Motion.smooth) { ready = true }
                }
                .environment(app)
                .appAppearance()
                .onOpenURL { url in
                    if let action = RouteAction(url: url) { Router.shared.pending = action }
                    else { _ = AuthService.handle(url: url) }
                }
                .tint(app.store.accent)
                // Letra redondeada de la marca (como el logo de Bravo) en toda la app
                .fontDesign(.rounded)
        }
    }
}

/// Las 5 pestañas. En iOS 26 la barra de pestañas ya es Liquid Glass del sistema
/// (se encoge al desplazar), así que no se dibuja ningún vidrio a mano.
struct RootView: View {
    @Environment(AppState.self) private var app
    @AppStorage("bienvenida.vista") private var welcomed = false
    @Namespace private var zoom

    var body: some View {
        @Bindable var app = app
        TabView(selection: $app.tab) {
            Tab("Inicio", systemImage: "house", value: AppTab.home) {
                HomeView()
            }
            Tab("Catálogo", systemImage: "square.grid.2x2", value: AppTab.catalog) {
                CatalogView()
            }
            Tab("Bravo IA", systemImage: "sparkles", value: AppTab.bravia) {
                BravIaView()
            }
            Tab("Bravísima", systemImage: "creditcard", value: AppTab.bravisima) {
                BravisimaView()
            }
            Tab("Cuenta", systemImage: "person.crop.circle", value: AppTab.account) {
                AccountView()
            }
        }
        .tabBarMinimizeBehavior(.onScrollDown)
        // Más aire en toda la app: listas con filas más altas y secciones más separadas, y algo más de interlineado
        .environment(\.defaultMinListRowHeight, Space.listRow)
        .listSectionSpacing(Space.listSection)
        .lineSpacing(Space.line)
        .sheet(item: $app.selectedProduct) { ProductDetailView(product: $0).zoomDestination(app.zoomSource) }
        .environment(\.productZoom, zoom)
        // Cambio de tienda: se siente en la mano además de verse
        .onChange(of: app.store) { Haptics.shared.play(.storeSwitch) }
        // Volvió internet (o se abre la app con conexión): se confirman solos los pedidos
        // hechos sin conexión, con sus avisos y la vibración de pedido confirmado
        .onChange(of: Connectivity.shared.isOnline, initial: true) { _, online in
            guard online == true else { return }
            let confirmed = app.orders.confirmWaiting()
            guard !confirmed.isEmpty else { return }
            Haptics.shared.play(.orderPlaced)
            Task { for order in confirmed { await Notifier.schedule(for: order) } }
        }
        // Pedidos en la nube de la cuenta: al abrir, al iniciar sesión, al volver internet y tras
        // cada cambio (con una pausa corta, para juntar varios cambios seguidos en un solo envío)
        .task(id: CloudSyncTrigger(uid: app.auth.user?.uid, online: Connectivity.shared.isOnline, revision: app.orders.revision)) {
            guard let uid = app.auth.user?.uid, Connectivity.shared.isOnline == true else { return }
            try? await Task.sleep(for: .milliseconds(1500))
            guard !Task.isCancelled else { return }
            await app.orderSync.sync(uid: uid)
        }
        .sheet(isPresented: $app.showCart) { CartView() }
        .sheet(item: $app.incomingCart) { IncomingCartView(shared: $0) }
        .fullScreenCover(isPresented: $app.showScanner) { ScannerView() }
        // Bienvenida solo la primera vez (las capturas del CI abren con "-tab" y la saltan)
        .fullScreenCover(isPresented: Binding(
            get: { !welcomed && UserDefaults.standard.string(forKey: "tab") == nil },
            set: { if !$0 { welcomed = true } })) {
            WelcomeView { welcomed = true }
        }
        .sheet(item: $app.trackingOrder) { order in
            NavigationStack {
                TrackingView(order: order)
                    .toolbar { ToolbarItem(placement: .cancellationAction) { Button(role: .close) { app.trackingOrder = nil } } }
            }
        }
        .onChange(of: Router.shared.pending, initial: true) { _, action in
            guard let action else { return }
            app.perform(action)
            Router.shared.pending = nil
        }
        .onAppear {
            // Capturas del CI: "-abrir carrito" o "-abrir producto"
            switch UserDefaults.standard.string(forKey: "abrir") {
            case "carrito":
                // Uno por unidad y uno por peso con nota, para ver las dos formas en la captura
                if app.cart.itemCount(app.store) == 0, let p = Catalog.shared.products(for: app.store).first {
                    app.cart.add(p.sku, amount: 2)
                    if let fresh = Catalog.shared.products(for: app.store).first(where: { $0.saleUnit == .pound }) {
                        app.cart.add(fresh.sku, amount: 1.5)
                        app.cart.setNote(fresh.sku, "Para hoy, por favor")
                    }
                }
                app.showCart = true
            case "producto":
                // "-sku BRV-020" abre ese producto (p. ej. uno blanco, para revisar el recorte)
                let sku = UserDefaults.standard.string(forKey: "sku")
                app.selectedProduct = sku.flatMap { Catalog.shared.product(sku: $0) }
                    ?? Catalog.shared.products(for: app.store).first
            case "escaner": app.showScanner = true
            // Lo que se ve al abrir un enlace de carrito compartido
            case "compartido": app.incomingCart = SharedCart(code: "BRV-001*2,BRV-085*1.5,BRV-003*0.5")
            default: break
            }
            // Captura del CI: "-huevo spamton" dispara ese huevo de pascua
            if let egg = UserDefaults.standard.string(forKey: "huevo") {
                Task { try? await Task.sleep(for: .seconds(1)); Easter.shared.check(egg) }
            }
            // Video de demostración del CI: "-demo 1" recorre la app sola, sin reiniciarla
            if UserDefaults.standard.bool(forKey: "demo") { Task { await DemoTour.run(app) } }
        }
    }
}

/// Pantalla de carga al abrir: bloques grises quietos con la forma de Inicio (sin brillo).
struct StartupSkeleton: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            HStack {
                SkeletonBlock(cornerRadius: 6).frame(width: 64, height: 26)
                Spacer()
                SkeletonBlock(cornerRadius: 15).frame(width: 30, height: 30)
            }
            SkeletonBlock(cornerRadius: 18).frame(height: 44)
            SkeletonBlock(cornerRadius: 18).frame(height: 60)
            ForEach(0..<2, id: \.self) { _ in
                SkeletonBlock(cornerRadius: 6).frame(width: 160, height: 20)
                HStack(spacing: 12) {
                    ForEach(0..<3, id: \.self) { _ in
                        VStack(alignment: .leading, spacing: 8) {
                            SkeletonBlock(cornerRadius: 14).frame(height: 120)
                            SkeletonBlock(cornerRadius: 4).frame(height: 12)
                            SkeletonBlock(cornerRadius: 4).frame(width: 60, height: 12)
                        }
                    }
                }
            }
            Spacer()
        }
        .padding()
        .accessibilityElement()
        .accessibilityLabel("Cargando")
    }
}

/// Recorrido del video de demostración (solo con "-demo 1", desde el CI): producto, carrito,
/// catálogo, Bravísima y una consulta a Bravo IA, con las animaciones reales de la app.
@MainActor
enum DemoTour {
    private static func wait(_ seconds: Double) async { try? await Task.sleep(for: .seconds(seconds)) }

    static func run(_ app: AppState) async {
        await wait(4)
        let products = Catalog.shared.products(for: app.store)
        app.selectedProduct = Catalog.shared.product(sku: "BRV-001") ?? products.first
        await wait(5)
        app.selectedProduct = nil
        await wait(1)
        if let first = products.first { app.cart.add(first.sku, amount: 2) }
        if let fresh = products.first(where: { $0.saleUnit == .pound }) { app.cart.add(fresh.sku, amount: 1.5) }
        app.showCart = true
        await wait(5)
        app.showCart = false
        await wait(1)
        app.tab = .catalog
        await wait(4)
        app.tab = .bravisima
        await wait(4)
        app.tab = .bravia
        await wait(1)
        app.braviaPrompt = "Picaderas para ver el juego"
    }
}
