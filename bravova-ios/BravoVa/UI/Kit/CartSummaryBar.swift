import SwiftUI

/// Barra flotante "Ver carrito" sobre las pestañas de Inicio y Catálogo: aparece en cuanto el
/// carrito de la tienda tiene algo y deja ver cuántos artículos y cuánto va, a un toque de pagar.
/// (Antes había que encontrar el ícono pequeño del carrito arriba.)
struct CartSummaryBar: View {
    @Environment(AppState.self) private var app

    var body: some View {
        let count = app.cart.itemCount(app.store)
        let total = app.cart.subtotal(app.store)
        Group {
            if count > 0 {
                Button { app.showCart = true } label: {
                    HStack(spacing: Space.m) {
                        Image(systemName: "cart.fill")
                            .symbolEffect(.bounce.down, value: count)
                        Text("\(count)")
                            .monospacedDigit()
                            .contentTransition(.numericText(value: Double(count)))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 2)
                            .background(.white.opacity(0.22), in: .capsule)
                        Text("Ver carrito")
                        Spacer(minLength: Space.s)
                        Text(Money.rd(total))
                            .monospacedDigit()
                            .contentTransition(.numericText(value: Double(total)))
                    }
                    .font(.headline)
                    .foregroundStyle(.white)
                    .padding(.horizontal, Space.xl)
                    .padding(.vertical, 8)
                    .frame(minHeight: 52)
                    .frame(maxWidth: .infinity)
                }
                .buttonStyle(.glassProminent)
                .buttonBorderShape(.capsule)
                .padding(.horizontal)
                .padding(.bottom, Space.s)
                .transition(.move(edge: .bottom).combined(with: .opacity))
                .accessibilityLabel("Ver carrito, \(count) artículos, \(Money.rd(total))")
            }
        }
        .motion(Motion.snappy, value: count)
        .motion(Motion.smooth, value: count > 0)
    }
}
