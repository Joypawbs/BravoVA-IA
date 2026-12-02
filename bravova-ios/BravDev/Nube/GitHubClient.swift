import Foundation

/// Errores de la nube contados en palabras de la tienda, no de programador
enum CloudError: LocalizedError, Equatable {
    case noToken
    case unauthorized
    case repoMissing
    case noPermission
    case conflict
    case offline
    case invalidData
    case server(Int)

    var errorDescription: String? {
        switch self {
        case .noToken: "Falta el token de GitHub. Agrégalo en Ajustes."
        case .unauthorized: "El token no es válido o venció. Crea uno nuevo en Ajustes."
        case .repoMissing: "No existe el repositorio \(CloudData.owner)/\(CloudData.repo)."
        case .noPermission: "El token no puede escribir en \(CloudData.repo). Dale permiso de Contents: lectura y escritura."
        case .conflict: "Alguien publicó mientras tanto. Se cargó lo nuevo: revisa y vuelve a publicar."
        case .offline: "Sin conexión. Tus cambios quedan guardados en este iPhone."
        case .invalidData: "Lo publicado no se pudo leer."
        case .server(let code): "GitHub respondió con un error (\(code)). Inténtalo en un momento."
        }
    }
}

/// API de contenidos de GitHub sobre un solo archivo (contenido.json del repositorio de datos).
/// El token solo viaja en la cabecera Authorization y nunca se imprime.
struct GitHubClient {
    struct Snapshot {
        let content: RemoteContent
        /// Identificador del archivo en GitHub: hace falta para reemplazarlo
        let sha: String
    }

    /// Lo publicado ahora mismo. nil = todavía no se publicó nada.
    /// Con token: API de GitHub (al instante y con el sha para publicar). Sin token: la misma CDN
    /// pública que lee BravoVa (sin límite de consultas; sin token no se publica, no hace falta el sha).
    func read(token: String?) async throws -> Snapshot? {
        guard let token, !token.isEmpty else { return try await readPublic() }
        var request = Self.request(CloudData.apiURL.appending(queryItems: [URLQueryItem(name: "ref", value: CloudData.branch)]), token: token)
        request.httpMethod = "GET"
        let (data, code) = try await send(request)
        switch code {
        case 200:
            guard let file = try? JSONDecoder().decode(ContentFile.self, from: data),
                  let raw = Data(base64Encoded: file.content.replacingOccurrences(of: "\n", with: "")),
                  let content = try? RemoteContent.decoder.decode(RemoteContent.self, from: raw)
            else { throw CloudError.invalidData }
            return Snapshot(content: content, sha: file.sha)
        case 404:
            // ¿Falta el archivo (nada publicado aún) o falta el repositorio entero?
            guard try await repoExists(token: token) else { throw CloudError.repoMissing }
            return nil
        default:
            throw Self.error(for: code)
        }
    }

    /// Publica una revisión nueva. `sha` es el del archivo que se leyó; si otro publicó después,
    /// GitHub lo rechaza (409) en vez de pisar su trabajo.
    func write(_ content: RemoteContent, replacing sha: String?, token: String) async throws -> String {
        var request = Self.request(CloudData.apiURL, token: token)
        request.httpMethod = "PUT"
        let body = WriteBody(message: "BravDev: revisión \(content.revision)",
                             content: try RemoteContent.encoder.encode(content).base64EncodedString(),
                             sha: sha, branch: CloudData.branch)
        request.httpBody = try JSONEncoder().encode(body)
        let (data, code) = try await send(request)
        switch code {
        case 200, 201:
            guard let reply = try? JSONDecoder().decode(WriteReply.self, from: data) else { throw CloudError.invalidData }
            return reply.content.sha
        case 409:
            throw CloudError.conflict
        case 422 where sha != nil:
            // GitHub responde 422 cuando el sha ya no es el del archivo: otro publicó antes
            throw CloudError.conflict
        case 404:
            throw CloudError.repoMissing
        default:
            throw Self.error(for: code)
        }
    }

    /// Comprueba el token: que sea válido y que pueda escribir en el repositorio de datos
    func checkAccess(token: String) async throws {
        var request = Self.request(Self.repoURL, token: token)
        request.httpMethod = "GET"
        let (data, code) = try await send(request)
        guard code == 200 else { throw code == 404 ? CloudError.repoMissing : Self.error(for: code) }
        let repo = try? JSONDecoder().decode(RepoInfo.self, from: data)
        guard repo?.permissions?.push == true else { throw CloudError.noPermission }
    }

    // MARK: Detalles

    private static let repoURL = URL(string: "https://api.github.com/repos/\(CloudData.owner)/\(CloudData.repo)")!

    private func readPublic() async throws -> Snapshot? {
        let request = URLRequest(url: CloudData.rawURL, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 15)
        let (data, code) = try await send(request)
        switch code {
        case 200:
            guard let content = try? RemoteContent.decoder.decode(RemoteContent.self, from: data) else { throw CloudError.invalidData }
            return Snapshot(content: content, sha: "")
        case 404: return nil
        default: throw CloudError.server(code)
        }
    }

    private func repoExists(token: String?) async throws -> Bool {
        var request = Self.request(Self.repoURL, token: token)
        request.httpMethod = "GET"
        return try await send(request).1 == 200
    }

    private static func request(_ url: URL, token: String?) -> URLRequest {
        var r = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 15)
        r.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        r.setValue("2022-11-28", forHTTPHeaderField: "X-GitHub-Api-Version")
        r.setValue("BravDev-iOS", forHTTPHeaderField: "User-Agent")
        if let token, !token.isEmpty { r.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        return r
    }

    private func send(_ request: URLRequest) async throws -> (Data, Int) {
        do {
            let (data, response) = try await URLSession.shared.data(for: request)
            return (data, (response as? HTTPURLResponse)?.statusCode ?? 0)
        } catch {
            throw CloudError.offline
        }
    }

    private static func error(for code: Int) -> CloudError {
        switch code {
        case 401: .unauthorized
        case 403: .noPermission
        default: .server(code)
        }
    }

    private struct ContentFile: Decodable { let sha: String; let content: String }
    private struct WriteBody: Encodable { let message: String; let content: String; let sha: String?; let branch: String }
    private struct WriteReply: Decodable { struct File: Decodable { let sha: String }; let content: File }
    private struct RepoInfo: Decodable { struct Permissions: Decodable { let push: Bool }; let permissions: Permissions? }
}
