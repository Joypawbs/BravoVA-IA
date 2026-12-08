import Foundation

/*
 * «Arma mi compra»: de una frase o de la foto de una lista escrita a mano a un carrito completo
 * que respeta el presupuesto. Igual que en domain/ArmaMiCompra.kt (Android).
 *
 * 1. Con foto, Gemini solo TRANSCRIBE la lista (texto y cantidad por línea), sin elegir productos.
 * 2. Por cada línea se buscan en el catálogo sus productos candidatos (el mismo buscador de Bravo IA),
 *    y Gemini elige un SKU por línea de esa lista. Nunca ve el catálogo entero ni pone precios.
 * 3. La app ancla cada SKU al catálogo, suma con sus precios y, si se pasa del presupuesto, ajusta:
 *    primero baja cantidades y luego quita lo menos esencial, y lo dice en la respuesta.
 */

/// Una línea de la lista del cliente: "2 lb de arroz" → texto "arroz", cantidad "2 lb".
struct ListLine: Hashable {
    let text: String
    var qty: String = ""
}

/// Lo que se le pide a Bravo IA al armar la compra.
struct CartPlan {
    let lines: [ListLine]
    let budget: Int?
    let people: Int?
}

/// Lo que devuelve Gemini al armar la compra (antes de anclar).
struct RawCartReply {
    let answer: String
    let products: [GroundedItem]
    let notFound: [String]
}

/// Resultado de ajustar un carrito al presupuesto.
struct BudgetFit {
    var items: [GroundedItem]
    var removed: [GroundedItem] = []
    var reducedQty = false
}

enum ArmaMiCompra {
    static let maxItems = 30
    static let candidatesPerLine = 8
    static let maxLines = 40

    // MARK: ¿Es una petición de armar la compra?

    private static let intentRx = rx(#"\b(arma|armame|armar|hazme|haz|prepara|preparame|monta|montame)\b.{0,25}\b(compra|carrito|lista|despensa)\b"#)

    /// "Arma mi compra…", "hazme la compra de la semana" o una foto con "mi lista".
    static func isCartRequest(_ query: String, hasImage: Bool) -> Bool {
        let n = BravIaText.normalize(query)
        if intentRx.matches(n) { return true }
        return hasImage && rx(#"\b(lista|compra)\b"#).matches(n)
    }

    // MARK: 1. Leer la lista

    static let transcribeInstruction = """
    Lees fotos de listas de compras de supermercado o de tienda de mascotas, muchas veces escritas a mano en español dominicano.
    Transcribe cada artículo tal como está escrito, uno por elemento, corrigiendo solo la ortografía evidente ("aseite" = aceite). Si una línea trae cantidad o peso ("2 lb", "3", "1 paquete"), ponla en "cantidad" y deja en "texto" solo el artículo.
    No inventes artículos ni completes la lista. Si una línea no se lee, no la pongas. Si la foto no es una lista de compras, devuelve "articulos" vacío.
    RESPONDE solo con JSON: {"articulos":[{"texto":"…","cantidad":"…"}]}.
    """

    static let transcribeSchema = """
    {"type":"object","properties":{"articulos":{"type":"array","maxItems":\(maxLines),"items":{"type":"object","properties":{"texto":{"type":"string"},"cantidad":{"type":"string"}},"required":["texto","cantidad"]}}},"required":["articulos"]}
    """

    static let transcribePrompt = "Transcribe la lista de compras de esta foto."

    /// Lee el JSON de la transcripción; descarta líneas vacías o repetidas.
    static func parseTranscription(_ raw: String) -> [ListLine] {
        guard let start = raw.firstIndex(of: "{"), let end = raw.lastIndex(of: "}"), start < end,
              let data = String(raw[start...end]).data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let arr = obj["articulos"] as? [Any] else { return [] }
        var seen = Set<String>()
        return arr.compactMap { el -> ListLine? in
            guard let o = el as? [String: Any], let t = o["texto"] as? String else { return nil }
            let text = t.trimmingCharacters(in: .whitespacesAndNewlines)
            let qty = (o["cantidad"] as? String ?? (o["cantidad"] as? NSNumber)?.stringValue ?? "")
                .trimmingCharacters(in: .whitespacesAndNewlines)
            guard text.count >= 2, seen.insert(BravIaText.normalize(text)).inserted else { return nil }
            return ListLine(text: String(text.prefix(60)), qty: String(qty.prefix(20)))
        }
        .prefix(maxLines).map { $0 }
    }

    private static let leadingQtyRx = rx(#"^\s*(\d+(?:[.,]\d+)?\s*(?:lb|lbs|libras?|kg|kilos?|paquetes?|paq|unidades?|und|uds?|latas?|botellas?|fundas?|cajas?|docenas?|galon(?:es)?|litros?|potes?|x)?)\s*(?:de\s+)?(.+)$"#)
    /// Partes de la frase que hablan del dinero o de las personas, no de un artículo.
    private static let nonItemRx = rx(#"(peso|presupuesto|\$|persona|gente|\bsemana|quincena|\bmes\b|\barma|\bcompra\b)"#)

    /// Una lista escrita ("arroz, 2 lb de pollo, aceite y papel de baño" o una por renglón).
    /// Con menos de dos artículos no es lista: es una frase y Bravo IA arma la compra completa.
    static func lines(fromText text: String) -> [ListLine] {
        var body = text
        if let colon = body.firstIndex(of: ":") { body = String(body[body.index(after: colon)...]) }
        let parts = body
            .replacingOccurrences(of: #"\s+y\s+"#, with: ",", options: [.regularExpression, .caseInsensitive])
            .components(separatedBy: CharacterSet(charactersIn: ",;\n•·"))
            .map { $0.trimmingCharacters(in: CharacterSet.whitespacesAndNewlines.union(CharacterSet(charactersIn: "-*."))) }
            .filter { !$0.isEmpty && !nonItemRx.matches($0) && $0.split(separator: " ").count <= 6 }
        guard parts.count >= 2 else { return [] }
        var seen = Set<String>()
        return parts.compactMap { part -> ListLine? in
            var line = ListLine(text: part)
            if let m = leadingQtyRx.re.firstMatch(in: part, range: NSRange(part.startIndex..., in: part)), m.numberOfRanges > 2,
               let q = Range(m.range(at: 1), in: part), let t = Range(m.range(at: 2), in: part) {
                line = ListLine(text: String(part[t]).trimmingCharacters(in: .whitespaces),
                                qty: String(part[q]).trimmingCharacters(in: .whitespaces))
            }
            guard line.text.count >= 2, seen.insert(BravIaText.normalize(line.text)).inserted else { return nil }
            return line
        }
        .prefix(maxLines).map { $0 }
    }

    /// Sin lista, lo básico de la despensa dominicana para buscar candidatos (el modelo decide qué entra).
    static func staples(for prefix: String, query: String) -> [ListLine] {
        let n = BravIaText.normalize(query)
        if prefix == "ARC" {
            let dog = n.contains("perr"), cat = n.contains("gat")
            var words: [String] = []
            if dog || !cat { words += ["alimento perro", "snack perro", "shampoo perro", "juguete perro"] }
            if cat || !dog { words += ["alimento gato", "arena gato", "snack gato"] }
            return words.map { ListLine(text: $0) }
        }
        return ["arroz", "habichuelas", "aceite", "azucar", "sal", "pasta espagueti", "huevos", "leche", "pan",
                "cafe", "pollo", "salami", "queso", "platano", "salsa tomate", "avena", "papel higienico",
                "jabon", "detergente", "agua"]
            .map { ListLine(text: $0) }
    }

    // MARK: 2. Qué productos ve el modelo

    /// Los candidatos de cada línea (sin relleno), más los de la frase, sin repetir y con tope.
    static func candidates(lines: [ListLine], query: String, storeProducts: [Product],
                           limit: Int = BravIaEngine.relevantLimit) -> [Product] {
        var seen = Set<String>()
        var out: [Product] = []
        func take(_ ps: [Product]) {
            for p in ps where out.count < limit && seen.insert(p.sku).inserted { out.append(p) }
        }
        for line in lines {
            take(BravIaEngine.selectCandidates(query: line.text, storeProducts: storeProducts, recipe: nil,
                                               limit: candidatesPerLine, fill: false))
        }
        take(BravIaEngine.selectCandidates(query: query, storeProducts: storeProducts, recipe: nil, limit: 40, fill: false))
        return out
    }

    /// Esquema de la respuesta: "respuesta" primero (se ve en vivo), luego el carrito y lo que no hay.
    static let responseSchema = """
    {"type":"object","properties":{"respuesta":{"type":"string"},"productos":{"type":"array","maxItems":\(maxItems),"items":{"type":"object","properties":{"sku":{"type":"string"},"cantidad":{"type":"integer","minimum":1,"maximum":\(BravIaEngine.maxQty)}},"required":["sku","cantidad"]}},"no_encontrados":{"type":"array","items":{"type":"string"}}},"required":["respuesta","productos","no_encontrados"]}
    """

    /// Mensaje del turno. La instrucción de sistema es la de siempre (prefijo estable en caché).
    static func prompt(plan: CartPlan, query: String, candidates: [Product], fromList: Bool) -> String {
        var s = BravIaEngine.relevantCatalog(candidates)
        s += "MODO ARMA MI COMPRA: el cliente quiere un carrito completo listo para pagar. En este modo puedes poner hasta \(maxItems) productos y no hace falta receta.\n"
        if fromList {
            s += "LISTA DEL CLIENTE (un artículo por línea):\n"
            s += plan.lines.enumerated().map { i, l in
                "\(i + 1). \(l.text)" + (l.qty.isEmpty ? "" : " (cantidad: \(l.qty))")
            }.joined(separator: "\n") + "\n"
            s += "Para CADA línea elige el producto del CATÁLOGO RELEVANTE que mejor le corresponde y la cantidad de unidades que pide (si pide libras de algo que se vende por libra, la cantidad son las libras). Si una línea no tiene un producto que de verdad le corresponda, escríbela tal cual en \"no_encontrados\" en vez de poner otra cosa.\n"
        } else {
            s += "No hay lista: arma tú una compra completa y equilibrada para lo que pide el cliente (entre 8 y 20 productos del CATÁLOGO RELEVANTE), con cantidades para las personas que indica.\n"
        }
        if let b = plan.budget {
            s += "PRESUPUESTO DEL CLIENTE: RD$\(b). Suma precio × cantidad y no te pases: elige presentaciones económicas y marcas Bravo cuando sirvan. La app comprueba la suma.\n"
        }
        if let p = plan.people { s += "PERSONAS: \(p).\n" }
        s += "Ordena \"productos\" de lo más esencial a lo menos esencial. En \"respuesta\" escribe una o dos frases, sin precios.\n"
        return s + "MENSAJE DEL CLIENTE: " + query
    }

    // MARK: 3. Leer, anclar y ajustar

    static func parseReply(_ raw: String) -> RawCartReply? {
        guard let base = BravIaEngine.parseReply(raw) else { return nil }
        var notFound: [String] = []
        if let start = raw.firstIndex(of: "{"), let end = raw.lastIndex(of: "}"), start < end,
           let data = String(raw[start...end]).data(using: .utf8),
           let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            notFound = (obj["no_encontrados"] as? [Any] ?? []).compactMap { $0 as? String }
                .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
                .filter { !$0.isEmpty }
        }
        return RawCartReply(answer: base.answer, products: base.products, notFound: notFound)
    }

    /// Ajusta al presupuesto sin inventar nada: 1) baja de a una unidad la línea más cara que tenga
    /// más de una; 2) si aún se pasa, quita desde el final (lo menos esencial). Siempre deja al menos uno.
    static func fitToBudget(_ items: [GroundedItem], budget: Int?, lookup: (String) -> Product?) -> BudgetFit {
        var fit = BudgetFit(items: items)
        guard let budget else { return fit }
        func price(_ it: GroundedItem) -> Int { lookup(it.sku)?.price ?? 0 }
        func total() -> Int { BravIaEngine.totalOf(fit.items, lookup: lookup) }
        while total() > budget {
            let candidates = fit.items.indices.filter { fit.items[$0].qty > 1 }
            guard let i = candidates.max(by: { price(fit.items[$0]) * fit.items[$0].qty < price(fit.items[$1]) * fit.items[$1].qty })
            else { break }
            fit.items[i].qty -= 1
            fit.reducedQty = true
        }
        while total() > budget && fit.items.count > 1 {
            fit.removed.insert(fit.items.removeLast(), at: 0)
        }
        return fit
    }

    /// Respuesta final, lista para mostrar: solo SKUs del catálogo de la tienda, sumados por la app.
    static func ground(_ reply: RawCartReply, plan: CartPlan, lookup: (String) -> Product?, storePrefix: String) -> GroundedReply {
        let valid = BravIaEngine.mergeItems(reply.products.filter { $0.sku.hasPrefix("\(storePrefix)-") && lookup($0.sku) != nil })
        let fit = fitToBudget(Array(valid.prefix(maxItems)), budget: plan.budget, lookup: lookup)
        var text = BravIaEngine.sanitize(reply.answer)
        if text.isBlank {
            text = fit.items.isEmpty ? "No encontré en el catálogo productos para tu lista." : "Aquí tienes tu compra armada."
        }
        text += notes(fit: fit, notFound: reply.notFound, budget: plan.budget, lookup: lookup)
        let total = BravIaEngine.totalOf(fit.items, lookup: lookup)
        return GroundedReply(text: text, items: fit.items, recipe: nil, suggestion: nil, total: total,
                             budgetExceededBy: plan.budget.flatMap { b in total > b ? total - b : nil })
    }

    /// Lo que la app añade al texto (después de limpiarlo): lo que no hay y lo que se ajustó.
    static func notes(fit: BudgetFit, notFound: [String], budget: Int?, lookup: (String) -> Product?) -> String {
        var s = ""
        let missing = Array(notFound.map { BravIaEngine.sanitize($0) }.filter { !$0.isBlank }.prefix(12))
        if !missing.isEmpty {
            s += "\n\nNo lo encontré en el catálogo: " + missing.map { "**\($0)**" }.joined(separator: ", ") + "."
        }
        if let budget, !fit.removed.isEmpty || fit.reducedQty {
            s += "\n\nPara no pasarte de \(Money.rd(budget))"
            if fit.reducedQty { s += " bajé algunas cantidades" }
            if !fit.removed.isEmpty {
                let names = fit.removed.compactMap { lookup($0.sku)?.name }.map { "**\($0)**" }
                s += (fit.reducedQty ? " y" : "") + " dejé fuera: " + names.joined(separator: ", ")
            }
            s += "."
        }
        return s
    }

    // MARK: 4. Sin IA: lo mejor del buscador, línea por línea

    static func localReply(plan: CartPlan, storeProducts: [Product], lookup: (String) -> Product?,
                           storePrefix: String, hasImage: Bool) -> GroundedReply {
        if hasImage || plan.lines.isEmpty {
            let text = hasImage
                ? "Ahora mismo no puedo leer la foto de tu lista porque Bravo IA está sin conexión. Escríbela (por ejemplo: arroz, aceite, 2 lb de pollo) y te armo la compra."
                : "Sin conexión con Bravo IA solo puedo armar la compra a partir de una lista. Escríbela separada por comas (por ejemplo: arroz, aceite, 2 lb de pollo)."
            return GroundedReply(text: text, items: [], recipe: nil, suggestion: nil, total: 0, budgetExceededBy: nil)
        }
        var items: [GroundedItem] = []
        var notFound: [String] = []
        for line in plan.lines {
            if let p = BravIaEngine.selectCandidates(query: line.text, storeProducts: storeProducts, recipe: nil,
                                                     limit: 1, fill: false).first {
                items.append(GroundedItem(sku: p.sku, qty: unitsFrom(line.qty), reason: line.text))
            } else {
                notFound.append(line.text)
            }
        }
        let reply = RawCartReply(answer: items.isEmpty ? "" : "Armé tu compra con lo que más se parece a cada línea de tu lista. Revísala antes de pagar.",
                                 products: items, notFound: notFound)
        return ground(reply, plan: plan, lookup: lookup, storePrefix: storePrefix)
    }

    /// "3" → 3, "2 lb" → 2, "media docena" → 1. Sin número, 1.
    static func unitsFrom(_ qty: String) -> Int {
        guard let g = rx(#"(\d+)"#).firstGroup(qty), let v = Int(g) else { return 1 }
        return min(max(v, 1), BravIaEngine.maxQty)
    }
}
