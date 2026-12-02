import Foundation

/// Cómo se vende un producto: por unidad o por peso. Los frescos con precio por libra
/// (víveres y vegetales, carnes, pescados, embutidos y quesos de mostrador) se piden de ½ en
/// ½ lb, como en el mostrador. BravDev puede cambiarlo producto por producto.
///
/// Las cantidades se guardan en su unidad natural (unidades o libras), así que lo que ya estaba
/// en carritos, listas y pedidos (enteros) se sigue leyendo igual: 3 de un producto de "1 Lb"
/// eran 3 libras y siguen siéndolo.
enum SaleUnit: String, Codable {
    case piece, pound

    /// Cuánto suma o quita cada toque de + y −
    var step: Double { self == .pound ? 0.5 : 1 }
    /// Tope por producto en un carrito
    var maximum: Double { self == .pound ? 20 : 99 }

    /// Lleva una cantidad al paso más cercano hacia arriba y dentro del tope (0 = fuera)
    func normalized(_ amount: Double) -> Double {
        guard amount > 0 else { return 0 }
        return min((amount / step).rounded(.up) * step, maximum)
    }

    /// "3" por unidad; "½ lb", "1 lb" o "2½ lb" por peso
    func format(_ amount: Double) -> String {
        self == .pound ? "\(number(amount)) lb" : number(amount)
    }

    /// Solo la cifra ("3", "1½"), para donde ya se ve la unidad
    func number(_ amount: Double) -> String {
        self == .pound ? Self.halves(amount) : "\(Int(amount.rounded()))"
    }

    /// Lo que cuenta la línea como artículos: sus unidades, o 1 si se pesa
    func itemCount(_ amount: Double) -> Int {
        switch self {
        case .piece: return Int(amount.rounded())
        case .pound: return amount > 0 ? 1 : 0
        }
    }

    /// Importe de una línea en pesos enteros (½ lb de RD$65 son RD$33)
    static func total(price: Int, amount: Double) -> Int {
        Int((Double(price) * amount).rounded())
    }

    /// 0.5 → "½", 2 → "2", 2.5 → "2½"
    private static func halves(_ amount: Double) -> String {
        let whole = Int(amount.rounded(.down))
        let half = amount - Double(whole) >= 0.5
        switch (whole, half) {
        case (0, true): return "½"
        case (_, true): return "\(whole)½"
        default: return "\(whole)"
        }
    }
}

extension Product {
    /// Pasillos donde lo que tiene precio por libra se despacha al peso
    static let weighedAisles: Set<String> = [
        "Frutas y vegetales", "Carne res y cerdo", "Pescadería y mariscos", "Embutidos", "Lácteos y huevos",
    ]

    /// El precio es por libra ("1 Lb" o "Lb"); "1.5 Lb" o "5 Lb" son paquetes cerrados
    var isPricedPerPound: Bool {
        unit.range(of: #"^(1 )?lb$"#, options: [.regularExpression, .caseInsensitive]) != nil
    }

    /// Por peso según su pasillo, antes de lo que diga BravDev
    var weighedByDefault: Bool { isPricedPerPound && Self.weighedAisles.contains(category) }

    /// Solo se puede pesar lo que tiene precio por libra; BravDev decide entre esos
    var saleUnit: SaleUnit { isPricedPerPound && (byWeight ?? weighedByDefault) ? .pound : .piece }

    /// Lo que se ve debajo del nombre: "Por libra" en lo que se pesa, la presentación en lo demás
    var unitText: String { saleUnit == .pound ? "Por libra" : unit }
}
