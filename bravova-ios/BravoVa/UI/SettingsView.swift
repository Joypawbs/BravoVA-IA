import SwiftUI

/// Ajustes de la 3.1: apariencia, ahorro de datos y vibraciones. Se guardan en el teléfono.
enum Settings {
    static let appearance = "ajustes.apariencia"   // "system" | "light" | "dark"
    static let dataSaver = "ajustes.ahorroDatos"   // no descarga fotos
    static let haptics = "ajustes.vibraciones"     // vibraciones suaves
}

struct SettingsView: View {
    @AppStorage(Settings.appearance) private var appearance = "system"
    @AppStorage(Settings.dataSaver) private var dataSaver = false
    @AppStorage(Settings.haptics) private var haptics = true

    var body: some View {
        Form {
            Section("Apariencia") {
                Picker("Tema", selection: $appearance) {
                    Text("Automático").tag("system")
                    Text("Claro").tag("light")
                    Text("Oscuro").tag("dark")
                }
                .pickerStyle(.segmented)
            }
            Section {
                Toggle(isOn: $dataSaver) { Label("Ahorro de datos", systemImage: "antenna.radiowaves.left.and.right.slash") }
            } footer: {
                Text("Las 750 fotos de estudio vienen dentro de la app y se ven sin conexión. Con el ahorro activo no se descarga ninguna otra imagen.")
            }
            Section {
                Toggle(isOn: $haptics) { Label("Vibraciones", systemImage: "iphone.radiowaves.left.and.right") }
            } footer: {
                Text("Usa el motor háptico del iPhone: cada momento se siente distinto (agregar al carrito, cambiar de tienda, confirmar el pedido, cuando Bravo IA termina de responder).")
            }
        }
        .navigationTitle("Ajustes")
    }
}

extension View {
    /// `.sensoryFeedback` que respeta el ajuste "Vibraciones".
    func haptic<T: Equatable>(_ feedback: SensoryFeedback, trigger: T) -> some View {
        modifier(HapticModifier(feedback: feedback, trigger: trigger))
    }

    /// Aplica el tema elegido en Ajustes.
    func appAppearance() -> some View { modifier(AppearanceModifier()) }
}

private struct HapticModifier<T: Equatable>: ViewModifier {
    let feedback: SensoryFeedback
    let trigger: T
    @AppStorage(Settings.haptics) private var on = true

    func body(content: Content) -> some View {
        content.sensoryFeedback(trigger: trigger) { _, _ in on ? feedback : nil }
    }
}

private struct AppearanceModifier: ViewModifier {
    @AppStorage(Settings.appearance) private var appearance = "system"

    func body(content: Content) -> some View {
        content
            .preferredColorScheme(appearance == "light" ? .light : appearance == "dark" ? .dark : nil)
            .background(ElevatedWindow())
    }
}

/// Modo oscuro sin negro puro: marca la ventana como "elevada", el mismo nivel que iOS usa
/// en hojas y popovers. En oscuro el fondo pasa a gris carbón (#1C1C1E) y las tarjetas a
/// #2C2C2E, así que el contraste entre capas se mantiene; en claro no cambia nada.
private struct ElevatedWindow: UIViewRepresentable {
    final class Probe: UIView {
        override func didMoveToWindow() {
            super.didMoveToWindow()
            window?.traitOverrides.userInterfaceLevel = .elevated
        }
    }
    func makeUIView(context: Context) -> Probe {
        let v = Probe()
        v.isUserInteractionEnabled = false
        return v
    }
    func updateUIView(_ uiView: Probe, context: Context) {}
}

/// Ayuda de la 3.1: horario, comprobantes fiscales, pedidos, fotos y contacto.
struct HelpView: View {
    var body: some View {
        List {
            Section("Horario") {
                Text("El horario cambia según la sucursal. Consúltalo en superbravo.com.do o llamando a tu sucursal.")
            }
            Section("Comprobante fiscal (NCF)") {
                Text("Al confirmar el pedido eliges consumidor final (B02) o crédito fiscal (B01). Para B01 escribe tu RNC (9 dígitos) o cédula (11 dígitos); el comprobante lo emite la tienda al cobrar.")
            }
            Section("Pedidos en BravoVa") {
                Text("BravoVa guarda tu pedido en el teléfono con los precios del catálogo; se paga con Apple Pay o con tarjeta de crédito o débito, y el cobro lo hace Bravo al confirmar. Los precios pueden variar en tienda.")
            }
            Section("Fotos de productos") {
                Text("Imágenes ilustrativas; el empaque puede variar. Todas se generaron con IA (Gemini) como producto genérico sin marca.")
            }
            Section("Contacto") {
                Link(destination: URL(string: "https://superbravo.com.do")!) {
                    Label("Supermercados Bravo", systemImage: "safari")
                }
            }
        }
        .navigationTitle("Ayuda")
    }
}
