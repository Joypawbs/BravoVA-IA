import Foundation
import Security

/// El token de GitHub vive solo en el llavero de este iPhone (no en UserDefaults ni en copias
/// de iCloud) y nunca se imprime ni se muestra completo.
enum TokenVault {
    private static let query: [String: Any] = [
        kSecClass as String: kSecClassGenericPassword,
        kSecAttrService as String: "com.aistudio.bravova.dev",
        kSecAttrAccount as String: "github-token",
    ]

    static var token: String? {
        var q = query
        q[kSecReturnData as String] = true
        q[kSecMatchLimit as String] = kSecMatchLimitOne
        var item: CFTypeRef?
        guard SecItemCopyMatching(q as CFDictionary, &item) == errSecSuccess,
              let data = item as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    static func save(_ token: String) {
        let clean = token.trimmingCharacters(in: .whitespacesAndNewlines)
        SecItemDelete(query as CFDictionary)
        guard !clean.isEmpty else { return }
        var q = query
        q[kSecValueData as String] = Data(clean.utf8)
        // Solo con el iPhone desbloqueado, sin pasar a otros dispositivos, y se borra solo
        // si alguien le quita el código al iPhone
        q[kSecAttrAccessible as String] = kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly
        SecItemAdd(q as CFDictionary, nil)
    }

    static func remove() { SecItemDelete(query as CFDictionary) }

    /// "github_pat_…a1B2": suficiente para reconocerlo sin revelarlo
    static var hint: String? {
        guard let t = token, t.count > 8 else { return nil }
        return String(t.prefix(11)) + "…" + String(t.suffix(4))
    }
}
