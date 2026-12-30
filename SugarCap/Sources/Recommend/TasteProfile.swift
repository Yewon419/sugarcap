import Foundation

/// 추천이 읽는 기록 한 건. 직접 입력(카탈로그에 없는 음료)은 넣지 않는다.
struct DrinkLog {
    /// `DrinkKey.make`.
    let key: String
    let loggedAt: Date
}

/// 기록에서 뽑은 취향(SPEC §9.13). 최근 기록과 지금과 비슷한 시간대의 기록이 더 무겁다.
/// 비율은 전부 "가중치를 준 기록 중 그 특징을 가진 몫"(0...1)이다.
struct TasteProfile {
    struct LoggedDrink {
        /// 이 음료를 가장 자주 기록한 사이즈·원두.
        let quick: QuickDrink
        let count: Int
        let weight: Double
    }

    static let halfLifeDays = 14.0
    static let nearbyHours = 3.0
    static let otherTimeWeight = 0.4

    /// 취향을 셀 수 있는(분류가 붙은) 기록 수.
    let logCount: Int
    /// 무거운 음료부터.
    let drinks: [LoggedDrink]

    private let total: Double
    private let families: [String: Double]
    private let types: [String: Double]
    private let flavors: [String: Double]
    private let plain: Double
    private let brands: [String: Double]
    private let temperatures: [Drink.Temperature: Double]
    private let drinksByID: [String: LoggedDrink]

    init(logs: [DrinkLog], catalog: CatalogIndex, now: Date, calendar: Calendar = .current) {
        var logCount = 0
        var total = 0.0
        var plain = 0.0
        var families: [String: Double] = [:]
        var types: [String: Double] = [:]
        var flavors: [String: Double] = [:]
        var brands: [String: Double] = [:]
        var temperatures: [Drink.Temperature: Double] = [:]
        var quickByKey: [String: QuickDrink] = [:]
        var keyWeights: [String: [String: Double]] = [:]
        var counts: [String: Int] = [:]

        for log in logs {
            guard let quick = quickByKey[log.key] ?? QuickDrink(key: log.key, catalog: catalog),
                let taxonomy = quick.selection.drink.taxonomy
            else { continue }
            quickByKey[log.key] = quick
            let drink = quick.selection.drink
            let weight = Self.weight(loggedAt: log.loggedAt, now: now, calendar: calendar)

            logCount += 1
            total += weight
            families[taxonomy.family, default: 0] += weight
            types[taxonomy.type, default: 0] += weight
            brands[drink.brandId, default: 0] += weight
            temperatures[drink.temperature, default: 0] += weight
            let tags = taxonomy.flavors ?? []
            if tags.isEmpty { plain += weight }
            for flavor in tags { flavors[flavor, default: 0] += weight }
            keyWeights[drink.id, default: [:]][log.key, default: 0] += weight
            counts[drink.id, default: 0] += 1
        }

        var drinksByID: [String: LoggedDrink] = [:]
        for (drinkID, weights) in keyWeights {
            guard let usual = weights.max(by: { ($0.value, $1.key) < ($1.value, $0.key) }),
                let quick = quickByKey[usual.key]
            else { continue }
            drinksByID[drinkID] = LoggedDrink(
                quick: quick, count: counts[drinkID] ?? 0, weight: weights.values.reduce(0, +)
            )
        }

        self.logCount = logCount
        self.total = total
        self.plain = plain
        self.families = families
        self.types = types
        self.flavors = flavors
        self.brands = brands
        self.temperatures = temperatures
        self.drinksByID = drinksByID
        self.drinks = drinksByID.values.sorted {
            $0.weight == $1.weight ? $0.quick.key < $1.quick.key : $0.weight > $1.weight
        }
    }

    func logged(_ drink: Drink) -> LoggedDrink? { drinksByID[drink.id] }

    func drinkShare(_ drink: Drink) -> Double { share(drinksByID[drink.id]?.weight) }
    func familyShare(_ taxonomy: DrinkTaxonomy) -> Double { share(families[taxonomy.family]) }
    func typeShare(_ taxonomy: DrinkTaxonomy) -> Double { share(types[taxonomy.type]) }
    func brandShare(_ drink: Drink) -> Double { share(brands[drink.brandId]) }

    /// 맛 태그 중 가장 자주 마신 맛. 맛 태그가 없는 음료는 nil.
    func topFlavor(_ taxonomy: DrinkTaxonomy) -> (name: String, share: Double)? {
        (taxonomy.flavors ?? []).map { (name: $0, share: share(flavors[$0])) }.max { $0.share < $1.share }
    }

    /// 맛 태그가 없는 음료를 마신 비율.
    var plainShare: Double { share(plain) }

    /// 온도를 구분하지 않은 메뉴(`both`)는 어느 쪽으로도 절반만 친다.
    func temperatureShare(_ drink: Drink) -> Double {
        guard drink.temperature != .both else { return 0.5 }
        return share(temperatures[drink.temperature]) + 0.5 * share(temperatures[.both])
    }

    private func share(_ weight: Double?) -> Double {
        total > 0 ? (weight ?? 0) / total : 0
    }

    /// 2주마다 절반으로 줄고, 지금과 3시간 넘게 떨어진 시각의 기록은 덜 친다.
    static func weight(loggedAt: Date, now: Date, calendar: Calendar) -> Double {
        let days = max(0, now.timeIntervalSince(loggedAt) / 86_400)
        let gap = abs(hour(loggedAt, calendar) - hour(now, calendar))
        let isNearby = min(gap, 24 - gap) <= nearbyHours
        return pow(0.5, days / halfLifeDays) * (isNearby ? 1 : otherTimeWeight)
    }

    private static func hour(_ date: Date, _ calendar: Calendar) -> Double {
        let parts = calendar.dateComponents([.hour, .minute], from: date)
        return Double(parts.hour ?? 0) + Double(parts.minute ?? 0) / 60
    }
}
