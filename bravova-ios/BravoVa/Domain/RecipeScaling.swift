import Foundation

/// Ajusta una receta verificada a otro número de personas.
/// Solo cambia el número con que empieza cada cantidad ("1½ tazas", "2 lb", "4 dientes");
/// lo que no empieza con número ("Al gusto", "Una pizca") queda igual. No inventa cantidades:
/// multiplica las de la receta y redondea a algo que se pueda medir en una cocina.
enum RecipeScaling {
    private static let fractions: [(char: Character, value: Double)] = [("¼", 0.25), ("½", 0.5), ("¾", 0.75)]

    /// Unidades que cambian de singular a plural ("1 taza" → "2 tazas")
    private static let countable: Set<String> = [
        "cucharada", "cucharadita", "taza", "diente", "ramita", "rama", "mediana", "sobre",
        "lata", "astilla", "lonja", "hoja", "atado", "grano", "paquete", "litro",
    ]
    /// Lo que se cuenta entero: no hay ½ diente, ½ lata ni ½ limón (sin unidad = piezas)
    private static let whole: Set<String> = [
        "", "diente", "ramita", "rama", "mediana", "sobre", "lata", "astilla", "lonja", "hoja", "atado", "grano",
    ]
    private static let parenthesis = try! NSRegularExpression(pattern: #"\([^)]*\)"#)

    static func scale(_ amount: String, by factor: Double) -> String {
        guard factor != 1 else { return amount }
        let parts = amount.components(separatedBy: " o ")
        if parts.count > 1, parts.allSatisfy({ leadingNumber($0.trimmingCharacters(in: .whitespaces)) != nil }) {
            return parts.map { scaleSingle($0.trimmingCharacters(in: .whitespaces), by: factor) }.joined(separator: " o ")
        }
        return scaleSingle(amount, by: factor)
    }

    private static func scaleSingle(_ amount: String, by factor: Double) -> String {
        guard let (value, rest) = leadingNumber(amount) else { return amount }
        // Dos cantidades juntas no separadas por " o ": mejor no tocarlas que ajustar solo una
        let outside = parenthesis.stringByReplacingMatches(in: rest, range: NSRange(rest.startIndex..., in: rest), withTemplate: "")
        guard !outside.contains(where: \.isNumber) else { return amount }
        let words = rest.split(separator: " ", maxSplits: 1).map(String.init)
        let unit = words.first.map(singular) ?? ""
        let isCountable = countable.contains(unit)
        let unitKey = isCountable ? unit : (words.isEmpty ? "" : "medida")
        let raw = value * factor
        // Entero solo si la receta ya lo daba entero ("½ atado" se sigue midiendo en cuartos)
        let countsWhole = whole.contains(unitKey) && value == value.rounded()
        let scaled = countsWhole ? max(1, raw.rounded()) : max(0.25, (raw * 4).rounded() / 4)
        guard isCountable else { return format(scaled) + (rest.isEmpty ? "" : " " + rest) }
        let word = scaled > 1 ? unit + "s" : unit
        return ([format(scaled), word] + words.dropFirst()).joined(separator: " ")
    }

    /// "1½ tazas" → (1.5, "tazas"); "Al gusto" → nil
    static func leadingNumber(_ s: String) -> (Double, String)? {
        var digits = ""
        var idx = s.startIndex
        while idx < s.endIndex, s[idx].isNumber && !fractions.contains(where: { $0.char == s[idx] }) || s[idx] == "." {
            digits.append(s[idx]); idx = s.index(after: idx)
        }
        var value = Double(digits) ?? 0
        if idx < s.endIndex, let f = fractions.first(where: { $0.char == s[idx] }) {
            value += f.value; idx = s.index(after: idx)
        } else if digits.isEmpty {
            return nil
        }
        guard value > 0 else { return nil }
        return (value, s[idx...].trimmingCharacters(in: .whitespaces))
    }

    /// 2.5 → "2½", 0.25 → "¼", 3 → "3"
    static func format(_ v: Double) -> String {
        let int = Int(v)
        let frac = v - Double(int)
        let char = fractions.first { abs($0.value - frac) < 0.01 }.map { String($0.char) } ?? ""
        return int == 0 && !char.isEmpty ? char : "\(int)\(char)"
    }

    private static func singular(_ w: String) -> String {
        let lower = w.lowercased()
        if countable.contains(lower) { return lower }
        if lower.hasSuffix("s"), countable.contains(String(lower.dropLast())) { return String(lower.dropLast()) }
        return lower
    }
}

extension Recipe {
    /// La misma receta para `people` personas (cantidades ajustadas y la cantidad original guardada)
    func scaled(to people: Int) -> Recipe {
        guard people > 0, people != servings else { return self }
        let factor = Double(people) / Double(servings)
        return Recipe(id: id, name: name, aliases: aliases, kind: kind, servings: people,
                      prepMinutes: prepMinutes, cookMinutes: cookMinutes,
                      ingredients: ingredients.map {
                          RecipeIngredient(amount: RecipeScaling.scale($0.amount, by: factor), name: $0.name, skus: $0.skus,
                                           pantry: $0.pantry, optional: $0.optional, unitsToBuy: $0.unitsToBuy)
                      },
                      steps: steps, serveWith: serveWith, originalServings: originalServings ?? servings)
    }
}
