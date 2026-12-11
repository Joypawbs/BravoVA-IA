import Foundation

/// "Se te está acabando": a partir de los pedidos de verdad, calcula cada cuánto se compra cada
/// producto y cuándo se acabará lo último que se pidió. Todo en el teléfono, sin servidor ni IA:
/// con dos compras del mismo producto ya hay un ritmo; con una sola no se adivina.
///
/// El ritmo se mide en días por unidad (o por libra), así que comprar el doble alarga la espera:
/// si cada paquete de arroz dura 7 días y la última vez llevaste 2, se acaba en 14.
///
/// Mismo cálculo que `domain/Restock.kt` de Android (con sus pruebas en `RestockTest.kt`).
enum Restock {
    /// Un producto comprado en un pedido
    struct Purchase: Hashable {
        let sku: String
        let store: String
        let at: Date
        let qty: Double
    }

    /// Lo que se sabe de un producto que se compra con cierta regularidad
    struct Forecast: Hashable, Identifiable {
        let sku: String
        let store: String
        let lastBought: Date
        /// Cuándo se calcula que se acaba
        let runsOutAt: Date
        /// Cada cuántos días se suele comprar (redondeado, para mostrar "cada ~12 días")
        let everyDays: Int
        /// Lo que se suele llevar (mediana de las compras, sin normalizar a la unidad de venta)
        let usualQty: Double
        /// Cuántas compras distintas lo respaldan
        let trips: Int

        var id: String { sku }

        /// Días que faltan para que se acabe (negativo: ya se acabó)
        func daysLeft(_ now: Date = .now) -> Int {
            Int((runsOutAt.timeIntervalSince(now) / Restock.day).rounded(.down))
        }
    }

    /// El aviso que se programa: cuándo y con qué productos
    struct Reminder: Hashable {
        let at: Date
        let store: String
        let skus: [String]
    }

    static let day: TimeInterval = 86_400
    /// Se sugiere desde 2 días antes de que se acabe
    static let leadDays = 2
    /// Compras a menos de 2 días de distancia son el mismo viaje ("se me olvidó algo")
    private static let sameTripDays: Double = 2
    private static let minDays: Double = 2
    private static let maxDays: Double = 120
    /// El aviso llega a las 10 de la mañana
    static let reminderHour = 10

    /// Las compras de unos pedidos (los que esperan conexión también: ya se pidieron)
    static func purchases(_ orders: [Order]) -> [Purchase] {
        orders.flatMap { o in
            o.lines.filter { $0.qty > 0 }.map { Purchase(sku: $0.sku, store: o.store, at: o.startedAt, qty: $0.qty) }
        }
    }

    /// Todos los productos con ritmo conocido (dos compras o más), el que se acaba antes primero
    static func forecasts(_ purchases: [Purchase]) -> [Forecast] {
        Dictionary(grouping: purchases, by: \.sku).values
            .compactMap(forecast)
            .sorted { $0.runsOutAt == $1.runsOutAt ? $0.sku < $1.sku : $0.runsOutAt < $1.runsOutAt }
    }

    private static func forecast(_ list: [Purchase]) -> Forecast? {
        let trips = trips(list.sorted { $0.at < $1.at })
        guard trips.count >= 2, let last = trips.last else { return nil }
        // Días que duró cada unidad entre una compra y la siguiente
        let perUnit = zip(trips, trips.dropFirst()).map { a, b in b.at.timeIntervalSince(a.at) / day / a.qty }
        let daysPerUnit = median(perUnit)
        let lasts = clamp(daysPerUnit * last.qty)
        let usual = median(trips.map(\.qty))
        return Forecast(sku: last.sku, store: last.store, lastBought: last.at,
                        runsOutAt: last.at.addingTimeInterval((lasts * day).rounded()),
                        everyDays: Int(clamp(daysPerUnit * usual).rounded()),
                        usualQty: usual, trips: trips.count)
    }

    /// Junta las compras del mismo viaje: suma la cantidad y se queda con la fecha de la primera
    private static func trips(_ sorted: [Purchase]) -> [Purchase] {
        var out: [Purchase] = []
        for p in sorted {
            if let prev = out.last, p.at.timeIntervalSince(prev.at) < sameTripDays * day {
                out[out.count - 1] = Purchase(sku: prev.sku, store: prev.store, at: prev.at, qty: prev.qty + p.qty)
            } else {
                out.append(p)
            }
        }
        return out
    }

    /// Lo que conviene reponer ya en una tienda: se acaba en 2 días o menos. Se deja fuera lo que
    /// ya está en el carrito, lo pospuesto con "Ahora no" y lo que lleva más de un ciclo entero sin
    /// comprarse (seguramente se dejó de comprar o se compra en otro lado).
    static func due(_ forecasts: [Forecast], store: String, now: Date = .now,
                    snoozed: [String: Date] = [:], inCart: Set<String> = []) -> [Forecast] {
        forecasts.filter { f in
            f.store == store && !inCart.contains(f.sku) && (snoozed[f.sku].map { $0 <= now } ?? true)
                && f.daysLeft(now) <= leadDays && !isStale(f, now)
        }
    }

    private static func isStale(_ f: Forecast, _ now: Date) -> Bool {
        now.timeIntervalSince(f.runsOutAt) > Double(max(f.everyDays, 7)) * day
    }

    /// Hasta cuándo se esconde un producto al tocar "Ahora no": la mitad de su ciclo (3 días mínimo)
    static func snoozeUntil(_ f: Forecast, now: Date = .now) -> Date {
        now.addingTimeInterval(Double(max(f.everyDays / 2, 3)) * day)
    }

    /// El próximo aviso: el primer día (a las 10 am) en que algo pasa a "se te está acabando" y
    /// todavía no lo estaba. Lo que ya está para reponer se ve en Inicio, no se vuelve a avisar.
    /// Junta todo lo de esa tienda que para ese día ya esté para reponer.
    static func nextReminder(_ forecasts: [Forecast], now: Date = .now, calendar: Calendar = .current,
                             snoozed: [String: Date] = [:]) -> Reminder? {
        let upcoming = forecasts.filter { f in
            (snoozed[f.sku].map { $0 <= now } ?? true) && f.daysLeft(now) > leadDays
        }
        guard let first = upcoming.min(by: { $0.runsOutAt < $1.runsOutAt }) else { return nil }
        // Primer instante en que daysLeft() baja a leadDays
        let dueAt = first.runsOutAt.addingTimeInterval(-Double(leadDays + 1) * day + 0.001)
        let startOfDay = calendar.startOfDay(for: dueAt)
        guard var at = calendar.date(bySettingHour: reminderHour, minute: 0, second: 0, of: startOfDay) else { return nil }
        // Si ese día pasa a "para reponer" después de las 10, el aviso sale al día siguiente
        if at < dueAt, let next = calendar.date(byAdding: .day, value: 1, to: at) { at = next }
        let skus = due(forecasts, store: first.store, now: at, snoozed: snoozed)
            .filter { $0.daysLeft(now) > leadDays }.map(\.sku)
        return Reminder(at: at, store: first.store, skus: skus.isEmpty ? [first.sku] : skus)
    }

    /// "Se acaba mañana" · "Ya se te debió acabar": es un cálculo, no se afirma que se acabó
    static func status(_ daysLeft: Int) -> String {
        switch daysLeft {
        case ..<0: return "Ya se te debió acabar"
        case 0: return "Se acaba hoy"
        case 1: return "Se acaba mañana"
        default: return "Se acaba en \(daysLeft) días"
        }
    }

    private static func clamp(_ days: Double) -> Double { min(max(days, minDays), maxDays) }

    private static func median(_ values: [Double]) -> Double {
        let s = values.sorted()
        return s.count % 2 == 1 ? s[s.count / 2] : (s[s.count / 2 - 1] + s[s.count / 2]) / 2
    }
}
