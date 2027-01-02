import Foundation

/// 추천 카드 사진(에셋 `recommend-*`). 분류 태그로 고르고, 맞는 사진이 없으면 nil이다.
/// 다른 음료 사진으로 대신하지 않는다(딸기 버블티에 흑당 버블티를 보이지 않게).
enum RecommendPhoto: String, CaseIterable {
    case bubbleTea = "bubble-tea"
    case caramelFrappe = "caramel-frappe"
    case chocoFrappe = "choco-frappe"
    case coldBrew = "cold-brew"
    case grapefruitAde = "grapefruit-ade"
    case greenGrapeAde = "green-grape-ade"
    case hotAmericano = "hot-americano"
    case hotLatte = "hot-latte"
    case icedCappuccino = "iced-cappuccino"
    case icedLatte = "iced-latte"
    case lemonAde = "lemon-ade"
    case mangoSmoothie = "mango-smoothie"
    case peachIcedTea = "peach-iced-tea"
    case strawberryLatte = "strawberry-latte"
    case taroMilkTea = "taro-milk-tea"
    // 1순위 칸 전용. 음료가 오른쪽에 서고 왼쪽이 비어 있다.
    case leadAmericano = "lead-americano"
    case leadAmericanoLight = "lead-americano-light"
    case leadDolceLatte = "lead-dolce-latte"
    case leadGrapefruitAde = "lead-grapefruit-ade"
    case leadLatteDark = "lead-latte-dark"
    case leadLemonAde = "lead-lemon-ade"

    var assetName: String { "recommend-\(rawValue)" }

    var isDark: Bool { self == .leadAmericano || self == .leadLatteDark }

    private static let blackCoffees: Set<String> = ["americano", "brewed", "cold_brew"]
    private static let milkCoffees: Set<String> = [
        "cafe_latte", "flat_white", "cappuccino", "flavored_latte", "caramel_macchiato", "sweet_milk_latte", "cold_brew_latte",
    ]

    static func card(for drink: Drink) -> RecommendPhoto? {
        guard let taxonomy = drink.taxonomy else { return nil }
        let flavors = taxonomy.flavors ?? []
        // 타로는 분류에 맛 태그가 없어 이름으로 가린다. 사진에 얼음도 김도 없어 HOT·ICED 모두 쓴다.
        if taxonomy.type == "bubble_tea", flavors.isEmpty, drink.name.contains("타로") { return .taroMilkTea }
        if drink.temperature == .hot {
            if blackCoffees.contains(taxonomy.type) { return .hotAmericano }
            return milkCoffees.contains(taxonomy.type) ? .hotLatte : nil
        }
        if blackCoffees.contains(taxonomy.type) { return .coldBrew }
        // 홍시카푸치노처럼 맛이 든 것은 계핏가루 카푸치노 사진과 다르다.
        if taxonomy.type == "cappuccino", flavors.isEmpty, !drink.name.contains("홍시") { return .icedCappuccino }
        if milkCoffees.contains(taxonomy.type) { return .icedLatte }

        if taxonomy.type == "bubble_tea" { return flavors.isEmpty || flavors == ["brown_sugar"] ? .bubbleTea : nil }
        // 맛 태그는 없지만 공식 사진이 레몬이 든 노란 에이드다(대표님 2027-01-02).
        if drink.id == "mega:제로-부스트-에이드:iced" { return .lemonAde }
        guard flavors.count == 1, let flavor = flavors.first else { return nil }
        switch (taxonomy.type, flavor) {
        case ("coffee_frappe", "caramel"), ("non_coffee_frappe", "caramel"): return .caramelFrappe
        case ("coffee_frappe", "chocolate"), ("non_coffee_frappe", "chocolate"): return .chocoFrappe
        case ("smoothie", "mango"): return .mangoSmoothie
        case ("fruit_latte", "strawberry"): return .strawberryLatte
        case ("iced_tea", "peach"): return .peachIcedTea
        case ("ade", "grapefruit"), ("refresher", "grapefruit"): return .grapefruitAde
        case ("ade", "lemon"), ("refresher", "lemon"): return .lemonAde
        case ("ade", "grape"): return drink.name.contains("청포도") ? .greenGrapeAde : nil
        default: return nil
        }
    }

    /// 카페인 컵에서는 어두운 장면, 당 컵에서는 밝은 장면. 커피가 아니면 카페인 컵에서도 밝은 장면이다.
    static func lead(for drink: Drink, side: CupSide) -> RecommendPhoto? {
        switch card(for: drink) {
        case .coldBrew: return side == .caffeine ? .leadAmericano : .leadAmericanoLight
        case .icedLatte: return side == .caffeine ? .leadLatteDark : .leadDolceLatte
        case .grapefruitAde: return .leadGrapefruitAde
        case .lemonAde: return .leadLemonAde
        default: return nil
        }
    }
}
