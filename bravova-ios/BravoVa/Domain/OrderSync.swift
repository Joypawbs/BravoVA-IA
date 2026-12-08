import Foundation

/// Un pedido como viaja a la nube de la cuenta. `json` es el pedido con el mismo formato en iOS y
/// Android (fechas en milisegundos enteros); un pedido borrado viaja sin JSON y con `deleted`, para
/// que el otro teléfono también lo borre y no vuelva al mezclar.
struct CloudOrder: Equatable {
    let key: String
    let json: String?
    /// Milisegundos desde 1970
    let updatedAt: Int64
    let deleted: Bool
}

/// Nube de los pedidos de cada cuenta. nil o false = no se pudo (sin conexión, sin sesión).
protocol OrderCloudPort {
    func fetch(uid: String) async -> [CloudOrder]?
    func push(uid: String, orders: [CloudOrder]) async -> Bool
}

/// Mezcla los pedidos del teléfono con los de la nube: por pedido gana el cambio más reciente.
/// Así iOS y Android terminan con los mismos pedidos y, por eso, con los mismos puntos Bravísima.
enum OrderSync {
    struct Result {
        /// Cómo quedan los pedidos del teléfono
        let orders: [Order]
        /// Lo que falta subir
        let push: [CloudOrder]
        /// Si los pedidos del teléfono cambiaron (si no, no hace falta guardar)
        let changed: Bool
    }

    static func millis(_ date: Date) -> Int64 { Int64((date.timeIntervalSince1970 * 1000).rounded()) }

    /// Clave del pedido en la nube: el número solo es único en cada teléfono, la fecha lo completa
    static func key(_ order: Order) -> String { "\(order.id)_\(millis(order.date))" }

    /// Cuándo cambió por última vez (los pedidos de antes de la 4.7 no lo guardaban)
    static func stamp(_ order: Order) -> Int64 { millis(order.updatedAt ?? order.confirmedAt ?? order.date) }

    /// Fechas como milisegundos enteros, igual que Android (un Double con decimales no lo lee Kotlin)
    static let encoder: JSONEncoder = {
        let e = JSONEncoder()
        e.dateEncodingStrategy = .custom { date, encoder in
            var c = encoder.singleValueContainer()
            try c.encode(millis(date))
        }
        return e
    }()

    static let decoder: JSONDecoder = {
        let d = JSONDecoder()
        d.dateDecodingStrategy = .custom { decoder in
            Date(timeIntervalSince1970: try decoder.singleValueContainer().decode(Double.self) / 1000)
        }
        return d
    }()

    static func encode(_ order: Order) -> String? {
        (try? encoder.encode(order)).flatMap { String(data: $0, encoding: .utf8) }
    }

    static func decode(_ text: String) -> Order? { try? decoder.decode(Order.self, from: Data(text.utf8)) }

    /// `tombstones`: pedidos borrados en este teléfono (clave → cuándo, en milisegundos). Los
    /// pedidos de otra cuenta que sigan en el teléfono se quedan, pero no se suben a esta.
    static func merge(uid: String, local: [Order], tombstones: [String: Int64], remote: [CloudOrder]) -> Result {
        let remoteByKey = Dictionary(remote.map { ($0.key, $0) }, uniquingKeysWith: { a, _ in a })
        var merged = Dictionary(local.map { (key($0), $0) }, uniquingKeysWith: { a, _ in a })
        var changed = false

        for r in remote {
            let mine = merged[r.key]
            let newer = mine.map { r.updatedAt > stamp($0) } ?? true
            let deletedHere = (tombstones[r.key] ?? .min) >= r.updatedAt
            let incoming = r.deleted ? nil : r.json.flatMap(decode)
            if r.deleted, let mine, r.updatedAt >= stamp(mine) {
                merged[r.key] = nil
                changed = true
            } else if var incoming, newer, !deletedHere {
                incoming.owner = uid
                merged[r.key] = incoming
                changed = true
            }
        }

        // Los pedidos sin dueño (de antes de iniciar sesión) pasan a ser de esta cuenta
        for (k, o) in merged where o.owner == nil {
            merged[k]?.owner = uid
            changed = true
        }

        let uploads: [CloudOrder] = merged.values.filter { $0.owner == uid }.compactMap { o in
            let there = remoteByKey[key(o)]
            guard there == nil || stamp(o) > there!.updatedAt || there!.deleted, let json = encode(o) else { return nil }
            return CloudOrder(key: key(o), json: json, updatedAt: stamp(o), deleted: false)
        }
        let deletions: [CloudOrder] = tombstones.compactMap { k, at in
            if let there = remoteByKey[k], there.deleted || at < there.updatedAt { return nil }
            return CloudOrder(key: k, json: nil, updatedAt: at, deleted: true)
        }

        return Result(orders: merged.values.sorted { $0.date > $1.date }, push: uploads + deletions, changed: changed)
    }
}
