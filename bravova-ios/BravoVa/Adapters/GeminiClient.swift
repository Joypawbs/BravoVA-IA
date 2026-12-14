import Foundation

/// Adaptador de AssistantPort: Gemini con cambio de modelo si uno falla antes de responder.
struct GeminiAssistant: AssistantPort {
    var isAvailable: Bool { GeminiClient.isAvailable }

    func stream(instruction: String, schema: String, history: [AssistantTurn],
                prompt: String, imageJpeg: Data?) -> AsyncThrowingStream<String, Error> {
        var config = GeminiClient.Config(systemInstruction: instruction)
        config.jsonSchema = schema
        return AsyncThrowingStream { continuation in
            let task = Task {
                var lastError: Error = GeminiClient.Failure.empty
                for (attempt, model) in GeminiClient.attempts.enumerated() {
                    var started = false
                    do {
                        // Un 503/429 suele ser un pico de segundos: pequeña espera antes del último intento
                        if attempt == GeminiClient.attempts.count - 1 { try await Task.sleep(nanoseconds: 1_200_000_000) }
                        let client = GeminiClient(model: model, config: config)
                        for try await chunk in client.stream(history: history, prompt: prompt, imageJpeg: imageJpeg) {
                            started = true
                            continuation.yield(chunk)
                        }
                        // 200 sin texto (filtro de seguridad, corte del modelo): probar el siguiente
                        guard started else { throw GeminiClient.Failure.empty }
                        continuation.finish()
                        return
                    } catch {
                        lastError = error
                        // Ya se mostró texto (no se repite con otro modelo), se canceló o la clave no sirve
                        let permanent = (error as? GeminiClient.Failure)?.isPermanent ?? false
                        if started || permanent || Task.isCancelled { break }
                    }
                }
                continuation.finish(throwing: lastError)
            }
            continuation.onTermination = { _ in task.cancel() }
        }
    }
}

/// Cliente REST de la API de Gemini (generativelanguage.googleapis.com), sin Firebase.
/// La clave llega al compilar (ver AppConfig.geminiKey); sin clave, `isAvailable` es false y
/// Bravo IA responde con su motor local diciendo que no hay IA.
struct GeminiClient {
    struct Config {
        var systemInstruction: String?
        var jsonOutput = true
        /// nil = valor por defecto del modelo (Gemini 3 recomienda no bajar de 1.0: puede entrar en bucle)
        var temperature: Double?
        /// Tope de salida: evita que listas o recetas largas se corten a mitad de JSON
        var maxOutputTokens = 2048
        /// Esquema JSON como TEXTO: se envía tal cual para que Gemini respete el orden de las claves
        /// ("respuesta" primero = se ve en vivo). Si el modelo lo rechaza con 400, se repite sin él.
        var jsonSchema: String?
    }

    typealias Turn = AssistantTurn

    enum Failure: LocalizedError {
        case noKey
        case http(Int, String)
        case empty
        var errorDescription: String? {
            switch self {
            case .noKey: return "Bravo IA no tiene clave de Gemini en esta compilación."
            case .http(let code, _) where code == 429: return "Bravo IA alcanzó el límite de consultas. Prueba en un minuto."
            case .http(let code, _) where code == 503: return "Gemini está saturado en este momento. Prueba de nuevo en unos segundos."
            case .http(let code, let body) where code == 403: return "La clave de Gemini no tiene permiso (403). \(Self.googleMessage(body))"
            case .http(let code, let body): return "Gemini respondió \(code): \(body.prefix(160))"
            case .empty: return "Gemini no devolvió texto."
            }
        }

        /// Sin clave o clave sin permiso: probar otro modelo no sirve
        var isPermanent: Bool {
            switch self {
            case .noKey: return true
            case .http(let code, _): return code == 401 || code == 403
            case .empty: return false
            }
        }

        /// El "message" del error de Google (no contiene la clave).
        static func googleMessage(_ body: String) -> String {
            guard let data = body.data(using: .utf8),
                  let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                  let err = root["error"] as? [String: Any],
                  let msg = err["message"] as? String else { return "" }
            return String(msg.prefix(160))
        }
    }

    /// Nivel gratuito de AI Studio: el principal y el de respaldo tienen cupos separados.
    /// Medido en el banco de pruebas: ~1 s de respuesta; los 3.x "flash" sin "lite" tardan ~50 s.
    static let primaryModel = "gemini-3.5-flash-lite"
    static let fallbackModel = "gemini-3.1-flash-lite"
    /// Orden de intentos: principal, respaldo y otra vez el principal (los 503 suelen ser picos breves)
    static let attempts = [primaryModel, fallbackModel, primaryModel]

    let model: String
    var config: Config
    var apiKey: String = AppConfig.geminiKey

    static var isAvailable: Bool { !AppConfig.geminiKey.isEmpty }

    /// Sin bytes en 10 s se da por caído y se pasa al siguiente modelo (antes: 45 s por modelo)
    private static let session: URLSession = {
        let c = URLSessionConfiguration.default
        c.timeoutIntervalForRequest = 10
        c.timeoutIntervalForResource = 30
        c.httpMaximumConnectionsPerHost = 2
        return URLSession(configuration: c)
    }()

    /// Abre la conexión TLS por adelantado para que la primera pregunta no la pague.
    static func warmUp() {
        guard isAvailable, let url = URL(string: "https://generativelanguage.googleapis.com/v1beta/models/\(primaryModel)") else { return }
        var r = URLRequest(url: url)
        r.setValue(AppConfig.geminiKey, forHTTPHeaderField: "x-goog-api-key")
        session.dataTask(with: r).resume()
    }

    /// Respuesta por fragmentos (SSE). Cada elemento es texto nuevo para añadir.
    func stream(history: [Turn] = [], prompt: String, imageJpeg: Data? = nil) -> AsyncThrowingStream<String, Error> {
        AsyncThrowingStream { continuation in
            let task = Task {
                do {
                    do {
                        try await streamOnce(history: history, prompt: prompt, image: imageJpeg, schema: true, into: continuation)
                    } catch Failure.http(400, _) where config.jsonSchema != nil {
                        // El 400 llega antes del primer fragmento: reintentar no duplica texto
                        try await streamOnce(history: history, prompt: prompt, image: imageJpeg, schema: false, into: continuation)
                    }
                    continuation.finish()
                } catch {
                    continuation.finish(throwing: error)
                }
            }
            continuation.onTermination = { _ in task.cancel() }
        }
    }

    private func streamOnce(history: [Turn], prompt: String, image: Data?, schema: Bool,
                            into continuation: AsyncThrowingStream<String, Error>.Continuation) async throws {
        guard !apiKey.isEmpty else { throw Failure.noKey }
        var request = URLRequest(url: URL(string:
            "https://generativelanguage.googleapis.com/v1beta/models/\(model):streamGenerateContent?alt=sse")!)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue(apiKey, forHTTPHeaderField: "x-goog-api-key")
        request.httpBody = try body(history: history, prompt: prompt, image: image, schema: schema)

        let (bytes, response) = try await Self.session.bytes(for: request)
        let code = (response as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(code) else {
            var raw = ""
            for try await line in bytes.lines { raw += line; if raw.count > 2000 { break } }
            throw Failure.http(code, String(raw.prefix(2000)))
        }
        for try await line in bytes.lines {
            guard line.hasPrefix("data:") else { continue }
            let json = line.dropFirst(5).trimmingCharacters(in: .whitespaces)
            if let text = Self.text(of: json), !text.isEmpty { continuation.yield(text) }
        }
    }

    private static let schemaMarker = "__BRAVIA_SCHEMA__"

    private func body(history: [Turn], prompt: String, image: Data?, schema: Bool) throws -> Data {
        var parts: [[String: Any]] = []
        if let image { parts.append(["inlineData": ["mimeType": "image/jpeg", "data": image.base64EncodedString()]]) }
        if !prompt.isEmpty { parts.append(["text": prompt]) }
        var contents: [[String: Any]] = history.map {
            ["role": $0.fromUser ? "user" : "model", "parts": [["text": $0.text]]]
        }
        contents.append(["role": "user", "parts": parts])

        var generation: [String: Any] = ["maxOutputTokens": config.maxOutputTokens]
        if let t = config.temperature { generation["temperature"] = t }
        if config.jsonOutput { generation["responseMimeType"] = "application/json" }
        let schemaText = schema ? config.jsonSchema : nil
        if schemaText != nil { generation["responseJsonSchema"] = Self.schemaMarker }

        var root: [String: Any] = ["contents": contents, "generationConfig": generation]
        if let sys = config.systemInstruction { root["systemInstruction"] = ["parts": [["text": sys]]] }
        let data = try JSONSerialization.data(withJSONObject: root)
        guard let schemaText, var json = String(data: data, encoding: .utf8) else { return data }
        // Un diccionario pierde el orden de las claves: el esquema se pega como texto literal en su clave exacta
        let target = "\"responseJsonSchema\":\"\(Self.schemaMarker)\""
        if json.contains(target) {
            json = json.replacingOccurrences(of: target, with: "\"responseJsonSchema\":\(schemaText)")
        } else {
            json = json.replacingOccurrences(of: "\"\(Self.schemaMarker)\"", with: schemaText)
        }
        return Data(json.utf8)
    }

    /// Junta el texto de todas las partes del primer candidato (sin los "pensamientos").
    private static func text(of json: String) -> String? {
        guard let data = json.data(using: .utf8),
              let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let candidate = (root["candidates"] as? [[String: Any]])?.first,
              let parts = (candidate["content"] as? [String: Any])?["parts"] as? [[String: Any]]
        else { return nil }
        return parts.filter { ($0["thought"] as? Bool) != true }.compactMap { $0["text"] as? String }.joined()
    }
}
