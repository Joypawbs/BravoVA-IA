import SwiftUI
import UIKit

/// Cerrar el teclado en las pantallas con campos de texto (BravoVa y BravDev comparten este archivo)
enum Keyboard {
    /// Quita el foco del campo activo, esté donde esté
    @MainActor static func dismiss() {
        UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
    }
}

extension View {
    /// El teclado se cierra deslizando la lista hacia abajo o con el botón de la barra del teclado.
    /// Hace falta porque el teclado numérico y los campos de varias líneas no tienen tecla para cerrarlo.
    func keyboardDismissable() -> some View {
        scrollDismissesKeyboard(.interactively)
            .toolbar {
                ToolbarItemGroup(placement: .keyboard) {
                    Spacer()
                    Button("Ocultar teclado", systemImage: "keyboard.chevron.compact.down", action: Keyboard.dismiss)
                }
            }
    }
}
