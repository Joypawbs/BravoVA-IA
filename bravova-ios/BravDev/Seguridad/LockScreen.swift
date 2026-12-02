import SwiftUI

/// Pantalla del candado, en su propia ventana encima de toda la app (ver LockWindow)
struct LockScreen: View {
    @Environment(AppLock.self) private var lock

    var body: some View {
        ZStack {
            // De borde a borde: tapa también la barra de pestañas y el buscador de abajo
            Color(.systemBackground).ignoresSafeArea()
            content
        }
    }

    private var content: some View {
        VStack(spacing: 18) {
            Spacer()
            Image(systemName: lock.state == .unavailable ? "lock.trianglebadge.exclamationmark.fill" : "lock.fill")
                .font(.system(size: 34, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 84, height: 84)
                .background(Brand.bravoRed, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
            VStack(spacing: 6) {
                Text("BravDev").font(.title.bold())
                Text(message)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
            }
            Spacer()
            if lock.state != .unavailable {
                Button {
                    Task { await lock.unlock() }
                } label: {
                    Label(lock.biometry.unlockTitle, systemImage: lock.biometry.symbol)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                }
                .buttonStyle(.glassProminent)
                .disabled(lock.state == .checking)
            }
            Text("Diseñado por BravoVa en RD")
                .font(.caption)
                .foregroundStyle(.tertiary)
        }
        .padding(.horizontal, 32)
        .padding(.bottom, 12)
    }

    private var message: String {
        switch lock.state {
        case .unavailable: "Este iPhone no tiene código. Actívalo en Ajustes › Face ID y código para usar BravDev."
        default: "Bloqueada para proteger la tienda. Se abre con Face ID o con el código de este iPhone."
        }
    }
}
