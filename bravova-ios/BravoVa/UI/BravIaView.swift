import SwiftUI
import PhotosUI

struct BravIaView: View {
    @Environment(AppState.self) private var app
    @State private var model = BravIaModel()
    @State private var draft = ""
    @FocusState private var focused: Bool
    @State private var showHistory = false
    @State private var showBudget = false
    @State private var photoItem: PhotosPickerItem?
    @State private var photo: Data?
    @State private var dictation = Dictation()


    var body: some View {
        NavigationStack {
            ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 14) {
                        if model.messages.isEmpty { intro }
                        ForEach(model.messages) { msg in
                            MessageView(message: msg, model: model).id(msg.id)
                        }
                    }
                    .padding(16)
                }
                .scrollDismissesKeyboard(.interactively)
                .onChange(of: model.messages.last?.text) {
                    if let id = model.messages.last?.id { Motion.run { proxy.scrollTo(id, anchor: .bottom) } }
                }
                // Bravo IA terminó de escribir: un toque leve avisa sin mirar la pantalla
                .onChange(of: model.isBusy) { _, busy in if !busy { Haptics.shared.play(.replyDone) } }
            }
            .safeAreaInset(edge: .bottom) { composer }
            .navigationTitle("Bravo IA")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                StoreLogoToolbarItem()
                ToolbarItemGroup(placement: .topBarTrailing) {
                    Button { showBudget = true } label: { Image(systemName: "cart.badge.plus") }
                        .accessibilityLabel("Arma mi compra")
                    Menu {
                        Button { model.newConversation() } label: { Label("Nueva conversación", systemImage: "square.and.pencil") }
                            .disabled(model.messages.isEmpty)
                        Button { showHistory = true } label: { Label("Historial", systemImage: "clock") }
                    } label: { Image(systemName: "ellipsis") }
                    .accessibilityLabel("Más opciones")
                }
            }
            .sheet(isPresented: $showHistory) { HistorySheet(model: model) }
            .sheet(isPresented: $showBudget) {
                CartBuilderSheet { text, image in sendCart(text, image: image) }
                    .presentationDetents([.medium, .large])
            }
            .onChange(of: photoItem) { _, item in
                Task {
                    guard let data = try? await item?.loadTransferable(type: Data.self),
                          let img = UIImage(data: data) else { return }
                    photo = img.downscaledJpeg(maxSide: 1280)
                }
            }
            .onChange(of: dictation.text) { _, t in if dictation.isRecording || !t.isEmpty { draft = t } }
            // Otra tienda, otro catálogo: la conversación anterior queda en el historial
            .onChange(of: app.store) { if app.store != model.store && !model.messages.isEmpty { model.newConversation() } }
            .onChange(of: app.braviaPrompt, initial: true) { _, q in
                // Enlace bravova://bravia?q=…
                guard let q else { return }
                app.braviaPrompt = nil
                send(q)
            }
            .task {
                // Conexión lista antes de la primera pregunta
                GeminiClient.warmUp()
                // Prueba del CI: "-braviaQuery <texto>" envía una consulta al abrir
                if model.messages.isEmpty, let q = UserDefaults.standard.string(forKey: "braviaQuery"), !q.isBlank {
                    send(q)
                }
            }
        }
    }

    /// Ideas para empezar, por tienda (todas probadas en el banco de pruebas de Bravo IA)
    private struct Starter: Hashable {
        let icon: String
        let text: String
    }

    private static let starters: [StoreMode: [Starter]] = [
        .bravo: [Starter(icon: "fork.knife", text: "¿Cómo hago un sancocho?"),
                 Starter(icon: "cart", text: "Desayuno para 4 personas con 1,500 pesos"),
                 Starter(icon: "cart.badge.plus", text: "Arma mi compra: arroz, aceite, 2 lb de pollo, café y papel de baño"),
                 Starter(icon: "leaf", text: "Algo para la gripe"),
                 Starter(icon: "popcorn", text: "Picaderas para ver el juego"),
                 Starter(icon: "clock", text: "¿Qué horario tienen?")],
        .arca: [Starter(icon: "pawprint", text: "Mi perrito tiene pulgas"),
                Starter(icon: "cat", text: "¿Qué comida le doy a un gato de 2 meses?"),
                Starter(icon: "tennisball", text: "Juguete para un perro que lo destruye todo"),
                Starter(icon: "clock", text: "¿Qué horario tienen?")],
    ]

    private var intro: some View {
        VStack(alignment: .leading, spacing: 14) {
            Image(systemName: "sparkles")
                .font(.system(size: 34, weight: .semibold))
                .foregroundStyle(app.store.accent.gradient)
                .accessibilityHidden(true)
            Text("Pregúntame por recetas, productos o tu presupuesto, o dame tu lista y te armo la compra.")
                .font(.title3.weight(.semibold))
            Text("Entiendo cómo hablas y sigo la conversación. Los precios y totales salen siempre del catálogo de \(app.store.title).")
                .font(.subheadline)
                .foregroundStyle(.secondary)
            ForEach(Self.starters[app.store] ?? [], id: \.self) { s in
                Button { send(s.text) } label: {
                    Label(s.text, systemImage: s.icon)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                .buttonStyle(.glass)
                .accessibilityHint("Envía esta pregunta a Bravo IA")
            }
        }
    }

    private var composer: some View {
        VStack(alignment: .leading, spacing: 8) {
            if let photo, let img = UIImage(data: photo) {
                HStack(spacing: 8) {
                    Image(uiImage: img).resizable().scaledToFill()
                        .frame(width: 48, height: 48).clipShape(.rect(cornerRadius: 10))
                    Text("Foto adjunta").font(.footnote).foregroundStyle(.secondary)
                    Button { self.photo = nil; photoItem = nil } label: { Image(systemName: "xmark.circle.fill") }
                        .foregroundStyle(.secondary)
                        .accessibilityLabel("Quitar foto")
                }
                .padding(.horizontal, 4)
            }
            HStack(spacing: 8) {
                PhotosPicker(selection: $photoItem, matching: .images) {
                    Image(systemName: "photo").font(.headline).frame(width: 30, height: 30)
                }
                .buttonStyle(.glass)
                .buttonBorderShape(.circle)
                .accessibilityLabel("Adjuntar foto (por ejemplo una factura)")
                HStack(spacing: 4) {
                    TextField(dictation.isRecording ? "Te escucho…" : "Escribe a Bravo IA", text: $draft, axis: .vertical)
                        .lineLimit(1...4)
                        .focused($focused)
                        .submitLabel(.send)
                        .onSubmit { send(draft) }
                        .accessibilityIdentifier("bravia_input")
                    Button { Task { await dictation.toggle() } } label: {
                        Image(systemName: dictation.isRecording ? "waveform" : "mic")
                            .symbolEffect(.variableColor.iterative, isActive: dictation.isRecording)
                            .foregroundStyle(dictation.isRecording ? app.store.accent : .secondary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(dictation.isRecording ? "Detener dictado" : "Dictar por voz")
                }
                .padding(.horizontal, 16).padding(.vertical, 12)
                .glassEffect(.regular.interactive(), in: .capsule)
                Button {
                    model.isBusy ? model.stop() : send(draft)
                } label: {
                    Image(systemName: model.isBusy ? "stop.fill" : "arrow.up")
                        .font(.headline)
                        .frame(width: 30, height: 30)
                }
                .buttonStyle(.glassProminent)
                .buttonBorderShape(.circle)
                .disabled(!model.isBusy && draft.isBlank && photo == nil)
                .accessibilityLabel(model.isBusy ? "Detener" : "Enviar")
                .accessibilityIdentifier("bravia_send")
            }
            if let err = dictation.error {
                Text(err).font(.caption).foregroundStyle(.orange).padding(.horizontal, 4)
            }
        }
        .padding(.horizontal, 16)
        .padding(.bottom, 8)
    }

    private func send(_ text: String) {
        // Mientras responde no se envía otra (y no se borra lo que el cliente está escribiendo)
        guard !model.isBusy else { return }
        if dictation.isRecording { dictation.stop() }
        // Un huevo de pascua no se le pregunta a la IA, como en la 3.1
        if photo == nil, Easter.shared.check(text) { draft = ""; return }
        model.send(text, store: app.store, imageJpeg: photo)
        draft = ""
        photo = nil
        photoItem = nil
    }

    /// Desde «Arma mi compra»: la foto es la del panel, no la que esté adjunta en el chat.
    private func sendCart(_ text: String, image: Data?) {
        guard !model.isBusy else { return }
        if dictation.isRecording { dictation.stop() }
        model.send(text, store: app.store, imageJpeg: image)
    }
}

/// «Arma mi compra»: una lista escrita, la foto de una lista o solo para qué es, con presupuesto opcional.
/// Arma la frase y Bravo IA la resuelve en el chat (ver ArmaMiCompra.swift). Reemplaza el panel de presupuesto de la 3.1.
private struct CartBuilderSheet: View {
    let send: (String, Data?) -> Void
    @Environment(\.dismiss) private var dismiss
    @Environment(AppState.self) private var app
    @State private var list = ""
    @State private var photoItem: PhotosPickerItem?
    @State private var photo: Data?
    @State private var useBudget = true
    @State private var budget = 2000.0
    @State private var people = 4
    @State private var kind = ""

    /// Para qué es la compra cuando no hay lista: (texto del menú, cómo se dice en la frase)
    private static let kinds: [StoreMode: [(label: String, phrase: String)]] = [
        .bravo: [("La compra de la semana", "la semana"), ("Un desayuno", "un desayuno"),
                 ("Una comida", "una comida"), ("Una fiesta", "una fiesta")],
        .arca: [("El mes de mi perro", "el mes de mi perro"), ("El mes de mi gato", "el mes de mi gato")],
    ]
    private var options: [(label: String, phrase: String)] { Self.kinds[app.store] ?? [] }
    /// En El Arca la compra es por mascota, no por personas
    private var asksPeople: Bool { app.store == .bravo }
    private var hasList: Bool { !list.isBlank || photo != nil }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Arroz, aceite, 2 lb de pollo, café…", text: $list, axis: .vertical)
                        .lineLimit(3...6)
                        .accessibilityIdentifier("armar_lista")
                    if let photo, let img = UIImage(data: photo) {
                        HStack(spacing: 12) {
                            Image(uiImage: img).resizable().scaledToFill()
                                .frame(width: 56, height: 56).clipShape(.rect(cornerRadius: 10))
                            Text("Foto de tu lista").font(.subheadline)
                            Spacer()
                            Button { self.photo = nil; photoItem = nil } label: { Image(systemName: "xmark.circle.fill") }
                                .foregroundStyle(.secondary)
                                .accessibilityLabel("Quitar foto")
                        }
                    } else {
                        PhotosPicker(selection: $photoItem, matching: .images) {
                            Label("Usar la foto de una lista", systemImage: "list.bullet.rectangle")
                        }
                    }
                } header: {
                    Text("Tu lista")
                } footer: {
                    Text("Escríbela, usa la foto de una lista a mano o déjala vacía y elige para qué es la compra.")
                }
                if !hasList {
                    Section {
                        Picker("Para", selection: $kind) {
                            ForEach(options, id: \.phrase) { Text($0.label).tag($0.phrase) }
                        }
                    }
                }
                Section {
                    Toggle("Con presupuesto", isOn: $useBudget)
                    if useBudget {
                        LabeledContent("Presupuesto", value: Money.rd(Int(budget)))
                        Slider(value: $budget, in: 500...15000, step: 250)
                    }
                    if asksPeople { Stepper("Personas: \(people)", value: $people, in: 1...12) }
                } footer: {
                    Text("Los precios y el total salen del catálogo de \(app.store.title). Si algo no cabe, Bravo IA te dice qué ajustó.")
                }
            }
            .navigationTitle("Arma mi compra")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(role: .close) { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Armar") {
                        send(query, photo)
                        dismiss()
                    }
                    .disabled(!hasList && kind.isEmpty)
                }
            }
            .onChange(of: photoItem) { _, item in
                Task {
                    guard let data = try? await item?.loadTransferable(type: Data.self),
                          let img = UIImage(data: data) else { return }
                    // Más grande que en el chat: la letra a mano necesita detalle
                    photo = img.downscaledJpeg(maxSide: 1600)
                }
            }
            .onAppear { if kind.isEmpty { kind = options.first?.phrase ?? "" } }
        }
    }

    /// "Arma mi compra para 4 personas con 2000 pesos: arroz, aceite". Personas y presupuesto van antes
    /// de los dos puntos para que la lista quede sola y el motor la lea línea por línea.
    private var query: String {
        var s = "Arma mi compra"
        if !hasList, !kind.isEmpty { s += " para \(kind)" }
        if asksPeople { s += " para \(people) personas" }
        if useBudget { s += " con \(Int(budget)) pesos" }
        if photo != nil { return s + " con la lista de la foto" }
        let typed = list.trimmingCharacters(in: .whitespacesAndNewlines)
        return typed.isEmpty ? s : s + ": " + typed
    }
}

/// Historial de conversaciones guardadas en el teléfono.
private struct HistorySheet: View {
    let model: BravIaModel
    @Environment(AppState.self) private var app
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Group {
                if model.history.isEmpty {
                    ContentUnavailableView("Sin conversaciones", systemImage: "clock",
                                           description: Text("Tus conversaciones con Bravo IA se guardan aquí."))
                } else {
                    List {
                        ForEach(model.history) { c in
                            Button {
                                let target = StoreMode.named(c.store)
                                model.open(c)
                                if app.store != target { app.store = target }
                                dismiss()
                            } label: {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(c.title).lineLimit(2).foregroundStyle(.primary)
                                    Text("\(StoreMode.named(c.store).profile.shortName) · \(c.date.formatted(.relative(presentation: .named)))")
                                        .font(.caption).foregroundStyle(.secondary)
                                }
                            }
                        }
                        .onDelete { idx in idx.map { model.history[$0].id }.forEach(model.deleteConversation) }
                    }
                }
            }
            .navigationTitle("Historial")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button(role: .close) { dismiss() } } }
        }
    }
}

extension UIImage {
    /// JPEG reducido para enviar a la IA (menos datos y más rápido).
    func downscaledJpeg(maxSide: CGFloat) -> Data? {
        let scale = min(1, maxSide / max(size.width, size.height))
        let target = CGSize(width: size.width * scale, height: size.height * scale)
        let img = UIGraphicsImageRenderer(size: target).image { _ in draw(in: CGRect(origin: .zero, size: target)) }
        return img.jpegData(compressionQuality: 0.8)
    }
}

/// "Escribiendo": tres estrellas simples que crecen y se encogen una tras otra.
/// Con "Reducir movimiento" se quedan quietas.
struct TypingStars: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        TimelineView(.animation(paused: reduceMotion)) { context in
            let t = context.date.timeIntervalSinceReferenceDate
            HStack(spacing: 6) {
                ForEach(0..<3, id: \.self) { i in
                    let phase = sin((t * 4) - Double(i) * 0.9)
                    Image(systemName: "sparkle")
                        .font(.system(size: 12, weight: .semibold))
                        .scaleEffect(reduceMotion ? 1 : 0.65 + 0.35 * (phase + 1) / 2)
                        .frame(width: 14, height: 14)
                }
            }
            .foregroundStyle(.secondary)
        }
        .padding(.vertical, 6)
        .accessibilityElement()
        .accessibilityLabel("Bravo IA está escribiendo")
    }
}

private struct MessageView: View {
    let message: ChatMessage
    let model: BravIaModel
    @Environment(AppState.self) private var app
    @State private var copied = false

    var body: some View {
        if message.fromUser {
            HStack {
                Spacer(minLength: 48)
                VStack(alignment: .trailing, spacing: 4) {
                    if message.hadImage {
                        Label("Foto adjunta", systemImage: "photo").font(.caption).foregroundStyle(.secondary)
                    }
                    Text(message.text)
                        .padding(.horizontal, 14).padding(.vertical, 10)
                        .background(app.store.accent, in: .rect(cornerRadius: 20))
                        .foregroundStyle(.white)
                }
            }
        } else {
            VStack(alignment: .leading, spacing: 10) {
                if message.text.isEmpty && message.isStreaming {
                    TypingStars()
                } else {
                    // Markdown de la respuesta (negritas), sin tratar el texto como clave de traducción
                    Text((try? AttributedString(markdown: message.text,
                                                options: .init(interpretedSyntax: .inlineOnlyPreservingWhitespace)))
                         ?? AttributedString(message.text))
                        .textSelection(.enabled)
                }
                if let notice = message.notice {
                    Label(notice, systemImage: "exclamationmark.triangle")
                        .font(.footnote)
                        .foregroundStyle(.orange)
                }
                if let recipe = message.recipe { RecipeCard(recipe: recipe) }
                if !message.items.isEmpty { ItemsCard(message: message) }
                if !message.isStreaming && !message.text.isEmpty { actions }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            // Señal positiva para la prueba: solo existe si la respuesta vino de Gemini
            .accessibilityElement(children: .contain)
            .accessibilityIdentifier(message.source.map { "bravia_source_\($0.rawValue)" } ?? "bravia_pending")
        }
    }

    /// Copiar, Reintentar y valorar (3.1)
    private var actions: some View {
        HStack(spacing: 18) {
            Button {
                UIPasteboard.general.string = message.text
                copied = true
                Task { try? await Task.sleep(for: .seconds(1.5)); copied = false }
            } label: { Image(systemName: copied ? "checkmark" : "doc.on.doc") }
                .accessibilityLabel(copied ? "Copiado" : "Copiar")
            Button { model.retry(message.id, store: app.store) } label: { Image(systemName: "arrow.clockwise") }
                .disabled(model.isBusy)
                .accessibilityLabel("Reintentar")
            Button { model.rate(message.id, 1) } label: {
                Image(systemName: message.rating == 1 ? "hand.thumbsup.fill" : "hand.thumbsup")
            }
            .accessibilityLabel("Respuesta útil")
            Button { model.rate(message.id, -1) } label: {
                Image(systemName: message.rating == -1 ? "hand.thumbsdown.fill" : "hand.thumbsdown")
            }
            .accessibilityLabel("Respuesta no útil")
        }
        .font(.subheadline)
        .foregroundStyle(.secondary)
        .buttonStyle(.plain)
        .haptic(.selection, trigger: message.rating)
    }
}

private struct RecipeCard: View {
    let recipe: Recipe

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(recipe.name).font(.headline)
            Text("\(recipe.servings) porciones · \(recipe.totalMinutes) min")
                .font(.subheadline).foregroundStyle(.secondary)
            if let original = recipe.originalServings {
                Label("Cantidades ajustadas de \(original) a \(recipe.servings) porciones. En los pasos, ajusta el agua en la misma proporción.",
                      systemImage: "slider.horizontal.3")
                    .font(.footnote).foregroundStyle(.secondary)
            }
            ForEach(Array(recipe.ingredients.enumerated()), id: \.offset) { _, ing in
                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    Text("• \(ing.amount) \(ing.name)").font(.subheadline)
                    if ing.pantry || ing.optional {
                        Text(ing.pantry ? "(despensa)" : "(opcional)")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(.secondary)
                    }
                }
            }
            if let side = recipe.serveWith, !side.isBlank {
                Text("Acompaña con: \(side)")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
            Divider()
            ForEach(Array(recipe.steps.enumerated()), id: \.offset) { i, step in
                Text("\(i + 1). \(step)").font(.subheadline)
            }
        }
        .padding(14)
        .surface(Radius.card)
    }
}

private struct ItemsCard: View {
    let message: ChatMessage

    private struct ResolvedRow: Identifiable {
        let item: GroundedItem
        let line: CartLine
        var id: String { line.product.sku }
    }

    private var resolved: [ResolvedRow] {
        message.items.compactMap { item in
            Catalog.shared.product(sku: item.sku).map { p in
                ResolvedRow(item: item, line: CartLine(product: p, amount: p.saleUnit.normalized(item.qty), note: ""))
            }
        }
    }

    var body: some View {
        let rows = resolved
        let liveTotal = rows.isEmpty ? message.total : rows.reduce(0) { $0 + $1.line.total }
        VStack(alignment: .leading, spacing: 10) {
            // Cada producto con su foto, el nombre en negrita y la cantidad debajo; tocarlo abre su ficha
            ForEach(rows) { row in
                let p = row.line.product
                Button { app.open(p, from: "bravoia-\(p.sku)") } label: {
                    HStack(spacing: 12) {
                        ProductThumb(product: p).frame(width: 52, height: 52)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(p.name).font(.subheadline.weight(.bold)).lineLimit(2)
                            let detail = "\(row.line.amountText) × \(Money.rd(p.price))"
                                + (row.item.reason.isBlank ? "" : " · \(row.item.reason)")
                            Text(detail)
                                .font(.footnote).foregroundStyle(.secondary).monospacedDigit().lineLimit(2)
                        }
                        Spacer(minLength: 8)
                        Text(Money.rd(row.line.total)).font(.subheadline.weight(.bold)).monospacedDigit()
                    }
                    .contentShape(.rect)
                }
                .zoomSource("bravoia-\(p.sku)")
                .buttonStyle(.plain)
                .accessibilityLabel("Ver \(p.name)")
            }
            Divider()
            HStack {
                Text("Total").font(.headline)
                Spacer()
                Text(Money.rd(liveTotal)).font(.headline).monospacedDigit()
            }
            if let over = message.budgetExceededBy {
                Text("Pasa tu presupuesto por \(Money.rd(over)).")
                    .font(.footnote).foregroundStyle(.orange)
            }
            // "Agregar todo", "Guardar como lista" y "Pedir por mí" (3.1)
            HStack(spacing: 8) {
                Button(added ? "Agregado" : "Agregar todo") { addAll(rows.map(\.line)) }
                    .buttonStyle(.borderedProminent)
                    .disabled(added)
                Button("Pedir por mí") { addAll(rows.map(\.line)); app.showCart = true }
                    .buttonStyle(.bordered)
                Menu {
                    Button("Guardar como lista") {
                        let l = app.lists.create(listName)
                        for row in rows { app.lists.add(row.line.product.sku, qty: row.line.amount, to: l.id) }
                        saved = true
                    }
                    .disabled(saved)
                } label: { Image(systemName: saved ? "checkmark" : "ellipsis.circle") }
                .accessibilityLabel("Más acciones")
            }
            .controlSize(.small)
            .haptic(.success, trigger: saved)
            .onChange(of: added) { if added { Haptics.shared.play(.bulkAdd) } }
        }
        .padding(14)
        .surface(Radius.card)
    }

    @Environment(AppState.self) private var app
    @State private var added = false
    @State private var saved = false

    private var listName: String {
        message.recipe?.name ?? "Bravo IA · \(Date.now.formatted(.dateTime.day().month()))"
    }

    /// Una sola vez por respuesta: "Agregar todo" y luego "Pedir por mí" no duplican el carrito
    private func addAll(_ lines: [CartLine]) {
        guard !added else { return }
        for line in lines {
            app.cart.add(line.product.sku, amount: line.amount)
        }
        added = true
    }
}
