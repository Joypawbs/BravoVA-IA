import SwiftUI

/// Identidad visual de BravoVa en un solo lugar: movimiento, esquinas, espacios y superficies.
/// Los colores de marca siguen en `Brand` (no se cambian); aquí está todo lo demás.

/// Movimiento: tres muelles con carácter propio. Todo lo que se anima en la app pasa por aquí.
enum Motion {
    /// Cantidades, carrito, botones: responde al instante y se asienta sin rebote
    static let snappy = Animation.snappy(duration: 0.28, extraBounce: 0.04)
    /// Aparecer, cambiar de tienda, navegar: fluido y sin prisa
    static let smooth = Animation.smooth(duration: 0.42)
    /// Logros (pedido hecho, "Agregar todo"): con un rebote alegre
    static let bouncy = Animation.bouncy(duration: 0.5, extraBounce: 0.12)
    /// Fundidos cortos de texto e íconos
    static let fade = Animation.easeOut(duration: 0.2)

    /// Anima respetando "Reducir movimiento": con él activo, el cambio es un fundido corto
    @MainActor
    static func run(_ animation: Animation = smooth, _ body: () -> Void) {
        withAnimation(UIAccessibility.isReduceMotionEnabled ? fade : animation, body)
    }
}

/// Esquinas: 3 radios para toda la app (antes había 11 distintos)
enum Radius {
    /// Fotos pequeñas, chips, campos
    static let small: CGFloat = 14
    /// Tarjetas de producto, avisos, filas destacadas
    static let card: CGFloat = 20
    /// Paneles grandes (Bravísima, Bravo IA, combos)
    static let panel: CGFloat = 26
}

/// Espacios de la app: un escalón más amplios (4.7), para que nada se sienta apretado
enum Space {
    static let s: CGFloat = 10
    static let m: CGFloat = 16
    static let l: CGFloat = 20
    static let xl: CGFloat = 28
    /// Entre las secciones de Inicio
    static let section: CGFloat = 36
    /// Entre las secciones de las listas agrupadas
    static let listSection: CGFloat = 28
    /// Alto mínimo de cada fila de lista
    static let listRow: CGFloat = 52
    /// Interlineado extra del texto
    static let line: CGFloat = 2
}

extension View {
    /// Superficie de tarjeta de la marca: gris del sistema elevado, esquina continua y un
    /// filo de luz arriba que le da relieve en claro y en oscuro.
    func surface(_ radius: CGFloat = Radius.card, tint: Color? = nil) -> some View {
        modifier(Surface(radius: radius, tint: tint))
    }

    /// Animación ligada a un valor que respeta "Reducir movimiento"
    func motion<V: Equatable>(_ animation: Animation = Motion.smooth, value: V) -> some View {
        modifier(MotionModifier(animation: animation, value: value))
    }

    /// Botón que se hunde un poco al tocarlo (tarjetas, filas y banners)
    func pressable() -> some View { buttonStyle(PressableStyle()) }
}

private struct Surface: ViewModifier {
    let radius: CGFloat
    let tint: Color?

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        content
            .background {
                shape.fill(.background.secondary)
                    .overlay { if let tint { shape.fill(tint.opacity(0.08)) } }
            }
            .overlay {
                shape.strokeBorder(
                    LinearGradient(colors: [.white.opacity(0.35), .white.opacity(0)], startPoint: .top, endPoint: .center),
                    lineWidth: 0.75)
                    .blendMode(.plusLighter)
                    .allowsHitTesting(false)
            }
    }
}

private struct MotionModifier<V: Equatable>: ViewModifier {
    let animation: Animation
    let value: V
    @Environment(\.accessibilityReduceMotion) private var reduce

    func body(content: Content) -> some View {
        content.animation(reduce ? Motion.fade : animation, value: value)
    }
}

/// Se encoge al 97 % mientras el dedo está encima y vuelve con el muelle rápido
struct PressableStyle: ButtonStyle {
    @Environment(\.accessibilityReduceMotion) private var reduce

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed && !reduce ? 0.97 : 1)
            .opacity(configuration.isPressed ? 0.9 : 1)
            .animation(Motion.snappy, value: configuration.isPressed)
    }
}

/// Carrusel horizontal de la app: encaja por tarjeta y las de los bordes se achican y
/// atenúan un poco al salir, para que se note que hay más.
struct Carousel<Item: Identifiable, Cell: View>: View {
    let items: [Item]
    var spacing: CGFloat = Space.m
    @ViewBuilder let cell: (Item) -> Cell
    @Environment(\.accessibilityReduceMotion) private var reduce

    var body: some View {
        let reduceMotion = reduce
        ScrollView(.horizontal) {
            LazyHStack(spacing: spacing) {
                ForEach(items) { item in
                    cell(item)
                        .scrollTransition(.interactive, axis: .horizontal) { view, phase in
                            view
                                .scaleEffect(phase.isIdentity || reduceMotion ? 1 : 0.94)
                                .opacity(phase.isIdentity ? 1 : 0.75)
                        }
                }
            }
            .scrollTargetLayout()
            .padding(.horizontal)
        }
        .scrollIndicators(.hidden)
        .scrollTargetBehavior(.viewAligned)
        // El vidrio del botón "+" sobresale de su marco: sin esto se ve cortado abajo
        .scrollClipDisabled()
    }
}

/// Encabezado de sección: título con barra de color de la tienda y subtítulo opcional
struct SectionHeader<Trailing: View>: View {
    let title: String
    var subtitle: String? = nil
    var count: Int? = nil
    @ViewBuilder var trailing: () -> Trailing
    @Environment(AppState.self) private var app

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: Space.s) {
            VStack(alignment: .leading, spacing: 2) {
                HStack(alignment: .firstTextBaseline, spacing: Space.s) {
                    Capsule()
                        .fill(app.store.accent.gradient)
                        .frame(width: 4, height: 18)
                        .alignmentGuide(.firstTextBaseline) { $0[.bottom] - 3 }
                    Text(title)
                        .font(.title3.bold())
                        .lineLimit(1)
                        .contentTransition(.opacity)
                    if let count {
                        Text("\(count)")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                            .monospacedDigit()
                    }
                }
                if let subtitle {
                    Text(subtitle)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .padding(.leading, 12)
                }
            }
            // El título se lee como encabezado; el botón de la derecha sigue siendo un botón
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isHeader)
            Spacer(minLength: 0)
            trailing()
        }
        .padding(.horizontal)
    }
}

extension SectionHeader where Trailing == EmptyView {
    init(_ title: String, subtitle: String? = nil, count: Int? = nil) {
        self.init(title: title, subtitle: subtitle, count: count) { EmptyView() }
    }
}
