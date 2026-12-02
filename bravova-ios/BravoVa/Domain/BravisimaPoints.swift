import Foundation

/// Puntos del Bravísimo Club dentro de BravoVa, con las reglas que la app ya muestra:
/// - 1 punto por cada RD$100 de los pedidos de Bravo (lo que se paga, sin lo canjeado).
/// - Cada punto vale RD$1 y se canjea desde 100 puntos, sin pasar del subtotal del pedido.
/// - Los puntos de cada año vencen el 31 de marzo del año siguiente.
/// Al canjear se gastan primero los más viejos (los que vencen antes).
///
/// No hay un saldo guardado aparte: todo sale de los pedidos del teléfono, así los de antes ya
/// tienen historial. Es una estimación; el saldo oficial lo da Bravo en caja o en sus canales.
/// Misma lógica que domain/BravisimaPoints.kt de Android.
enum BravisimaPoints {
    static let minimumToRedeem = 100

    struct Movement: Identifiable, Hashable {
        enum Kind: Hashable { case earned, used, expired }
        let kind: Kind
        /// Con signo: positivo si se ganó, negativo si se usó o venció
        let points: Int
        let date: Date
        var orderID: String? = nil
        var id: String { "\(kind)-\(orderID ?? "")-\(date.timeIntervalSince1970)" }
    }

    struct Ledger: Hashable {
        let balance: Int
        /// Del más reciente al más viejo
        let movements: [Movement]
        /// Los próximos que vencen
        let nextExpiry: (points: Int, date: Date)?

        static func == (a: Ledger, b: Ledger) -> Bool { a.balance == b.balance && a.movements == b.movements }
        func hash(into hasher: inout Hasher) { hasher.combine(balance); hasher.combine(movements) }
    }

    /// Puntos que da una compra: lo pagado (subtotal menos lo canjeado) entre 100
    static func earned(subtotal: Int, used: Int) -> Int { max(0, subtotal - used) / 100 }

    /// Cuánto se puede descontar en un pedido: nada por debajo de 100 puntos, y nunca más del subtotal
    static func redeemable(balance: Int, subtotal: Int) -> Int {
        balance >= minimumToRedeem ? max(0, min(balance, subtotal)) : 0
    }

    /// Los puntos de `year` dejan de valer al empezar el 1 de abril de `year` + 1
    static func expiresAt(_ year: Int, calendar: Calendar) -> Date {
        calendar.date(from: DateComponents(year: year + 1, month: 4, day: 1)) ?? .distantFuture
    }

    static func ledger(orders: [Order], now: Date = .now, calendar: Calendar = .current) -> Ledger {
        var movements: [Movement] = []
        // Año en que se ganaron → puntos que quedan de ese año
        var buckets: [Int: Int] = [:]

        func expire(until time: Date) {
            for year in buckets.keys.sorted() where expiresAt(year, calendar: calendar) <= time {
                movements.append(Movement(kind: .expired, points: -(buckets[year] ?? 0),
                                          date: expiresAt(year, calendar: calendar).addingTimeInterval(-1)))
                buckets[year] = nil
            }
        }

        func spend(_ points: Int) {
            var left = points
            for year in buckets.keys.sorted() where left > 0 {
                let take = min(left, buckets[year] ?? 0)
                buckets[year] = (buckets[year] ?? 0) - take
                left -= take
                if buckets[year] == 0 { buckets[year] = nil }
            }
        }

        for order in orders.filter({ $0.store == StoreMode.bravo.rawValue }).sorted(by: { $0.date < $1.date }) {
            expire(until: order.date)
            let used = order.pointsUsed ?? 0
            if used > 0 {
                spend(used)
                movements.append(Movement(kind: .used, points: -used, date: order.date, orderID: order.id))
            }
            let earned = order.earnedPoints
            if earned > 0 {
                let year = calendar.component(.year, from: order.date)
                buckets[year, default: 0] += earned
                movements.append(Movement(kind: .earned, points: earned, date: order.date, orderID: order.id))
            }
        }
        expire(until: now)

        let next = buckets.keys.sorted().first.map { year in
            (points: buckets[year] ?? 0, date: expiresAt(year, calendar: calendar).addingTimeInterval(-1))
        }
        // Orden estable: del más reciente al más viejo
        let sorted = movements.enumerated().sorted { $0.element.date == $1.element.date ? $0.offset < $1.offset : $0.element.date > $1.element.date }.map(\.element)
        return Ledger(balance: buckets.values.reduce(0, +), movements: sorted, nextExpiry: next)
    }
}
