import Foundation

/// Lee lo publicado por BravDev desde la CDN pública de GitHub (gratis, sin claves en la app)
struct GitHubContentReader: RemoteContentPort {
    func fetch() async -> RemoteContent? {
        let request = URLRequest(url: CloudData.rawURL, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 8)
        guard let (data, response) = try? await URLSession.shared.data(for: request),
              (response as? HTTPURLResponse)?.statusCode == 200 else { return nil }
        return try? RemoteContent.decoder.decode(RemoteContent.self, from: data)
    }
}

/// Última copia buena en disco: sin conexión se sigue viendo lo último publicado
enum RemoteContentCache {
    private static var file: URL? {
        try? FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask,
                                     appropriateFor: nil, create: true)
            .appendingPathComponent("contenido.json")
    }

    static func load() -> RemoteContent? {
        guard let file, let data = try? Data(contentsOf: file) else { return nil }
        return try? RemoteContent.decoder.decode(RemoteContent.self, from: data)
    }

    static func save(_ content: RemoteContent) {
        guard let file, let data = try? RemoteContent.encoder.encode(content) else { return }
        try? data.write(to: file, options: .atomic)
    }
}
