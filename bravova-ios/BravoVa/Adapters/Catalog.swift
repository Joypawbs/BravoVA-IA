import Foundation

/// Catálogo de solo lectura cargado una vez desde los JSON exportados de Kotlin.
/// Si un archivo falta o está dañado, el catálogo queda vacío y la pantalla lo dice
/// (nunca se inventan productos de relleno).
final class Catalog {
    static let shared = Catalog()

    let bravoProducts: [Product]
    let arcaProducts: [Product]
    let bravoSections: [CatalogSection]
    let arcaSections: [CatalogSection]
    let homeBravoSections: [String]
    let bravoBranches: [String]
    let recipes: [Recipe]
    private let descriptions: [String: ProductDescription]
    private let bySku: [String: Product]

    private init() {
        let file: CatalogFile? = Catalog.load("catalogo")
        bravoProducts = file?.bravoProducts ?? []
        arcaProducts = file?.arcaProducts ?? []
        bravoSections = file?.bravoSections ?? []
        arcaSections = file?.arcaSections ?? []
        homeBravoSections = file?.homeBravoSections ?? []
        bravoBranches = file?.bravoBranches ?? []
        recipes = Catalog.load("recetas") ?? []
        descriptions = Catalog.load("descripciones") ?? [:]
        bySku = Dictionary((bravoProducts + arcaProducts).map { ($0.sku, $0) }, uniquingKeysWith: { a, _ in a })
        // Fotos corregidas (fotos.json: sku → url o null). Si falla, se queda el catálogo tal cual.
        let overrides: [String: String?] = Catalog.load("fotos") ?? [:]
        photoOverrides = overrides
        let withPhoto = (bravoProducts + arcaProducts).filter { Catalog.photoURL(for: $0, overrides: overrides) != nil }.count
        // Control del CI: el catálogo completo debe cargar (ver ios-swift.yml y release.yml)
        print("CATALOGO bravo=\(bravoProducts.count) arca=\(arcaProducts.count) conFoto=\(withPhoto)")
    }

    private let photoOverrides: [String: String?]

    /// URL de la foto del producto, con la corrección aplicada si existe.
    func photoURL(for product: Product) -> URL? { Catalog.photoURL(for: product, overrides: photoOverrides) }

    private static func photoURL(for product: Product, overrides: [String: String?]) -> URL? {
        let raw: String?
        if let entry = overrides[product.sku] { raw = entry } else { raw = product.imageUrl }
        guard let raw, !raw.isEmpty else { return nil }
        return URL(string: raw)
    }

    func products(for store: StoreMode) -> [Product] { store == .bravo ? bravoProducts : arcaProducts }

    // MARK: Pasillos (agrupados una vez; antes cada fila recorría los 500 productos)

    private lazy var byCategory: [StoreMode: [String: [Product]]] = [
        .bravo: Dictionary(grouping: bravoProducts, by: \.category),
        .arca: Dictionary(grouping: arcaProducts, by: \.category),
    ]

    func products(in category: String, store: StoreMode) -> [Product] { byCategory[store]?[category] ?? [] }

    // MARK: Búsqueda (índice precalculado: sin tildes ni mayúsculas, se calcula una sola vez)

    private lazy var searchIndex: [String: (name: String, all: String)] = Dictionary(
        uniqueKeysWithValues: (bravoProducts + arcaProducts).map { p in
            (p.sku, (p.name.folded, "\(p.name) \(p.category) \(p.badge)".folded))
        })

    /// Productos que contienen TODAS las palabras buscadas ("arroz 5 lb"), los que empiezan
    /// con lo buscado primero. Ignora tildes y mayúsculas.
    func search(_ query: String, in store: StoreMode) -> [Product] {
        let q = query.folded
        let words = q.split(separator: " ").map(String.init)
        guard !words.isEmpty else { return [] }
        return products(for: store)
            .compactMap { p -> (Product, Int)? in
                guard let key = searchIndex[p.sku], words.allSatisfy({ key.all.contains($0) }) else { return nil }
                return (p, Self.rank(name: key.name, query: q))
            }
            .enumerated()
            .sorted { $0.element.1 != $1.element.1 ? $0.element.1 < $1.element.1 : $0.offset < $1.offset }
            .map(\.element.0)
    }

    private static func rank(name: String, query: String) -> Int {
        if name.hasPrefix(query) { return 0 }
        if name.contains(" " + query) { return 1 }
        return name.contains(query) ? 2 : 3
    }
    func sections(for store: StoreMode) -> [CatalogSection] { store == .bravo ? bravoSections : arcaSections }
    /// Sucursales para recoger: las de Bravo vienen del catálogo; El Arca tiene una sola tienda
    func branches(for store: StoreMode) -> [String] { store == .bravo ? bravoBranches : [store.title] }
    func product(sku: String) -> Product? { bySku[sku] }
    func description(for sku: String) -> ProductDescription? { descriptions[sku] }

    private static func load<T: Decodable>(_ name: String) -> T? {
        guard let url = Bundle.main.url(forResource: name, withExtension: "json"),
              let data = try? Data(contentsOf: url) else { return nil }
        do { return try JSONDecoder().decode(T.self, from: data) }
        catch { print("Catálogo: no se pudo leer \(name).json: \(error)"); return nil }
    }
}
