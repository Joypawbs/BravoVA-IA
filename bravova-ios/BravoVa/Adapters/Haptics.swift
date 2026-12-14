import CoreHaptics
import UIKit

/// Momentos de la app que se sienten en la mano. Cada uno tiene su patrón propio en el motor
/// háptico del iPhone (Taptic Engine), no la vibración genérica del sistema.
enum HapticEvent: CaseIterable {
    /// Producto al carrito: toque firme y un rebote corto, como algo que cae en la cesta
    case addToCart
    /// Quitar uno: toque suave y apagado
    case removeFromCart
    /// "Agregar todo": cascada de toques que suben, uno por producto
    case bulkAdd
    /// Pedido confirmado: crece y remata con un golpe claro
    case orderPlaced
    /// Cambio de tienda: dos toques, nítido y luego redondo
    case storeSwitch
    /// Bravo IA terminó de escribir: un toque leve
    case replyDone
    /// El pedido avanzó de etapa: doble toque
    case stageChange
    /// Favorito: latido
    case favorite
    /// Huevo de pascua o logro: ráfaga brillante
    case celebrate
}

/// Adaptador de Core Haptics. Un solo motor, creado al primer uso y reiniciado si iOS lo
/// detiene (llamada, segundo plano). En equipos sin motor háptico (simulador, iPad) no hace nada.
@MainActor
final class Haptics {
    static let shared = Haptics()

    private var engine: CHHapticEngine?
    private var patterns: [HapticEvent: CHHapticPattern] = [:]
    private let supported = CHHapticEngine.capabilitiesForHardware().supportsHaptics

    private var enabled: Bool {
        UserDefaults.standard.object(forKey: Settings.haptics) as? Bool ?? true
    }

    func play(_ event: HapticEvent) {
        guard supported, enabled, let engine = readyEngine() else { return }
        do {
            let pattern = try patterns[event] ?? Self.pattern(event)
            patterns[event] = pattern
            try engine.makePlayer(with: pattern).start(atTime: CHHapticTimeImmediate)
        } catch {
            // Si el motor se detuvo, se reinicia en el próximo toque sin molestar al usuario
            self.engine = nil
        }
    }

    private func readyEngine() -> CHHapticEngine? {
        if let engine { return engine }
        guard let made = try? CHHapticEngine() else { return nil }
        made.playsHapticsOnly = true
        made.isAutoShutdownEnabled = true
        made.resetHandler = { [weak made] in try? made?.start() }
        made.stoppedHandler = { [weak self] _ in
            Task { @MainActor in self?.engine = nil }
        }
        do {
            try made.start()
        } catch {
            return nil
        }
        engine = made
        return made
    }

    // MARK: Patrones (datos, no ramas: tiempo, intensidad y nitidez de cada toque)

    private struct Tap { let at: TimeInterval; let intensity: Float; let sharpness: Float }
    private struct Hum { let at: TimeInterval; let duration: TimeInterval; let intensity: Float; let sharpness: Float }

    private static let taps: [HapticEvent: [Tap]] = [
        .addToCart: [Tap(at: 0, intensity: 0.75, sharpness: 0.55), Tap(at: 0.07, intensity: 0.35, sharpness: 0.9)],
        .removeFromCart: [Tap(at: 0, intensity: 0.45, sharpness: 0.2)],
        .bulkAdd: (0..<5).map { Tap(at: Double($0) * 0.055, intensity: 0.35 + Float($0) * 0.13, sharpness: 0.5 + Float($0) * 0.08) },
        .orderPlaced: [Tap(at: 0.42, intensity: 1, sharpness: 0.7)],
        .storeSwitch: [Tap(at: 0, intensity: 0.65, sharpness: 0.8), Tap(at: 0.09, intensity: 0.5, sharpness: 0.25)],
        .replyDone: [Tap(at: 0, intensity: 0.4, sharpness: 0.65)],
        .stageChange: [Tap(at: 0, intensity: 0.8, sharpness: 0.4), Tap(at: 0.12, intensity: 0.55, sharpness: 0.85)],
        .favorite: [Tap(at: 0, intensity: 0.85, sharpness: 0.3), Tap(at: 0.13, intensity: 0.5, sharpness: 0.3)],
        .celebrate: (0..<7).map { Tap(at: Double($0) * 0.045, intensity: 0.5 + Float($0 % 3) * 0.2, sharpness: 0.9) },
    ]

    private static let hums: [HapticEvent: [Hum]] = [
        .bulkAdd: [Hum(at: 0.28, duration: 0.12, intensity: 0.3, sharpness: 0.2)],
        .orderPlaced: [Hum(at: 0, duration: 0.4, intensity: 0.6, sharpness: 0.3)],
    ]

    /// La vibración continua del pedido crece de suave a fuerte antes del golpe final
    private static let curves: [HapticEvent: [(TimeInterval, Float)]] = [
        .orderPlaced: [(0, 0.2), (0.3, 0.8), (0.4, 1)],
    ]

    private static func pattern(_ event: HapticEvent) throws -> CHHapticPattern {
        let transient = (taps[event] ?? []).map { t in
            CHHapticEvent(eventType: .hapticTransient, parameters: [
                CHHapticEventParameter(parameterID: .hapticIntensity, value: t.intensity),
                CHHapticEventParameter(parameterID: .hapticSharpness, value: t.sharpness),
            ], relativeTime: t.at)
        }
        let continuous = (hums[event] ?? []).map { h in
            CHHapticEvent(eventType: .hapticContinuous, parameters: [
                CHHapticEventParameter(parameterID: .hapticIntensity, value: h.intensity),
                CHHapticEventParameter(parameterID: .hapticSharpness, value: h.sharpness),
            ], relativeTime: h.at, duration: h.duration)
        }
        let ramps = (Self.curves[event].map { points in
            [CHHapticParameterCurve(parameterID: .hapticIntensityControl,
                                    controlPoints: points.map { .init(relativeTime: $0.0, value: $0.1) },
                                    relativeTime: 0)]
        }) ?? []
        return try CHHapticPattern(events: transient + continuous, parameterCurves: ramps)
    }
}
