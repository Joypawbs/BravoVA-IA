import LocalAuthentication
import SwiftUI
import UIKit

/// Candado de BravDev: Face ID (o Touch ID) con el código del iPhone de respaldo.
/// Se pide al abrir la app y cada vez que vuelve del fondo. Sin código en el iPhone no se abre.
@MainActor
@Observable
final class AppLock {
    enum State: Equatable {
        case locked
        case checking
        case unlocked
        /// El iPhone no tiene código: no hay con qué proteger la app
        case unavailable
    }

    private(set) var state: State
    /// Qué ofrece este iPhone (Face ID, Touch ID u Optic ID); se sabe tras la primera comprobación
    private(set) var biometry = LABiometryType.none
    /// Se pide sola al abrir o al volver del fondo; si se cancela, espera al botón
    private var promptPending = true
    private var activeContext: LAContext?
    private var attemptID: UUID?

    init() {
        state = Self.enforced ? .locked : .unlocked
    }

    var isUnlocked: Bool { state == .unlocked }

    func lock() {
        guard Self.enforced else { return }
        activeContext?.invalidate()
        activeContext = nil
        attemptID = nil
        state = .locked
        promptPending = true
    }

    /// La pide sola una vez por apertura (así cancelar no la vuelve a lanzar en bucle)
    func unlockIfPending() async {
        guard promptPending, state == .locked else { return }
        promptPending = false
        try? await Task.sleep(for: .milliseconds(250))
        guard state == .locked, UIApplication.shared.applicationState == .active else {
            if state == .locked { promptPending = true }
            return
        }
        await unlock()
    }

    func unlock() async {
        guard state == .locked || state == .unavailable else { return }
        let context = LAContext()
        context.localizedCancelTitle = "Cancelar"
        var error: NSError?
        guard context.canEvaluatePolicy(.deviceOwnerAuthentication, error: &error) else {
            state = .unavailable
            return
        }
        let myAttempt = UUID()
        activeContext = context
        attemptID = myAttempt
        biometry = context.biometryType
        state = .checking
        #if targetEnvironment(simulator)
        print("BRAVDEV_LOCK state=checking")
        #endif
        let passed: Bool
        do {
            passed = try await context.evaluatePolicy(.deviceOwnerAuthentication,
                                                      localizedReason: "Abre BravDev para administrar la tienda")
        } catch {
            #if targetEnvironment(simulator)
            print("BRAVDEV_LOCK error=\((error as NSError).domain):\((error as NSError).code)")
            #endif
            passed = false
        }
        guard attemptID == myAttempt else { return }
        activeContext = nil
        attemptID = nil
        state = passed ? .unlocked : .locked
        #if targetEnvironment(simulator)
        print("BRAVDEV_LOCK state=\(state)")
        #endif
    }

    /// Simulador (capturas del CI): sin candado, salvo `-bloqueo` para ver la pantalla del candado.
    /// En un iPhone siempre hay candado: este atajo no existe fuera del simulador.
    private static let enforced: Bool = {
        #if targetEnvironment(simulator)
        return ProcessInfo.processInfo.arguments.contains("-bloqueo")
        #else
        return true
        #endif
    }()
}

extension LABiometryType {
    var unlockTitle: String {
        switch self {
        case .faceID: "Desbloquear con Face ID"
        case .touchID: "Desbloquear con Touch ID"
        case .opticID: "Desbloquear con Optic ID"
        default: "Desbloquear con el código"
        }
    }

    var symbol: String {
        switch self {
        case .faceID: "faceid"
        case .touchID: "touchid"
        case .opticID: "opticid"
        default: "lock.open"
        }
    }
}
