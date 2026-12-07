import SwiftUI

/// Montos en pesos dominicanos: RD$1,500 (sin centavos, como en el catálogo).
enum Money {
    private static let formatter: NumberFormatter = {
        let f = NumberFormatter()
        f.numberStyle = .decimal
        f.groupingSeparator = ","
        f.maximumFractionDigits = 0
        return f
    }()

    static func rd(_ value: Int) -> String {
        "RD$" + (formatter.string(from: NSNumber(value: value)) ?? "\(value)")
    }
}

/// Tipo de sección del catálogo → símbolo SF (cada pasillo con el suyo).
enum SectionIcon {
    private static let symbols: [String: String] = [
        "new_badge": "sparkle", "oil_bottle": "drop", "water_soda": "waterbottle",
        "plate_cutlery": "fork.knife", "baby_bottle": "stroller", "wine_glass": "wineglass",
        "cow_meat": "flame", "salami": "frying.pan", "salami_deli": "frying.pan",
        "fresh_produce": "carrot", "cleaning_spray": "bubbles.and.sparkles", "milk_cheese": "cup.and.saucer",
        "bakery_bread": "birthday.cake", "fish_seafood": "fish", "frozen_ice": "snowflake",
        "personal_care": "hands.and.sparkles", "snacks_candy": "popcorn",
        "kibble_bag": "pawprint", "wet_food": "pawprint", "vet_cross": "cross.case", "pet_pharmacy": "cross.case",
        "litter_box": "shippingbox", "leash": "link", "pet_toy": "tennisball", "exotic_pets": "bird",
        // Secciones del catálogo oficial
        "jar": "cylinder", "cereal": "leaf", "taco": "flame", "disposable": "takeoutbag.and.cup.and.straw",
        "can": "cylinder.split.1x2", "spices": "sparkles", "grains": "circle.grid.3x3", "juice": "mug",
        "pasta": "fork.knife", "chips": "popcorn", "poultry": "bird", "sauce": "drop.triangle",
        "healthy": "heart", "roots": "carrot", "pet_food": "pawprint", "gift": "gift",
        "cat_food": "cat", "pet_hygiene": "shower", "aquarium": "fish",
    ]

    static func symbol(for type: String) -> String {
        if let s = symbols[type] { return s }
        let isPet = ["pet", "dog", "cat"].contains { type.contains($0) }
        return isPet ? "pawprint" : "bag"
    }
}
