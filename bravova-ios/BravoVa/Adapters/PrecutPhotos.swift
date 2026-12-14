import UIKit

/// Recortes oficiales que el CI (recortar-fotos.yml) deja ya hechos en la rama fotos-ia,
/// carpeta recorte/<SKU>.webp: WebP con transparencia, producto ya recortado y centrado.
/// Solo existen para la foto principal; si falta (Vision falló o es un producto nuevo), no
/// se devuelve nada y ProductPhotos recorta el JPG al vuelo como siempre.
enum PrecutPhotos {
    /// URL del recorte a partir de la foto oficial, o nil si no corresponde.
    /// Solo si el path lleva "/fotos-ia/oficial/" y el archivo es "<SKU>.jpg" (la principal, no
    /// las del carrusel -2/-3): se cambia "/oficial/" por "/recorte/" y ".jpg" por ".webp".
    /// La query (p. ej. ?v=2) se conserva tal cual, que es un rompecachés.
    nonisolated static func url(for url: URL) -> URL? {
        guard var comps = URLComponents(url: url, resolvingAgainstBaseURL: false) else { return nil }
        let path = comps.path
        guard path.contains("/fotos-ia/oficial/"),
              url.lastPathComponent.range(of: #"^[A-Z]{3}-\d+\.jpg$"#, options: .regularExpression) != nil
        else { return nil }
        comps.path = String(path.replacingOccurrences(of: "/oficial/", with: "/recorte/").dropLast(4)) + ".webp"
        return comps.url
    }

    /// Foto lista a partir del recorte oficial, o nil si no hay recorte para esta URL.
    /// 1. disco (ya bajado) · 2. internet, si se permite (y se guarda en disco). Los 404 se
    /// recuerdan durante la sesión para no volver a pedirlos.
    static func image(for url: URL, allowNetwork: Bool) async -> UIImage? {
        guard let cut = self.url(for: url) else { return nil }
        if let data = PhotoFiles.saved(cut) { return decode(data) }
        guard allowNetwork else { return nil }
        if await PrecutMisses.shared.contains(cut) { return nil }
        guard let (data, response) = try? await URLSession.shared.data(from: cut),
              let http = response as? HTTPURLResponse else { return nil }
        if http.statusCode == 404 { await PrecutMisses.shared.insert(cut); return nil }
        guard (200..<300).contains(http.statusCode) else { return nil }
        PhotoFiles.save(data, for: cut)
        return decode(data)
    }

    /// El recorte ya viene hecho: solo se baja de tamaño, sin recortar ni rellenar el fondo
    nonisolated private static func decode(_ data: Data) -> UIImage? {
        guard let cg = ProductCutout.downsample(data, maxSide: 640) else { return nil }
        return UIImage(cgImage: cg)
    }
}

/// Recortes que dieron 404 en esta sesión: no se vuelven a pedir
actor PrecutMisses {
    static let shared = PrecutMisses()
    private var urls: Set<URL> = []
    func contains(_ url: URL) -> Bool { urls.contains(url) }
    func insert(_ url: URL) { urls.insert(url) }
    func clear() { urls.removeAll() }
}
