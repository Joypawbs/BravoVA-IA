import Foundation

/// Lo que BravDev publica en la nube y BravoVa aplica sin reinstalar: un único JSON en el
/// repositorio de datos (no en el del código). Solo datos: precios, nombres, etiquetas,
/// productos ocultos, venta por libra, costo de envío y un aviso en Inicio. Las pantallas nuevas
/// siguen necesitando una IPA.
///
/// Los campos de la 4.3 son opcionales y el esquema sigue en 1: las versiones anteriores ignoran
/// lo que no conocen y siguen aplicando el resto.
struct RemoteContent: Codable, Equatable {
    static let currentSchema = 1
    /// Tope razonable del envío (RD$) para no publicar un error de dedo
    static let maxDeliveryFee = 2_000

    var schema: Int = RemoteContent.currentSchema
    /// Sube en cada publicación: BravoVa solo aplica una revisión más nueva que la que tiene
    var revision: Int
    var updatedAt: Date
    var notice: Notice?
    /// SKU → cambios sobre el catálogo que trae la app
    var products: [String: ProductPatch]
    /// Costo del envío a domicilio por tienda ("bravo", "arca") en RD$. Sin publicar = la app
    /// dice que se confirma al entregar (nunca inventa un monto)
    var deliveryFees: [String: Int]? = nil

    struct Notice: Codable, Equatable {
        var title: String
        var message: String
        var active: Bool
    }

    /// Cambios de un producto. nil = se queda como en el catálogo de la app.
    struct ProductPatch: Codable, Equatable {
        var price: Int?
        var name: String?
        var badge: String?
        /// Oculto en la tienda (sigue existiendo para los pedidos ya hechos)
        var hidden: Bool?
        /// Se pide por peso (true) o por unidad (false). Solo cuenta en lo que tiene precio por libra
        var byWeight: Bool? = nil

        var isEmpty: Bool { price == nil && name == nil && badge == nil && hidden != true && byWeight == nil }
    }

    static let empty = RemoteContent(revision: 0, updatedAt: .distantPast, notice: nil, products: [:])

    /// Descarta lo que no tiene sentido antes de usarlo: esquema desconocido, SKUs que no están
    /// en el catálogo, precios no positivos o absurdos y textos vacíos. Nunca se aplica a ciegas.
    func validated(knownSkus: Set<String>) -> RemoteContent? {
        guard schema == Self.currentSchema, revision >= 0 else { return nil }
        var clean = self
        clean.products = products.reduce(into: [:]) { result, entry in
            guard knownSkus.contains(entry.key) else { return }
            var patch = entry.value
            if let p = patch.price, !(1...1_000_000).contains(p) { patch.price = nil }
            patch.name = patch.name?.cleaned(max: 80)
            patch.badge = patch.badge.map { $0.cleaned(max: 24) ?? "" }
            if patch.hidden == false { patch.hidden = nil }
            if !patch.isEmpty { result[entry.key] = patch }
        }
        if let n = notice {
            let title = n.title.cleaned(max: 60), message = n.message.cleaned(max: 240, multiline: true)
            clean.notice = (title ?? message) == nil ? nil : Notice(title: title ?? "", message: message ?? "", active: n.active)
        }
        let fees = (deliveryFees ?? [:]).filter { Self.shops.contains($0.key) && (0...Self.maxDeliveryFee).contains($0.value) }
        clean.deliveryFees = fees.isEmpty ? nil : fees
        return clean
    }

    /// Tiendas que pueden tener costo de envío
    static let shops: Set<String> = ["bravo", "arca"]

    /// Envío publicado para una tienda, si lo hay
    func deliveryFee(for shop: String) -> Int? { deliveryFees?[shop] }

    // MARK: JSON (fechas ISO 8601, claves ordenadas para que el historial del repo se lea bien)

    static let decoder: JSONDecoder = {
        let d = JSONDecoder()
        d.dateDecodingStrategy = .custom { decoder in
            let container = try decoder.singleValueContainer()
            let text = try container.decode(String.self)
            let fractional = ISO8601DateFormatter()
            fractional.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
            if let date = fractional.date(from: text) { return date }
            let basic = ISO8601DateFormatter()
            basic.formatOptions = [.withInternetDateTime]
            if let date = basic.date(from: text) { return date }
            throw DecodingError.dataCorruptedError(in: container, debugDescription: "Fecha ISO 8601 inválida: \(text)")
        }
        return d
    }()

    static let encoder: JSONEncoder = {
        let e = JSONEncoder()
        e.dateEncodingStrategy = .iso8601
        e.outputFormatting = [.prettyPrinted, .sortedKeys, .withoutEscapingSlashes]
        return e
    }()
}

/// Dónde vive el contenido publicado. Repositorio propio para los datos: el token de BravDev
/// solo puede escribir aquí, nunca en el código de la app.
enum CloudData {
    static let owner = "Joypawbs"
    static let repo = "BravoVa-datos"
    static let branch = "main"
    static let path = "contenido.json"

    /// Lectura pública y gratuita (la CDN de GitHub tarda unos minutos en refrescar)
    static let rawURL = URL(string: "https://raw.githubusercontent.com/\(owner)/\(repo)/\(branch)/\(path)")!
    /// API de contenidos: lectura al instante y escritura con token
    static let apiURL = URL(string: "https://api.github.com/repos/\(owner)/\(repo)/contents/\(path)")!
    static let webURL = URL(string: "https://github.com/\(owner)/\(repo)")!
}

private extension String {
    /// Sin espacios sobrantes ni caracteres de control y con tope de largo; vacío → nil
    func cleaned(max: Int, multiline: Bool = false) -> String? {
        let filtered = unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) || (multiline && $0 == "\n") }
        let t = String(String.UnicodeScalarView(filtered)).trimmingCharacters(in: .whitespacesAndNewlines)
        return t.isEmpty ? nil : String(t.prefix(max))
    }
}
