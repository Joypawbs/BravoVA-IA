import SwiftUI

/// Estado de BravDev. Se edita un borrador (guardado en este iPhone, sobrevive a cerrar la app)
/// y se publica de una vez como una revisión nueva en la nube.
@MainActor
@Observable
final class DevStore {
    enum Shop: String, CaseIterable, Identifiable {
        case bravo, arca
        var id: String { rawValue }
        var title: String { self == .bravo ? "Supermercados Bravo" : "El Arca Petshop" }
        var shortName: String { self == .bravo ? "Bravo" : "El Arca" }
        var accent: Color { self == .bravo ? Brand.bravoRed : Brand.arcaTeal }
    }

    enum Connection: Equatable {
        case loading
        case ready
        /// Repositorio listo pero sin nada publicado todavía
        case nothingPublished
        case failed(CloudError)
    }

    enum PublishState: Equatable {
        case idle, publishing
        case done(revision: Int)
        case failed(CloudError)
    }

    /// Un cambio pendiente de publicar, contado en palabras
    struct Change: Identifiable {
        let id: String
        let title: String
        let detail: String
        let symbol: String
    }

    // MARK: Datos

    let bravo: [Product]
    let arca: [Product]
    private let bySku: [String: Product]
    /// Etiquetas que ya usa el catálogo (para sugerirlas al editar)
    let knownBadges: [String]

    /// Última revisión publicada que se conoce (guardada: es la base del borrador)
    private(set) var published = RemoteContent.empty {
        didSet { Self.save(published, key: Self.baseKey) }
    }
    private var publishedSha: String? = UserDefaults.standard.string(forKey: "bravdev.publicado.sha") {
        didSet {
            if let publishedSha { UserDefaults.standard.set(publishedSha, forKey: "bravdev.publicado.sha") }
            else { UserDefaults.standard.removeObject(forKey: "bravdev.publicado.sha") }
        }
    }
    private(set) var connection = Connection.loading
    private(set) var publishState = PublishState.idle
    private(set) var hasToken = TokenVault.token != nil

    var draft = RemoteContent.empty {
        didSet { Self.save(draft, key: Self.draftKey) }
    }

    private let client = GitHubClient()
    private static let draftKey = "bravdev.borrador"
    private static let baseKey = "bravdev.publicado"

    init() {
        let file = Self.loadCatalog()
        bravo = file?.bravoProducts ?? []
        arca = file?.arcaProducts ?? []
        bySku = Dictionary((bravo + arca).map { ($0.sku, $0) }, uniquingKeysWith: { a, _ in a })
        // Las 8 etiquetas que más usa el catálogo (las demás se escriben a mano)
        let counts = Dictionary((bravo + arca).map(\.badge).filter { !$0.isEmpty }.map { ($0, 1) }, uniquingKeysWith: +)
        knownBadges = counts.sorted { $0.value != $1.value ? $0.value > $1.value : $0.key < $1.key }.prefix(8).map(\.key)
        let base = Self.load(key: Self.baseKey) ?? .empty
        published = base
        draft = Self.load(key: Self.draftKey) ?? base
    }

    func products(_ shop: Shop) -> [Product] { shop == .bravo ? bravo : arca }
    func base(_ sku: String) -> Product? { bySku[sku] }

    /// El producto como quedará al publicar el borrador
    func current(_ product: Product) -> Product { product.patched(draft.products[product.sku]) }
    func isHidden(_ sku: String) -> Bool { draft.products[sku]?.hidden == true }
    func isEdited(_ sku: String) -> Bool { draft.products[sku] != published.products[sku] }

    // MARK: Editar

    /// Guarda solo lo que difiere del catálogo de la app (lo demás queda como viene).
    /// La venta por libra se guarda solo si cambia lo que el pasillo ya decide.
    func update(_ sku: String, price: Int, name: String, badge: String, hidden: Bool, byWeight: Bool) {
        guard let base = bySku[sku] else { return }
        let cleanName = String(name.trimmed.prefix(80))
        let cleanBadge = String(badge.trimmed.prefix(24))
        let patch = RemoteContent.ProductPatch(
            price: price == base.price ? nil : price,
            name: cleanName == base.name || cleanName.isEmpty ? nil : cleanName,
            badge: cleanBadge == base.badge ? nil : cleanBadge,
            hidden: hidden ? true : nil,
            byWeight: !base.isPricedPerPound || byWeight == base.weighedByDefault ? nil : byWeight)
        draft.products[sku] = patch.isEmpty ? nil : patch
    }

    func reset(_ sku: String) { draft.products[sku] = nil }

    // MARK: Envío

    /// Envío del borrador para una tienda (nil = "se confirma al entregar")
    func deliveryFee(_ shop: Shop) -> Int? { draft.deliveryFee(for: shop.rawValue) }

    func setDeliveryFee(_ shop: Shop, _ fee: Int?) {
        var fees = draft.deliveryFees ?? [:]
        fees[shop.rawValue] = fee.map { min(max($0, 0), RemoteContent.maxDeliveryFee) }
        draft.deliveryFees = fees.isEmpty ? nil : fees
    }

    func discardChanges() { draft = published }

    // MARK: Cambios pendientes

    var changes: [Change] {
        var list: [Change] = []
        if draft.notice != published.notice {
            list.append(Change(id: "aviso", title: "Aviso de Inicio", detail: noticeSummary(draft.notice), symbol: "megaphone"))
        }
        for shop in Shop.allCases where draft.deliveryFee(for: shop.rawValue) != published.deliveryFee(for: shop.rawValue) {
            list.append(Change(id: "envio.\(shop.rawValue)", title: "Envío de \(shop.shortName)",
                               detail: "\(feeSummary(published.deliveryFee(for: shop.rawValue))) → \(feeSummary(draft.deliveryFee(for: shop.rawValue)))",
                               symbol: "shippingbox"))
        }
        let skus = Set(draft.products.keys).union(published.products.keys).sorted()
        for sku in skus where draft.products[sku] != published.products[sku] {
            guard let base = bySku[sku] else { continue }
            list.append(Change(id: sku, title: base.patched(draft.products[sku]).name,
                               detail: describe(base, from: published.products[sku], to: draft.products[sku]),
                               symbol: draft.products[sku]?.hidden == true ? "eye.slash" : "tag"))
        }
        return list
    }

    private func describe(_ base: Product, from old: RemoteContent.ProductPatch?, to new: RemoteContent.ProductPatch?) -> String {
        let before = base.patched(old), after = base.patched(new)
        let parts = [
            before.price != after.price ? "\(Money.rd(before.price)) → \(Money.rd(after.price))" : nil,
            before.name != after.name ? "nombre nuevo" : nil,
            before.badge != after.badge ? (after.badge.isEmpty ? "sin etiqueta" : "etiqueta «\(after.badge)»") : nil,
            (old?.hidden == true) != (new?.hidden == true) ? (new?.hidden == true ? "se oculta" : "vuelve a mostrarse") : nil,
            before.saleUnit != after.saleUnit ? (after.saleUnit == .pound ? "por libra" : "por unidad") : nil,
        ].compactMap { $0 }
        return parts.isEmpty ? "vuelve al catálogo de la app" : parts.joined(separator: " · ")
    }

    private func feeSummary(_ fee: Int?) -> String {
        fee.map { $0 == 0 ? "gratis" : Money.rd($0) } ?? "se confirma al entregar"
    }

    private func noticeSummary(_ n: RemoteContent.Notice?) -> String {
        guard let n else { return "sin aviso" }
        return n.active ? "«\(n.title.isEmpty ? n.message : n.title)»" : "oculto"
    }

    // MARK: Nube

    /// Lee lo publicado. Si el borrador partía de una revisión vieja (otro publicó desde otro
    /// iPhone), se conservan las ediciones locales encima de lo nuevo.
    func reload() async {
        connection = .loading
        do {
            if let snapshot = try await client.read(token: TokenVault.token) {
                adopt(snapshot.content, sha: snapshot.sha)
                connection = .ready
            } else {
                adopt(.empty, sha: nil)
                connection = .nothingPublished
            }
        } catch let error as CloudError {
            connection = .failed(error)
        } catch {
            connection = .failed(.offline)
        }
    }

    /// Toma lo publicado como base nueva y vuelve a poner encima lo que se editó en este iPhone
    private func adopt(_ content: RemoteContent, sha: String?) {
        let noticeEdited = draft.notice != published.notice
        let edited = draft.products.filter { published.products[$0.key] != $0.value }
        let removed = published.products.keys.filter { draft.products[$0] == nil }
        var next = content
        if noticeEdited { next.notice = draft.notice }
        var mergedFees = content.deliveryFees ?? [:]
        for shop in Shop.allCases {
            let key = shop.rawValue
            if draft.deliveryFee(for: key) != published.deliveryFee(for: key) {
                mergedFees[key] = draft.deliveryFee(for: key)
            }
        }
        next.deliveryFees = mergedFees.isEmpty ? nil : mergedFees
        next.products.merge(edited) { _, mine in mine }
        removed.forEach { next.products[$0] = nil }
        published = content
        publishedSha = sha
        draft = next
    }

    func publish() async {
        guard let token = TokenVault.token else { publishState = .failed(.noToken); return }
        guard var next = draft.validated(knownSkus: Set(bySku.keys)) else { return }
        publishState = .publishing
        next.revision = published.revision + 1
        next.updatedAt = .now
        do {
            publishedSha = try await client.write(next, replacing: publishedSha, token: token)
            published = next
            draft = next
            connection = .ready
            publishState = .done(revision: next.revision)
        } catch let error as CloudError {
            publishState = .failed(error)
            if error == .conflict { await reload() }
        } catch {
            publishState = .failed(.offline)
        }
    }

    // MARK: Token

    func saveToken(_ token: String) async -> CloudError? {
        let trimmed = token.trimmed
        guard !trimmed.isEmpty else { return .noToken }
        do {
            try await client.checkAccess(token: trimmed)
            TokenVault.save(trimmed)
            hasToken = TokenVault.token != nil
            await reload()
            return nil
        } catch let error as CloudError {
            return error
        } catch {
            return .offline
        }
    }

    func removeToken() {
        TokenVault.remove()
        hasToken = false
    }

    // MARK: Disco

    private static func save(_ content: RemoteContent, key: String) {
        if let data = try? RemoteContent.encoder.encode(content) {
            UserDefaults.standard.set(data, forKey: key)
        }
    }

    private static func load(key: String) -> RemoteContent? {
        guard let data = UserDefaults.standard.data(forKey: key) else { return nil }
        return try? RemoteContent.decoder.decode(RemoteContent.self, from: data)
    }

    private static func loadCatalog() -> CatalogFile? {
        guard let url = Bundle.main.url(forResource: "catalogo", withExtension: "json"),
              let data = try? Data(contentsOf: url) else { return nil }
        return try? JSONDecoder().decode(CatalogFile.self, from: data)
    }
}

private extension String {
    var trimmed: String { trimmingCharacters(in: .whitespacesAndNewlines) }
}
