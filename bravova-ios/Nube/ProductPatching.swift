import Foundation

extension Product {
    /// El producto con los cambios publicados desde BravDev (lo que no cambia se queda igual)
    func patched(_ patch: RemoteContent.ProductPatch?) -> Product {
        guard let patch else { return self }
        return Product(sku: sku, name: patch.name ?? name, price: patch.price ?? price, category: category,
                       unit: unit, isBravo: isBravo, artType: artType, colorHex: colorHex,
                       badge: patch.badge ?? badge, imageUrl: imageUrl, byWeight: patch.byWeight ?? byWeight)
    }
}
