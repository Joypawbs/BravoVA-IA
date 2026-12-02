import Foundation

extension String {
    /// Vacío o solo espacios y saltos de línea
    var isBlank: Bool { trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }

    /// Para buscar sin tildes ni mayúsculas ("lacteos" encuentra "Lácteos").
    var folded: String {
        folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "es_DO"))
            .trimmingCharacters(in: .whitespaces)
    }
}
