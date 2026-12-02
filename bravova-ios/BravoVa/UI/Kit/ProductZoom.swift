import SwiftUI

/// Zoom de iOS 26 entre la tarjeta tocada y la ficha del producto: la hoja crece desde la foto
/// y al cerrarla vuelve a su tarjeta. Cada tarjeta tiene su propio id, porque el mismo producto
/// puede salir en varios carruseles a la vez.
extension EnvironmentValues {
    @Entry var productZoom: Namespace.ID? = nil
}

extension View {
    /// Marca esta vista como origen del zoom y devuelve el id con el que abrir la ficha
    func zoomSource(_ id: String) -> some View { modifier(ZoomSource(id: id)) }

    /// Aplica el zoom a la hoja si se abrió desde una tarjeta (si no, la hoja normal)
    func zoomDestination(_ id: String?) -> some View { modifier(ZoomDestination(id: id)) }
}

private struct ZoomSource: ViewModifier {
    let id: String
    @Environment(\.productZoom) private var ns

    func body(content: Content) -> some View {
        if let ns { content.matchedTransitionSource(id: id, in: ns) } else { content }
    }
}

private struct ZoomDestination: ViewModifier {
    let id: String?
    @Environment(\.productZoom) private var ns

    func body(content: Content) -> some View {
        if let ns, let id { content.navigationTransition(.zoom(sourceID: id, in: ns)) } else { content }
    }
}
