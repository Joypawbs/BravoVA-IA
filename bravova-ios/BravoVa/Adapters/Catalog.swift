import Foundation

/// Catálogo cargado desde los JSON que trae la app, con lo publicado desde BravDev encima
/// (precios, nombres, etiquetas y productos ocultos). Si un archivo falta o está dañado, el
/// catálogo queda vacío y la pantalla lo dice (nunca se inventan productos de relleno).
final class Catalog {
    static let shared = Catalog()

    private(set) var bravoProducts: [Product]
    private(set) var arcaProducts: [Product]
    let bravoSections: [CatalogSection]
    let arcaSections: [CatalogSection]
    let homeBravoSections: [String]
    let bravoBranches: [String]
    let recipes: [Recipe]
    private let descriptions: [String: ProductDescription]
    private var bySku: [String: Product]
    /// El catálogo tal como viene en la app, sin cambios de la nube
    private let baseBravo: [Product]
    private let baseArca: [Product]
    /// Lo publicado que está aplicado ahora mismo
    private(set) var content = RemoteContent.empty
    /// Todos los SKUs de la app, ocultos incluidos (para validar lo que llega de la nube)
    var knownSkus: Set<String> { Set((baseBravo + baseArca).map(\.sku)) }

    private init() {
        let file: CatalogFile? = Catalog.load("catalogo")
        baseBravo = file?.bravoProducts ?? []
        baseArca = file?.arcaProducts ?? []
        bravoProducts = baseBravo
        arcaProducts = baseArca
        bravoSections = file?.bravoSections ?? []
        arcaSections = file?.arcaSections ?? []
        homeBravoSections = file?.homeBravoSections ?? []
        bravoBranches = file?.bravoBranches ?? []
        recipes = Catalog.load("recetas") ?? []
        descriptions = Catalog.load("descripciones") ?? [:]
        bySku = Dictionary((baseBravo + baseArca).map { ($0.sku, $0) }, uniquingKeysWith: { a, _ in a })
        // Fotos corregidas (fotos.json: sku → url o null). Si falla, se queda el catálogo tal cual.
        let overrides: [String: String?] = Catalog.load("fotos") ?? [:]
        photoOverrides = overrides
        // Fotos del carrusel de la ficha (fotos_extra.json: sku → [urls]), después de la principal
        extraPhotos = Catalog.load("fotos_extra") ?? [:]
        let withPhoto = (baseBravo + baseArca).filter { Catalog.photoURL(for: $0, overrides: overrides) != nil }.count
        // Control del CI: el catálogo completo debe cargar (ver ios-swift.yml y release.yml)
        print("CATALOGO bravo=\(baseBravo.count) arca=\(baseArca.count) conFoto=\(withPhoto)")
        rebuildIndexes()
        // Lo último publicado que ya se había descargado (funciona sin conexión)
        if let cached = RemoteContentCache.load() { apply(cached) }
    }

    /// Aplica lo publicado desde BravDev sobre el catálogo de la app. Se llama antes de que se
    /// pinte la tienda (al arrancar), así las listas y la búsqueda nacen ya con los cambios.
    @discardableResult
    func apply(_ published: RemoteContent) -> Bool {
        guard let valid = published.validated(knownSkus: knownSkus) else { return false }
        content = valid
        let patch = { (p: Product) in p.patched(valid.products[p.sku]) }
        let visible = { (p: Product) in valid.products[p.sku]?.hidden != true }
        bravoProducts = baseBravo.map(patch).filter(visible)
        arcaProducts = baseArca.map(patch).filter(visible)
        // Los ocultos siguen aquí: los pedidos y listas viejas los encuentran
        bySku = Dictionary((baseBravo + baseArca).map { ($0.sku, patch($0)) }, uniquingKeysWith: { a, _ in a })
        rebuildIndexes()
        return true
    }

    func isHidden(_ sku: String) -> Bool { content.products[sku]?.hidden == true }

    private let photoOverrides: [String: String?]

    /// URL de la foto del producto, con la corrección aplicada si existe.
    func photoURL(for product: Product) -> URL? { Catalog.photoURL(for: product, overrides: photoOverrides) }

    private let extraPhotos: [String: [String]]

    /// Todas las fotos del producto para el carrusel de la ficha: la principal y las de atrás, etiqueta…
    func photoURLs(for product: Product) -> [URL] {
        [photoURL(for: product)].compactMap { $0 } + (extraPhotos[product.sku] ?? []).compactMap(URL.init(string:))
    }

    private static func photoURL(for product: Product, overrides: [String: String?]) -> URL? {
        let raw: String?
        if let entry = overrides[product.sku] { raw = entry } else { raw = product.imageUrl }
        guard let raw, !raw.isEmpty else { return nil }
        return URL(string: raw)
    }

    func products(for store: StoreMode) -> [Product] { store == .bravo ? bravoProducts : arcaProducts }

    // MARK: Pasillos y búsqueda (se reconstruyen tras aplicar cambios remotos)

    private var byCategory: [StoreMode: [String: [Product]]] = [:]

    func products(in category: String, store: StoreMode) -> [Product] { byCategory[store]?[category] ?? [] }

    private var searchIndex: [String: (name: String, all: String)] = [:]

    private func rebuildIndexes() {
        byCategory = [
            .bravo: Dictionary(grouping: bravoProducts, by: \.category),
            .arca: Dictionary(grouping: arcaProducts, by: \.category),
        ]
        searchIndex = Dictionary(
            (bravoProducts + arcaProducts).map { p in
                (p.sku, (p.name.folded, "\(p.name) \(p.category) \(p.badge)".folded))
            },
            uniquingKeysWith: { first, _ in first }
        )
    }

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
    /// Producto solo si no está oculto en BravDev (para comprar, compartir y recomendar en IA)
    func availableProduct(sku: String) -> Product? { isHidden(sku) ? nil : bySku[sku] }
    func description(for sku: String) -> ProductDescription? { descriptions[sku] }

    private static func load<T: Decodable>(_ name: String) -> T? {
        guard let url = Bundle.main.url(forResource: name, withExtension: "json"),
              let data = try? Data(contentsOf: url) else { return nil }
        do { return try JSONDecoder().decode(T.self, from: data) }
        catch { print("Catálogo: no se pudo leer \(name).json: \(error)"); return nil }
    }
}
