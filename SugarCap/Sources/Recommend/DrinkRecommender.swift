import Foundation

/// 왜 권하는지. 화면이 이유 한 줄을 만들 때 쓴다.
enum RecommendationReason: Equatable {
    /// 두 번 이상 기록한 음료.
    case usual
    case type(String)
    case flavor(String)
    case family(String)
    /// 켠 면 모두 무가당·제로·디카페인.
    case light
    /// 브랜드 대표 메뉴.
    case flagship

    /// 취향 → 가벼운 음료 → 대표 메뉴 순.
    fileprivate var tier: Int {
        switch self {
        case .usual, .type, .flavor, .family: return 0
        case .light: return 1
        case .flagship: return 2
        }
    }
}

struct DrinkRecommendation: Identifiable {
    let quick: QuickDrink
    let reason: RecommendationReason
    let score: Double

    var id: String { quick.key }
}

/// "지금 어울리는 음료"(SPEC §9.13). 서버 없이 기록과 카탈로그만으로 계산한다.
enum DrinkRecommender {
    static let limit = 3
    /// 이보다 기록이 적으면 취향을 말하지 않고 대표 메뉴만 권한다.
    static let minimumLogs = 3
    /// 늘 마시는 음료로만 칸을 채우지 않는다.
    static let usualLimit = 2
    /// "자주 마시는"이라고 말할 수 있는 몫.
    static let habitShare = 0.2
    /// 대표 메뉴는 취향 근거가 없으니 하루 기준의 이 비율까지만 권한다.
    static let flagshipBudgetShare = 0.5
    /// 이 시각부터 하루 경계(새벽 4시)까지는 디카페인·무카페인을 앞에 둔다(대표님 2026-12-30).
    static let eveningHour = 18
    static let dayStartHour = 4

    private struct Candidate {
        let recommendation: DrinkRecommendation
        let isFlagship: Bool
        /// 저녁에 뒤로 미루는 음료. 늘 마시던 음료는 미루지 않는다.
        let isDeferred: Bool
        let order: Int

        var type: String { recommendation.quick.selection.drink.taxonomy?.type ?? "" }
        var brandID: String { recommendation.quick.brand.id }
    }

    /// - Parameter excluding: 화면에 이미 떠 있는 음료의 `DrinkKey`(즐겨찾기).
    static func recommend(
        profile: TasteProfile, budget: DrinkBudget, catalog: CatalogIndex, excluding: Set<String> = [],
        now: Date, calendar: Calendar = .current
    ) -> [DrinkRecommendation] {
        let avoidsCaffeine = budget.trackedSides.contains(.caffeine) && isEvening(now, calendar: calendar)
        let hidden = Set(excluding.compactMap { DrinkKey.parse($0) }.compactMap { catalog.drink(servingID: $0.servingID)?.id })
        var candidates: [Candidate] = []
        for (order, drink) in catalog.classifiedDrinks.enumerated() where !hidden.contains(drink.id) {
            guard let taxonomy = drink.taxonomy,
                let quick = profile.logged(drink)?.quick ?? QuickDrink(firstServingOf: drink, catalog: catalog),
                budget.allows(quick.selection)
            else { continue }
            let isFlagship = catalog.isFlagship(drink)
            let share = budget.share(quick.selection)
            guard let reason = findReason(
                for: drink, taxonomy: taxonomy, profile: profile, budget: budget,
                isFlagship: isFlagship && share <= flagshipBudgetShare
            ) else { continue }
            let score = tasteScore(drink, taxonomy, profile) + 0.05 * (1 - min(1, share))
            candidates.append(
                Candidate(
                    recommendation: DrinkRecommendation(quick: quick, reason: reason, score: score),
                    isFlagship: isFlagship,
                    isDeferred: avoidsCaffeine && reason != .usual && !taxonomy.isLight(.caffeine),
                    order: order
                )
            )
        }
        return pick(candidates.sorted(by: precedes))
    }

    static func isEvening(_ date: Date, calendar: Calendar) -> Bool {
        let hour = calendar.component(.hour, from: date)
        return hour >= eveningHour || hour < dayStartHour
    }

    private static func tasteScore(_ drink: Drink, _ taxonomy: DrinkTaxonomy, _ profile: TasteProfile) -> Double {
        let kind = max(profile.typeShare(taxonomy), 0.5 * profile.familyShare(taxonomy))
        let flavor = profile.topFlavor(taxonomy)?.share ?? profile.plainShare
        var score = 0.4 * kind
        score += 0.2 * flavor
        score += 0.25 * profile.brandShare(drink)
        score += 0.15 * profile.temperatureShare(drink)
        score += 0.5 * profile.drinkShare(drink)
        return score
    }

    private static func findReason(
        for drink: Drink, taxonomy: DrinkTaxonomy, profile: TasteProfile, budget: DrinkBudget, isFlagship: Bool
    ) -> RecommendationReason? {
        guard profile.logCount >= minimumLogs else {
            return isFlagship ? .flagship : nil
        }
        if let logged = profile.logged(drink), logged.count >= 2 { return .usual }
        if profile.typeShare(taxonomy) >= habitShare { return .type(taxonomy.type) }
        if let flavor = profile.topFlavor(taxonomy), flavor.share >= habitShare { return .flavor(flavor.name) }
        if profile.familyShare(taxonomy) >= habitShare { return .family(taxonomy.family) }
        if budget.trackedSides.allSatisfy(taxonomy.isLight) { return .light }
        return isFlagship ? .flagship : nil
    }

    private static func precedes(_ lhs: Candidate, _ rhs: Candidate) -> Bool {
        if lhs.isDeferred != rhs.isDeferred { return rhs.isDeferred }
        let tiers = (lhs.recommendation.reason.tier, rhs.recommendation.reason.tier)
        if tiers.0 != tiers.1 { return tiers.0 < tiers.1 }
        if lhs.recommendation.score != rhs.recommendation.score { return lhs.recommendation.score > rhs.recommendation.score }
        if lhs.isFlagship != rhs.isFlagship { return lhs.isFlagship }
        return lhs.order < rhs.order
    }

    /// 같은 유형은 하나만, 늘 마시는 음료는 둘까지, 대표 메뉴는 브랜드마다 하나.
    private static func pick(_ sorted: [Candidate]) -> [DrinkRecommendation] {
        var picked: [DrinkRecommendation] = []
        var types = Set<String>()
        var flagshipBrands = Set<String>()
        var usualCount = 0
        for candidate in sorted {
            if types.contains(candidate.type) { continue }
            let reason = candidate.recommendation.reason
            if reason == .usual {
                if usualCount == usualLimit { continue }
                usualCount += 1
            }
            if reason == .flagship, !flagshipBrands.insert(candidate.brandID).inserted { continue }
            types.insert(candidate.type)
            picked.append(candidate.recommendation)
            if picked.count == limit { break }
        }
        return picked
    }
}

extension QuickDrink {
    /// 기록한 적 없는 메뉴는 첫 사이즈·첫 원두로 권한다(목록에 보이는 값과 같다).
    init?(firstServingOf drink: Drink, catalog: CatalogIndex) {
        guard let serving = drink.servings.first else { return nil }
        self.init(servingID: serving.id, variantLabel: serving.caffeineVariants.first?.label, catalog: catalog)
    }

    init?(servingID: String, variantLabel: String?, catalog: CatalogIndex) {
        self.init(key: DrinkKey.make(servingID: servingID, variantLabel: variantLabel), catalog: catalog)
    }
}
