import Foundation

/*
 * Puertos de la arquitectura hexagonal: lo que el dominio necesita del mundo exterior.
 * El dominio solo conoce estos protocolos; los adaptadores (carpeta Adapters/) los implementan.
 */

/// Guardado local de datos del usuario (carrito, listas, pedidos, favoritos...).
/// Las claves son las mismas de siempre: los datos sobreviven a la actualización.
protocol PersistencePort: AnyObject {
    /// Valor guardado como JSON
    func load<T: Decodable>(_ type: T.Type, key: String) -> T?
    func save<T: Encodable>(_ value: T, key: String)
    /// Valor guardado como lista de propiedades (String, [String], [String: Int]...)
    func object(forKey key: String) -> Any?
    func set(_ object: Any?, forKey key: String)
}

/// Punto de inyección: la app usa el adaptador real; las vistas previas o pruebas pueden cambiarlo.
enum Ports {
    static var persistence: PersistencePort = UserDefaultsStore()
}
