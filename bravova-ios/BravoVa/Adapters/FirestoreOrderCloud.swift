import Foundation
import OSLog

/// Pedidos de la cuenta en Cloud Firestore, por su API REST con el token de la sesión (sin el SDK
/// de Firestore, que es muy pesado, e igual que en Android). Las reglas de la base solo dejan a cada
/// usuario leer y escribir los suyos.
struct FirestoreOrderCloud: OrderCloudPort {
    let token: () async -> String?

    private static let project = "gen-lang-client-0590253686"
    /// La base que ya tenía el proyecto (plan gratis): los pedidos van en su propia colección
    private static let database = "ai-studio-android-bravova-a4e573d9-b4f2-44a4-af7f-b9667f2faaf3"
    private static let collection = "bravovaOrders"
    private static let documents = "projects/\(project)/databases/\(database)/documents"
    private static let base = "https://firestore.googleapis.com/v1/\(documents)"
    /// Firestore acepta hasta 500 escrituras juntas
    private static let maxWrites = 400
    private static let log = Logger(subsystem: "com.aistudio.bravova", category: "Nube")

    func fetch(uid: String) async -> [CloudOrder]? {
        guard let bearer = await token(), let url = URL(string: "\(Self.base)/users/\(uid):runQuery") else { return nil }
        // Una consulta (runQuery) y no el listado de la colección: esta base solo deja leer
        // colecciones con consultas, que son las que pasan por las reglas de seguridad
        let query: [String: Any] = ["structuredQuery": ["from": [["collectionId": Self.collection]]]]
        guard let data = await call(url, bearer: bearer, body: query),
              let rows = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] else { return nil }
        let found = rows.compactMap { ($0["document"] as? [String: Any]).flatMap(Self.read) }
        Self.log.info("Pedidos en la nube: \(found.count) leídos")
        return found
    }

    func push(uid: String, orders: [CloudOrder]) async -> Bool {
        guard let bearer = await token(), let url = URL(string: "\(Self.base):commit") else { return false }
        for start in stride(from: 0, to: orders.count, by: Self.maxWrites) {
            let chunk = orders[start..<min(start + Self.maxWrites, orders.count)]
            let writes = chunk.map { Self.write(uid: uid, $0) }
            guard await call(url, bearer: bearer, body: ["writes": writes]) != nil else { return false }
            Self.log.info("Pedidos en la nube: \(chunk.count) subidos")
        }
        return true
    }

    private static func read(_ doc: [String: Any]) -> CloudOrder? {
        guard let fields = doc["fields"] as? [String: [String: Any]],
              let key = (doc["name"] as? String)?.split(separator: "/").last.map(String.init) else { return nil }
        return CloudOrder(
            key: key,
            json: fields["order"]?["stringValue"] as? String,
            updatedAt: (fields["updatedAt"]?["integerValue"] as? String).flatMap { Int64($0) } ?? 0,
            deleted: fields["deleted"]?["booleanValue"] as? Bool ?? false
        )
    }

    private static func write(uid: String, _ order: CloudOrder) -> [String: Any] {
        ["update": [
            "name": "\(documents)/users/\(uid)/\(collection)/\(order.key)",
            "fields": [
                "order": ["stringValue": order.json ?? ""],
                "updatedAt": ["integerValue": String(order.updatedAt)],
                "deleted": ["booleanValue": order.deleted],
            ],
        ]]
    }

    /// El cuerpo de la respuesta si salió bien; nil si no
    private func call(_ url: URL, bearer: String, body: [String: Any]) async -> Data? {
        var request = URLRequest(url: url, timeoutInterval: 15)
        request.httpMethod = "POST"
        request.setValue("Bearer \(bearer)", forHTTPHeaderField: "Authorization")
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = try? JSONSerialization.data(withJSONObject: body)
        guard let (data, response) = try? await URLSession.shared.data(for: request) else { return nil }
        let code = (response as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(code) else {
            Self.log.info("Pedidos en la nube: HTTP \(code)")
            return nil
        }
        return data
    }
}
