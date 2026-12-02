import Foundation
import Observation

/// De dónde salió una respuesta. Solo `.gemini` cuenta como "respondió la IA".
enum ReplySource: String, Codable {
    case gemini, local, partial
}

struct ChatMessage: Identifiable, Codable {
    var id = UUID()
    let fromUser: Bool
    var text: String
    var items: [GroundedItem] = []
    var recipe: Recipe?
    var total: Int = 0
    var budgetExceededBy: Int?
    var source: ReplySource?
    var notice: String?
    var isStreaming = false
    /// Valoración del usuario: 1 útil, -1 no útil
    var rating: Int?
    /// La consulta llevaba una foto adjunta
    var hadImage = false
}

/// Conversación guardada en el historial (en el teléfono).
struct Conversation: Identifiable, Codable {
    var id = UUID()
    var store: String
    var date = Date()
    var messages: [ChatMessage]
    var title: String { messages.first { $0.fromUser }?.text ?? "Conversación" }
}

@MainActor
@Observable
final class BravIaModel {
    var messages: [ChatMessage] = []
    var isBusy = false
    private(set) var history: [Conversation] = BravIaModel.loadHistory()
    private var conversationID = UUID()
    private var store = StoreMode.bravo
    private var task: Task<Void, Never>?
    private let assistant: AssistantPort

    init(assistant: AssistantPort = Ports.assistant) { self.assistant = assistant }

    // MARK: Historial

    func newConversation() {
        detach()
        messages = []
        conversationID = UUID()
    }

    func open(_ c: Conversation) {
        detach()
        messages = c.messages.map { var m = $0; m.isStreaming = false; return m }
        conversationID = c.id
    }

    func deleteConversation(_ id: UUID) {
        history.removeAll { $0.id == id }
        persistHistory()
        if id == conversationID { newConversation() }
    }

    private func saveConversation() {
        guard messages.contains(where: { !$0.fromUser && !$0.isStreaming }) else { return }
        let c = Conversation(id: conversationID, store: store.rawValue, messages: messages)
        history.removeAll { $0.id == conversationID }
        history.insert(c, at: 0)
        if history.count > 30 { history.removeLast(history.count - 30) }
        persistHistory()
    }

    private func persistHistory() { Ports.persistence.save(history, key: "conversaciones") }

    private static func loadHistory() -> [Conversation] {
        Ports.persistence.load([Conversation].self, key: "conversaciones") ?? []
    }

    // MARK: Acciones sobre una respuesta

    func rate(_ id: UUID, _ value: Int) {
        guard let i = messages.firstIndex(where: { $0.id == id }) else { return }
        messages[i].rating = messages[i].rating == value ? nil : value
        saveConversation()
    }

    /// Vuelve a pedir la respuesta a la pregunta anterior a ese mensaje.
    func retry(_ id: UUID, store: StoreMode) {
        guard !isBusy, let i = messages.firstIndex(where: { $0.id == id }), i > 0,
              messages[i - 1].fromUser else { return }
        let question = messages[i - 1].text
        messages.removeSubrange((i - 1)...i)
        send(question, store: store)
    }

    func send(_ raw: String, store: StoreMode, imageJpeg: Data? = nil) {
        let query = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty || imageJpeg != nil, !isBusy else { return }
        let query2 = query.isEmpty ? "¿Qué ves en esta foto y qué me recomiendas del catálogo?" : query
        self.store = store
        sendResolved(query2, store: store, image: imageJpeg)
    }

    private func sendResolved(_ query: String, store: StoreMode, image: Data?) {
        let history = BravIaEngine.historyTurns(messages)
        var userMsg = ChatMessage(fromUser: true, text: query)
        userMsg.hadImage = image != nil
        messages.append(userMsg)
        messages.append(ChatMessage(fromUser: false, text: "", isStreaming: true))
        let index = messages.count - 1
        isBusy = true

        let request = BravIaRequest(query: query, store: store, image: image, history: history)
        let owner = conversationID
        task = Task { [weak self] in
            guard let self else { return }
            defer {
                // Si mientras tanto se abrió otra conversación, esta respuesta ya no le toca
                if self.conversationID == owner {
                    self.isBusy = false
                    if self.messages.indices.contains(index) { self.messages[index].isStreaming = false }
                    self.saveConversation()
                }
            }
            await self.answer(request, at: index)
        }
    }

    /// Pide la respuesta al asistente (puerto) y la ancla al catálogo; si no hay IA, responde el motor local.
    private func answer(_ r: BravIaRequest, at index: Int) async {
        guard assistant.isAvailable else {
            return applyLocal(r, at: index, reason: "esta versión no tiene acceso al asistente.")
        }
        var raw = ""
        do {
            for try await chunk in assistant.stream(instruction: r.instruction, schema: BravIaEngine.responseSchema,
                                                    history: r.history, prompt: r.prompt, imageJpeg: r.image) {
                try Task.checkCancellation()
                raw += chunk
                showLive(raw, at: index)
            }
            let parsed = BravIaEngine.parseReply(raw) ?? BravIaEngine.fromPlainText(raw)
            guard !parsed.answer.isBlank || !parsed.products.isEmpty || parsed.recipeId != nil else {
                return applyLocal(r, at: index, reason: GeminiClient.Failure.empty.localizedDescription)
            }
            apply(r.ground(parsed), at: index, source: .gemini, notice: nil)
        } catch is CancellationError {
            return
        } catch {
            applyFailure(error, raw: raw, request: r, at: index)
        }
    }

    private func showLive(_ raw: String, at index: Int) {
        guard let live = BravIaEngine.streamingAnswer(raw), messages.indices.contains(index) else { return }
        messages[index].text = BravIaEngine.sanitize(live)
    }

    /// Si se cortó a mitad, se conserva lo que ya se leía (con aviso) en vez de cambiarlo por una respuesta genérica.
    private func applyFailure(_ error: Error, raw: String, request r: BravIaRequest, at index: Int) {
        let reason = (error as? LocalizedError)?.errorDescription ?? "sin conexión con el asistente"
        guard let partial = BravIaEngine.streamingAnswer(raw), !partial.isBlank else {
            return applyLocal(r, at: index, reason: reason)
        }
        let reply = RawAiReply(answer: partial, products: [], recipeId: nil, question: nil, suggestion: nil)
        apply(r.ground(reply), at: index, source: .partial, notice: "Respuesta incompleta: \(reason)")
    }

    private func applyLocal(_ r: BravIaRequest, at index: Int, reason: String) {
        apply(r.localReply(), at: index, source: .local, notice: "Respuesta sin IA: \(reason)")
    }

    func stop() { task?.cancel() }

    /// Corta la respuesta en curso y deja escribir de inmediato en la conversación nueva
    private func detach() {
        stop()
        task = nil
        isBusy = false
    }

    private func apply(_ reply: GroundedReply, at i: Int, source: ReplySource, notice: String?) {
        guard !Task.isCancelled, messages.indices.contains(i) else { return }
        messages[i].text = reply.text
        messages[i].items = reply.items
        messages[i].recipe = reply.recipe
        messages[i].total = reply.total
        messages[i].budgetExceededBy = reply.budgetExceededBy
        messages[i].source = source
        messages[i].notice = notice
        // Para la prueba del CI (sin datos personales ni la clave)
        print("BRAVIA_FUENTE=\(source.rawValue)" + (notice.map { " (\($0))" } ?? ""))
    }
}
