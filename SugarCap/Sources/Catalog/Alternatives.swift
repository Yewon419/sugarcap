import Foundation

/// 더 가벼운 선택 하나(`docs/TAXONOMY.md` §5). `saved`는 기준 잔보다 덜 먹는 한 잔 값이다.
/// 기준 잔이 그 면에서 추정값이면 nil(게시값이 아닌 숫자로 아끼는 양을 보여 주지 않는다).
struct Alternative: Hashable {
    let drink: Drink
    let serving: Serving
    let saved: Double?
}

/// TAXONOMY §5 대안 규칙. Android `catalog/Alternatives.kt`와 같은 규칙이라 바꾸면 양쪽 코드·테스트를 같이 고친다.
enum Alternatives {
    static let limit = 3
    /// 당은 이만큼(g) 또는 `dropRatio` 이상 낮아야 가볍다고 본다. 카페인은 비율만 본다.
    static let sugarDropG = 5.0
    static let dropRatio = 0.2

    /// 후보 순서: 같은 브랜드 디카페인·제로 짝 → 같은 브랜드 같은 유형 → 같은 브랜드 비슷한 유형(같은 대분류 + 맛 하나 이상 겹침).
    /// 같은 브랜드에 하나도 없을 때만 다른 브랜드 같은 유형. 같은 순위 안에서는 같은 온도 → 가벼운 순 → 카탈로그 순서.
    /// 기준 음료에 분류가 없거나 그 면이 미공개면 빈 목록.
    static func lighter(than serving: Serving, of drink: Drink, side: CupSide, in index: CatalogIndex) -> [Alternative] {
        guard let taxonomy = drink.taxonomy, let base = amount(serving, side) else { return [] }
        var rows = candidates(index.drinks(brandID: drink.brandId), than: serving, base: base, of: drink, side: side) {
            tier(of: $0, for: drink, taxonomy: taxonomy)
        }
        if rows.isEmpty {
            let others = index.drinks(type: taxonomy.type).filter { $0.brandId != drink.brandId }
            rows = candidates(others, than: serving, base: base, of: drink, side: side) { _ in 3 }
        }
        let showsSaving = !serving.isEstimated(side)
        return rows.sorted(by: Row.precedes).prefix(limit).map { row in
            Alternative(drink: row.drink, serving: row.serving, saved: showsSaving ? base - row.value : nil)
        }
    }

    /// 한 잔 값. 카페인은 원두 변형이 있으면 첫 변형 값이다.
    static func amount(_ serving: Serving, _ side: CupSide) -> Double? {
        switch side {
        case .sugar: return serving.sugarG
        case .caffeine: return serving.caffeineVariants.first?.caffeineMg ?? serving.caffeineMg
        }
    }

    /// 후보 음료에서 기준 잔과 견줄 잔: 같은 사이즈 이름 → 용량이 가장 가까운 잔 → 첫 잔.
    static func matchingServing(_ base: Serving, in drink: Drink) -> Serving? {
        if let same = drink.servings.first(where: { $0.sizeLabel == base.sizeLabel }) { return same }
        if let volume = base.volumeMl {
            let nearest = drink.servings
                .compactMap { serving in serving.volumeMl.map { (serving, abs($0 - volume)) } }
                .min { $0.1 < $1.1 }
            if let nearest { return nearest.0 }
        }
        return drink.servings.first
    }

    private struct Row {
        let tier: Int
        let otherTemperature: Bool
        let rank: Double
        let offset: Int
        let drink: Drink
        let serving: Serving
        let value: Double

        static func precedes(_ lhs: Row, _ rhs: Row) -> Bool {
            if lhs.tier != rhs.tier { return lhs.tier < rhs.tier }
            if lhs.otherTemperature != rhs.otherTemperature { return !lhs.otherTemperature }
            if lhs.rank != rhs.rank { return lhs.rank < rhs.rank }
            return lhs.offset < rhs.offset
        }
    }

    private static func candidates(
        _ pool: [Drink], than serving: Serving, base: Double, of drink: Drink, side: CupSide, tierOf: (Drink) -> Int?
    ) -> [Row] {
        pool.enumerated().compactMap { offset, candidate -> Row? in
            guard candidate.id != drink.id, let tier = tierOf(candidate),
                  let picked = matchingServing(serving, in: candidate),
                  let value = amount(picked, side), !picked.isEstimated(side), isLighter(value, than: base, side: side)
            else { return nil }
            return Row(
                tier: tier, otherTemperature: candidate.temperature != drink.temperature,
                rank: rankValue(value, of: picked, against: serving), offset: offset,
                drink: candidate, serving: picked, value: value
            )
        }
    }

    private static func tier(of candidate: Drink, for drink: Drink, taxonomy: DrinkTaxonomy) -> Int? {
        guard let other = candidate.taxonomy else { return nil }
        if other.decafOf == drink.id || other.zeroOf == drink.id { return 0 }
        if other.type == taxonomy.type { return 1 }
        if other.family == taxonomy.family, !Set(other.flavors).isDisjoint(with: taxonomy.flavors) { return 2 }
        return nil
    }

    /// 판정은 한 잔 값끼리.
    private static func isLighter(_ value: Double, than base: Double, side: CupSide) -> Bool {
        guard value < base else { return false }
        let drop = base - value
        return (side == .sugar && drop >= sugarDropG) || drop / base >= dropRatio
    }

    /// 순위는 둘 다 용량이 있으면 100 ml당 값, 아니면 한 잔 값.
    private static func rankValue(_ value: Double, of serving: Serving, against base: Serving) -> Double {
        guard let baseVolume = base.volumeMl, baseVolume > 0, let volume = serving.volumeMl, volume > 0 else { return value }
        return value / Double(volume) * 100
    }
}

/// 기록 시트 검색 보조(TAXONOMY §3.2). 검색어가 유형 이름과 통째로 같으면 그 유형들을 묶어 보여 준다. 화면 연결은 Phase 4c.
enum TaxonomyQuery {
    /// 표기 묶기(`DrinkQuery.normalize`)를 거친 값으로 적는다.
    static let typesByWord: [String: Set<String>] = [
        "커피": [
            "americano", "espresso", "brewed", "cold_brew", "cafe_latte", "flat_white", "cappuccino", "flavored_latte",
            "caramel_macchiato", "mocha", "sweet_milk_latte", "cream_coffee", "cold_brew_latte", "sparkling_coffee",
            "instant_coffee",
        ],
        "아메리카노": ["americano"], "아아": ["americano"], "뜨아": ["americano"],
        "에스프레소": ["espresso"],
        "드립": ["brewed"], "드립커피": ["brewed"], "핸드드립": ["brewed"],
        "콜드브루": ["cold_brew", "cold_brew_latte"],
        "라떼": ["cafe_latte", "flavored_latte", "sweet_milk_latte", "cold_brew_latte"],
        "카페라떼": ["cafe_latte"],
        "플랫화이트": ["flat_white"],
        "카푸치노": ["cappuccino"],
        "마키아또": ["caramel_macchiato"], "카라멜마키아또": ["caramel_macchiato"],
        "모카": ["mocha"],
        "돌체라떼": ["sweet_milk_latte"], "연유라떼": ["sweet_milk_latte"],
        "아인슈페너": ["cream_coffee"],
        "믹스커피": ["instant_coffee"],
        "차": ["hot_tea", "fruit_tea", "iced_tea", "grain_tea"], "티": ["hot_tea", "fruit_tea", "iced_tea", "grain_tea"],
        "아이스티": ["iced_tea"],
        "밀크티": ["milk_tea", "bubble_tea"],
        "버블티": ["bubble_tea"],
        "말차라떼": ["matcha_latte"], "녹차라떼": ["matcha_latte"],
        "초코": ["chocolate"], "초코라떼": ["chocolate"], "핫초코": ["chocolate"],
        "프라페": ["coffee_frappe", "non_coffee_frappe"],
        "스무디": ["smoothie", "yogurt_smoothie"],
        "쉐이크": ["shake"],
        "에이드": ["ade"],
        "주스": ["fresh_juice", "bottled_juice"],
        "요거트": ["yogurt_smoothie", "drinking_yogurt"],
        "우유": ["milk", "flavored_milk"],
        "에너지드링크": ["energy_drink"],
    ]

    static func types(matching text: String) -> Set<String> {
        typesByWord[DrinkQuery.normalize(text)] ?? []
    }
}

/// 기록 시트 조건 칩. 분류가 없는 메뉴는 어느 칩에도 걸리지 않는다.
enum TaxonomyFilter: CaseIterable {
    case decaf
    case zero
    case nonCoffee

    func admits(_ drink: Drink) -> Bool {
        guard let taxonomy = drink.taxonomy else { return false }
        switch self {
        case .decaf: return taxonomy.caffeineSource == "decaf"
        case .zero: return taxonomy.sweetness == "zero"
        case .nonCoffee: return taxonomy.family != "coffee" && !["coffee", "coffee_and_tea"].contains(taxonomy.caffeineSource)
        }
    }
}
