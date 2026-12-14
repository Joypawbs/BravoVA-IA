import Foundation
import Observation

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
    private(set) var store = StoreMode.bravo
    private var conversationID = UUID()
    private var task: Task<Void, Never>?
    private var pendingImages: [UUID: Data] = [:]
    private let assistant: AssistantPort

    init(assistant: AssistantPort = Ports.assistant) { self.assistant = assistant }

    // MARK: Historial

    func newConversation() {
        detach()
        messages = []
        pendingImages.removeAll()
        conversationID = UUID()
    }

    func open(_ c: Conversation) {
        detach()
        store = StoreMode.named(c.store)
        messages = c.messages.map { var m = $0; m.isStreaming = false; return m }
        pendingImages.removeAll()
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

    /// Vuelve a pedir la respuesta a la pregunta anterior a ese mensaje (incluyendo su foto si aún está en memoria).
    func retry(_ id: UUID, store: StoreMode) {
        guard !isBusy, let i = messages.firstIndex(where: { $0.id == id }), i > 0,
              messages[i - 1].fromUser else { return }
        let prev = messages[i - 1]
        let image = pendingImages.removeValue(forKey: prev.id)
        messages.removeSubrange((i - 1)...i)
        self.store = store
        sendResolved(prev.text, store: store, image: image)
    }

    func send(_ raw: String, store: StoreMode, imageJpeg: Data? = nil) {
        let query = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty || imageJpeg != nil, !isBusy else { return }
        let query2 = query.isEmpty ? "¿Qué ves en esta foto y qué me recomiendas del catálogo?" : query
        self.store = store
        if ArmaMiCompra.isCartRequest(query2, hasImage: imageJpeg != nil) {
            return sendCart(query2, store: store, image: imageJpeg)
        }
        sendResolved(query2, store: store, image: imageJpeg)
    }

    // MARK: Arma mi compra

    /// Frase o foto de una lista → carrito completo dentro del presupuesto (ver ArmaMiCompra.swift).
    private func sendCart(_ query: String, store: StoreMode, image: Data?) {
        var userMsg = ChatMessage(fromUser: true, text: query)
        userMsg.hadImage = image != nil
        messages.append(userMsg)
        messages.append(ChatMessage(fromUser: false, text: "", isStreaming: true))
        let index = messages.count - 1
        isBusy = true
        let owner = conversationID
        task = Task { [weak self] in
            guard let self else { return }
            defer {
                if self.conversationID == owner {
                    self.isBusy = false
                    if self.messages.indices.contains(index) { self.messages[index].isStreaming = false }
                    self.saveConversation()
                }
            }
            await self.answerCart(query, store: store, image: image, at: index)
        }
    }

    private func answerCart(_ query: String, store: StoreMode, image: Data?, at index: Int) async {
        let products = Catalog.shared.products(for: store)
        let lookup: (String) -> Product? = { Catalog.shared.product(sku: $0) }
        let budget = BravIaEngine.budgetFromQuery(query), people = BravIaEngine.peopleFromQuery(query)
        let typed = ArmaMiCompra.lines(fromText: query)
        func local(_ reason: String, lines: [ListLine]) {
            let plan = CartPlan(lines: lines, budget: budget, people: people)
            apply(ArmaMiCompra.localReply(plan: plan, storeProducts: products, lookup: lookup,
                                          storePrefix: store.skuPrefix, hasImage: image != nil && lines.isEmpty),
                  at: index, source: .local, notice: "Respuesta sin IA: \(reason)")
        }
        guard assistant.isAvailable else { return local("esta versión no tiene acceso al asistente.", lines: typed) }

        var raw = ""
        var lines = typed
        do {
            // 1. Con foto: Gemini solo transcribe la lista
            if let image {
                if messages.indices.contains(index) { messages[index].text = "Leyendo tu lista…" }
                var read = ""
                for try await chunk in assistant.stream(instruction: ArmaMiCompra.transcribeInstruction,
                                                        schema: ArmaMiCompra.transcribeSchema, history: [],
                                                        prompt: ArmaMiCompra.transcribePrompt, imageJpeg: image) {
                    try Task.checkCancellation()
                    read += chunk
                }
                lines = ArmaMiCompra.parseTranscription(read)
                guard !lines.isEmpty else {
                    return apply(GroundedReply(text: "No pude leer una lista de compras en la foto. Prueba con más luz y la lista completa en la imagen, o escríbela aquí.",
                                               items: [], recipe: nil, suggestion: nil, total: 0, budgetExceededBy: nil),
                                 at: index, source: .gemini, notice: nil)
                }
                if messages.indices.contains(index) {
                    messages[index].text = "Leí \(lines.count) artículos. Armando tu compra…"
                }
            }
            // 2. Candidatos por línea y elección de SKUs (sin foto: ya es texto)
            let fromList = !lines.isEmpty
            let searchLines = fromList ? lines : ArmaMiCompra.staples(for: store.skuPrefix, query: query)
            let plan = CartPlan(lines: lines, budget: budget, people: people)
            let candidates = ArmaMiCompra.candidates(lines: searchLines, query: query, storeProducts: products)
            let instruction = BravIaRequest(query: query, store: store, image: nil, history: []).instruction
            let prompt = ArmaMiCompra.prompt(plan: plan, query: query, candidates: candidates, fromList: fromList)
            for try await chunk in assistant.stream(instruction: instruction, schema: ArmaMiCompra.responseSchema,
                                                    history: [], prompt: prompt, imageJpeg: nil) {
                try Task.checkCancellation()
                raw += chunk
                showLive(raw, at: index)
            }
            guard let parsed = ArmaMiCompra.parseReply(raw), !parsed.products.isEmpty || !parsed.notFound.isEmpty else {
                return local(GeminiClient.Failure.empty.localizedDescription, lines: lines)
            }
            // 3. La app ancla, suma y ajusta al presupuesto
            apply(ArmaMiCompra.ground(parsed, plan: plan, lookup: lookup, storePrefix: store.skuPrefix),
                  at: index, source: .gemini, notice: nil)
        } catch is CancellationError {
            return
        } catch {
            // Si la lista ya se leyó, el buscador arma la compra con ella
            local((error as? LocalizedError)?.errorDescription ?? "sin conexión con el asistente", lines: lines)
        }
    }

    private func sendResolved(_ query: String, store: StoreMode, image: Data?) {
        let priorMessages = messages
        let history = BravIaEngine.historyTurns(priorMessages)
        var userMsg = ChatMessage(fromUser: true, text: query)
        userMsg.hadImage = image != nil
        if let image {
            pendingImages[userMsg.id] = image
            if pendingImages.count > 6 {
                let keep = Set(priorMessages.suffix(12).map(\.id) + [userMsg.id])
                pendingImages = pendingImages.filter { keep.contains($0.key) }
            }
        }
        messages.append(userMsg)
        messages.append(ChatMessage(fromUser: false, text: "", isStreaming: true))
        let index = messages.count - 1
        isBusy = true

        let request = BravIaRequest(query: query, store: store, image: image, history: history, previousMessages: priorMessages)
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

    private func streamOnce(_ r: BravIaRequest, at index: Int) async throws -> String {
        var raw = ""
        for try await chunk in assistant.stream(instruction: r.instruction, schema: BravIaEngine.responseSchema,
                                                history: r.history, prompt: r.prompt, imageJpeg: r.image) {
            try Task.checkCancellation()
            raw += chunk
            showLive(raw, at: index)
        }
        return raw
    }

    /// Pide la respuesta al asistente (puerto) y la ancla al catálogo; si no hay IA, responde el motor local.
    private func answer(_ r: BravIaRequest, at index: Int) async {
        guard assistant.isAvailable else {
            return applyLocal(r, at: index, reason: "esta versión no tiene acceso al asistente.")
        }
        var raw = ""
        do {
            raw = try await streamOnce(r, at: index)
            if let parsed = BravIaEngine.parseReply(raw), !parsed.answer.isBlank || !parsed.products.isEmpty || parsed.recipeId != nil {
                return apply(r.ground(parsed), at: index, source: .gemini, notice: nil)
            }
            // Si el JSON vino cortado o sin cerrar, reintentamos una vez antes de usar texto parcial o respuesta local
            if BravIaEngine.looksLikeJson(raw) {
                if messages.indices.contains(index) { messages[index].text = "" }
                let retried = try await streamOnce(r, at: index)
                if let parsed = BravIaEngine.parseReply(retried), !parsed.answer.isBlank || !parsed.products.isEmpty || parsed.recipeId != nil {
                    return apply(r.ground(parsed), at: index, source: .gemini, notice: nil)
                }
                let bestPartial = [retried, raw].compactMap { BravIaEngine.streamingAnswer($0) }.max(by: { $0.count < $1.count })
                if let bestPartial, !bestPartial.isBlank {
                    let partial = RawAiReply(answer: bestPartial, products: [], recipeId: r.recipe?.id, question: nil, suggestion: nil)
                    return apply(r.ground(partial), at: index, source: .partial,
                                 notice: "La respuesta quedó incompleta. Toca Reintentar si falta algo.")
                }
                return applyLocal(r, at: index, reason: GeminiClient.Failure.empty.localizedDescription)
            }
            let parsed = BravIaEngine.fromPlainText(raw)
            guard !parsed.answer.isBlank || !parsed.products.isEmpty else {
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
        let reply = RawAiReply(answer: partial, products: [], recipeId: r.recipe?.id, question: nil, suggestion: nil)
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
