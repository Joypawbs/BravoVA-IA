import Foundation

/// Adaptador de PersistencePort sobre UserDefaults (mismo formato que las versiones 3.x).
final class UserDefaultsStore: PersistencePort {
    private let defaults: UserDefaults
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()

    init(defaults: UserDefaults = .standard) { self.defaults = defaults }

    func load<T: Decodable>(_ type: T.Type, key: String) -> T? {
        defaults.data(forKey: key).flatMap { try? decoder.decode(type, from: $0) }
    }

    func save<T: Encodable>(_ value: T, key: String) {
        if let data = try? encoder.encode(value) { defaults.set(data, forKey: key) }
    }

    func object(forKey key: String) -> Any? { defaults.object(forKey: key) }

    func set(_ object: Any?, forKey key: String) { defaults.set(object, forKey: key) }
}
