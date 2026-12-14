import Foundation
import FirebaseCore
import FirebaseAppCheck

/// Adaptador de AssistantPort: Bravo IA pasa por nuestro servidor (servidor/ en el repo), que guarda
/// la clave de Gemini, elige el modelo (con respaldo si uno falla) y puede cambiar las reglas sin
/// publicar la app. La app ya no lleva ninguna clave dentro.
struct BraviaServerAssistant: AssistantPort {
    var isAvailable: Bool { BraviaServer.isAvailable }

    func stream(instruction: String, schema: String, history: [AssistantTurn],
                prompt: String, imageJpeg: Data?) -> AsyncThrowingStream<String, Error> {
        BraviaServer.stream(instruction: instruction, schema: schema, history: history, prompt: prompt, imageJpeg: imageJpeg)
    }
}

enum BraviaServer {
    enum Failure: LocalizedError {
        /// El servidor ya manda el mensaje en español, listo para el cliente
        case server(Int, String)
        case empty

        var errorDescription: String? {
            switch self {
            case .server(_, let message) where !message.isEmpty: return message
            case .server(let code, _): return "Bravo IA respondió \(code)."
            case .empty: return "Gemini no devolvió texto."
            }
        }
    }

    static var url: URL? { URL(string: AppConfig.braviaServer) }
    static var isAvailable: Bool { url != nil }

    /// El servidor prueba hasta 3 modelos (10 s sin bytes cada uno) antes de rendirse
    private static let session: URLSession = {
        let c = URLSessionConfiguration.default
        c.timeoutIntervalForRequest = 40
        c.timeoutIntervalForResource = 90
        c.httpMaximumConnectionsPerHost = 2
        return URLSession(configuration: c)
    }()

    /// Abre la conexión TLS, despierta el servidor y deja listo el token de App Check
    /// para que la primera pregunta no pague nada de eso.
    static func warmUp() {
        guard let url else { return }
        session.dataTask(with: URLRequest(url: url)).resume()
        Task.detached(priority: .utility) { _ = await AppCheckSetup.token() }
    }

    static func stream(instruction: String, schema: String, history: [AssistantTurn],
                       prompt: String, imageJpeg: Data?) -> AsyncThrowingStream<String, Error> {
        AsyncThrowingStream { continuation in
            let task = Task {
                do {
                    let body = try requestBody(instruction: instruction, schema: schema, history: history,
                                               prompt: prompt, image: imageJpeg)
                    do {
                        try await streamOnce(body: body, forceToken: false, into: continuation)
                    } catch Failure.server(401, _) {
                        // Token de App Check vencido o revocado: uno nuevo y otra vez (antes del primer texto)
                        try await streamOnce(body: body, forceToken: true, into: continuation)
                    }
                    continuation.finish()
                } catch {
                    continuation.finish(throwing: error)
                }
            }
            continuation.onTermination = { _ in task.cancel() }
        }
    }

    private static func streamOnce(body: Data, forceToken: Bool,
                                   into continuation: AsyncThrowingStream<String, Error>.Continuation) async throws {
        guard let url else { throw Failure.server(0, "Bravo IA no está configurada en esta versión.") }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("ios", forHTTPHeaderField: "X-Bravia-Plataforma")
        // Sin token (simulador, instalación que Apple no puede atestiguar) la consulta va igual:
        // el servidor decide si la atiende (Remote Config "bravia_appcheck")
        if let token = await AppCheckSetup.token(forcingRefresh: forceToken) {
            request.setValue(token, forHTTPHeaderField: "X-Firebase-AppCheck")
        }
        request.httpBody = body

        let (bytes, response) = try await session.bytes(for: request)
        let code = (response as? HTTPURLResponse)?.statusCode ?? 0
        guard code == 200 else {
            var raw = ""
            for try await line in bytes.lines { raw += line; if raw.count > 2000 { break } }
            throw Failure.server(code, errorMessage(raw))
        }
        var started = false
        for try await line in bytes.lines {
            guard line.hasPrefix("data:"),
                  let data = line.dropFirst(5).trimmingCharacters(in: .whitespaces).data(using: .utf8),
                  let event = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { continue }
            if let text = event["text"] as? String, !text.isEmpty {
                started = true
                continuation.yield(text)
            } else if let err = event["error"] as? [String: Any] {
                throw Failure.server(err["code"] as? Int ?? 502, err["message"] as? String ?? "")
            }
        }
        guard started else { throw Failure.empty }
    }

    /// Las reglas van aparte del catálogo para que el servidor pueda cambiarlas (Remote Config).
    static func requestBody(instruction: String, schema: String, history: [AssistantTurn],
                            prompt: String, image: Data?) throws -> Data {
        let rules = BravIaEngine.rules
        let split = instruction.hasPrefix(rules)
        var root: [String: Any] = [
            "rules": split ? rules : "",
            "context": split ? String(instruction.dropFirst(rules.count)) : instruction,
            "schema": schema,
            "history": history.map { ["user": $0.fromUser, "text": $0.text] as [String: Any] },
            "prompt": prompt,
        ]
        if let image { root["image"] = image.base64EncodedString() }
        return try JSONSerialization.data(withJSONObject: root)
    }

    private static func errorMessage(_ body: String) -> String {
        guard let data = body.data(using: .utf8),
              let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let err = root["error"] as? [String: Any],
              let msg = err["message"] as? String else { return "" }
        return String(msg.prefix(200))
    }
}

/// App Check: demuestra al servidor que la consulta sale de BravoVa en un iPhone real (App Attest).
/// En Debug (simulador, CI) usa el proveedor de depuración: el token se registra en la consola de
/// Firebase y el CI lo pasa con la variable FIRAAppCheckDebugToken.
enum AppCheckSetup {
    /// Se llama justo antes de FirebaseApp.configure()
    static func install() {
        #if DEBUG
        AppCheck.setAppCheckProviderFactory(AppCheckDebugProviderFactory())
        #else
        AppCheck.setAppCheckProviderFactory(AttestFactory())
        #endif
    }

    /// nil si no hay Firebase o el dispositivo no se pudo atestiguar (la consulta sigue sin token)
    static func token(forcingRefresh: Bool = false) async -> String? {
        guard FirebaseSetup.configured else { return nil }
        return try? await AppCheck.appCheck().token(forcingRefresh: forcingRefresh).token
    }

    private final class AttestFactory: NSObject, AppCheckProviderFactory {
        func createProvider(with app: FirebaseApp) -> AppCheckProvider? {
            AppAttestProvider(app: app)
        }
    }
}

/// Firebase se configura una sola vez y solo si el plist viene en la app (Auth y App Check).
enum FirebaseSetup {
    static let configured: Bool = {
        guard Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") != nil else { return false }
        if FirebaseApp.app() == nil {
            AppCheckSetup.install()
            FirebaseApp.configure()
        }
        return true
    }()
}
