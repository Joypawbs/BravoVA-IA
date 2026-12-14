import SwiftUI
import UIKit

/// El candado va en su propia ventana, por encima de todo BravDev: la ficha de un producto,
/// los diálogos y los menús quedan debajo y no se ven ni se pueden tocar mientras está bloqueada.
@MainActor
final class LockWindow {
    private var window: UIWindow?
    private var retryScheduled = false

    /// `locked`: pantalla del candado. `covered`: abierta pero fuera de primer plano (selector de
    /// apps, Centro de control), solo una tapa lisa para que no se vean precios ni el token.
    func update(locked: Bool, covered: Bool, lock: AppLock) {
        guard let scene = UIApplication.shared.connectedScenes.lazy.compactMap({ $0 as? UIWindowScene }).first else {
            if (locked || covered) && !retryScheduled {
                retryScheduled = true
                DispatchQueue.main.async { [weak self] in
                    guard let self else { return }
                    self.retryScheduled = false
                    self.update(locked: !lock.isUnlocked,
                                covered: UIApplication.shared.applicationState != .active,
                                lock: lock)
                }
            }
            return
        }
        let window = self.window ?? Self.make(in: scene, lock: lock)
        self.window = window
        guard locked || covered else {
            if !window.isHidden {
                window.isHidden = true
                scene.windows.first { $0 !== window }?.makeKey()
            }
            return
        }
        if window.isHidden {
            if locked {
                // El teclado vive en una ventana aún más alta: se cierra para que no flote encima
                Keyboard.dismiss()
            }
            window.makeKeyAndVisible()
        }
    }

    private static func make(in scene: UIWindowScene, lock: AppLock) -> UIWindow {
        let window = UIWindow(windowScene: scene)
        window.windowLevel = .alert + 1
        let host = UIHostingController(rootView: LockCover().environment(lock).tint(Brand.bravoRed).fontDesign(.rounded))
        // Opaca de borde a borde: ningún toque pasa a la ventana de abajo
        host.view.backgroundColor = .systemBackground
        window.rootViewController = host
        window.isHidden = true
        return window
    }
}

private struct LockCover: View {
    @Environment(AppLock.self) private var lock

    var body: some View {
        if lock.isUnlocked {
            Color(.systemBackground).ignoresSafeArea()
        } else {
            LockScreen()
        }
    }
}
