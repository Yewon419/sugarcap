import Foundation

/// "더 가벼운 선택" 한 줄(`docs/TAXONOMY.md` §5).
struct LighterAlternative: Identifiable {
    let base: QuickDrink
    let quick: QuickDrink
    let side: CupSide
    /// 한 잔에 줄어드는 양. 원래 음료가 추정값이면 nil(게시값이 아닌 숫자로 아낀 양을 말하지 않는다).
    let saved: Double?

    var id: String { "\(base.key)>\(quick.key)" }
}

enum LighterAlternatives {
    static let limit = 2
    static let minimumSavedSugarG = 5.0
    static let minimumSavedShare = 0.2
    /// 비율로는 20%가 넘어도 이만큼도 안 줄면 권하지 않는다(7 g → 5 g, 대표님 2026-12-30).
    static let sugarFloorG = 3.0

    /// 작을수록 먼저. 같은 단계 안에서는 같은 온도 → 같은 맛 → 낮은 값 순이다.
    private struct Rank: Comparable {
        let tier: Int
        let otherTemperature: Bool
        let otherFlavor: Bool
        let amount: Double
        let order: Int

        static func < (lhs: Rank, rhs: Rank) -> Bool {
            if lhs.tier != rhs.tier { return lhs.tier < rhs.tier }
            if lhs.otherTemperature != rhs.otherTemperature { return rhs.otherTemperature }
            if lhs.otherFlavor != rhs.otherFlavor { return rhs.otherFlavor }
            if lhs.amount != rhs.amount { return lhs.amount < rhs.amount }
            return lhs.order < rhs.order
        }
    }

    /// 두 번 이상 기록한 음료를 자주 마신 순서로 훑어, 오늘 남은 양 안에 드는 대안을 최대 `limit`개.
    /// - Parameter picks: 위 "지금 어울리는 음료"에 나온 음료. 대안이 그중 하나면 다시 보여 주지 않는다.
    static func forHabits(
        profile: TasteProfile, side: CupSide, budget: DrinkBudget, catalog: CatalogIndex, picks: [DrinkRecommendation]
    ) -> [LighterAlternative] {
        var found: [LighterAlternative] = []
        var seen = Set(picks.map(\.quick.selection.drink.id))
        for logged in profile.drinks where logged.count >= 2 {
            guard let alternative = find(for: logged.quick, side: side, catalog: catalog, accepting: budget.allows),
                seen.insert(alternative.quick.selection.drink.id).inserted
            else { continue }
            found.append(alternative)
            if found.count == limit { break }
        }
        return found
    }

    /// 이 음료 대신 마실 만한 더 가벼운 음료 하나.
    static func find(
        for base: QuickDrink, side: CupSide, catalog: CatalogIndex, accepting: (ServingSelection) -> Bool
    ) -> LighterAlternative? {
        guard let taxonomy = base.selection.drink.taxonomy, let amount = base.selection.amount(side), amount > 0 else { return nil }
        var best: (rank: Rank, quick: QuickDrink, amount: Double)?
        for (order, drink) in catalog.classifiedDrinks.enumerated() {
            guard let other = drink.taxonomy,
                let tier = findTier(of: drink, other, for: base.selection.drink, taxonomy),
                tier <= (best?.rank.tier ?? .max),
                let quick = comparable(drink, to: base.selection.serving, catalog: catalog),
                let lighter = quick.selection.publishedAmount(side),
                isLighter(lighter, than: amount, side: side),
                !raisesOtherSide(quick.selection, over: base.selection, side: side.other),
                accepting(quick.selection)
            else { continue }
            let rank = Rank(
                tier: tier,
                otherTemperature: !sharesTemperature(drink, base.selection.drink),
                otherFlavor: !sharesFlavor(other, taxonomy),
                amount: sameVolumeAmount(lighter, quick.selection.serving, base.selection.serving),
                order: order
            )
            if let current = best, !(rank < current.rank) { continue }
            best = (rank, quick, lighter)
        }
        guard let best else { return nil }
        let isPublished = base.selection.publishedAmount(side) != nil
        return LighterAlternative(base: base, quick: best.quick, side: side, saved: isPublished ? amount - best.amount : nil)
    }

    /// 0 디카페인·제로 짝 → 1 같은 브랜드 같은 유형 → 2 같은 브랜드 비슷한 유형 → 3 다른 브랜드 같은 유형.
    /// 이름이 같은 메뉴의 HOT/ICED는 대안이 아니다.
    private static func findTier(
        of drink: Drink, _ other: DrinkTaxonomy, for base: Drink, _ taxonomy: DrinkTaxonomy
    ) -> Int? {
        let isSameBrand = drink.brandId == base.brandId
        if isSameBrand, drink.name == base.name { return nil }
        if other.decafOf == base.id || other.zeroOf == base.id { return 0 }
        if other.type == taxonomy.type { return isSameBrand ? 1 : 3 }
        let sharedFlavors = Set(other.flavors ?? []).intersection(taxonomy.flavors ?? [])
        return isSameBrand && other.family == taxonomy.family && !sharedFlavors.isEmpty ? 2 : nil
    }

    /// 용량이 가장 가까운 사이즈, 용량이 없으면 같은 사이즈 이름, 그것도 없으면 첫 사이즈.
    private static func comparable(_ drink: Drink, to base: Serving, catalog: CatalogIndex) -> QuickDrink? {
        var serving = drink.servings.first { $0.sizeLabel == base.sizeLabel } ?? drink.servings.first
        if let volume = base.volumeMl {
            let sized = drink.servings.compactMap { item in item.volumeMl.map { (serving: item, gap: abs($0 - volume)) } }
            serving = sized.min { $0.gap < $1.gap }?.serving ?? serving
        }
        guard let serving else { return nil }
        return QuickDrink(servingID: serving.id, variantLabel: serving.caffeineVariants.first?.label, catalog: catalog)
    }

    private static func isLighter(_ amount: Double, than base: Double, side: CupSide) -> Bool {
        let saved = base - amount
        guard side != .sugar || saved >= sugarFloorG else { return false }
        return saved >= base * minimumSavedShare || (side == .sugar && saved >= minimumSavedSugarG)
    }

    /// 당을 줄이려다 카페인이 훌쩍 느는(또는 그 반대) 대안은 뺀다. 한쪽이라도 미공개면 알 수 없으니 막지 않는다.
    private static func raisesOtherSide(_ selection: ServingSelection, over base: ServingSelection, side: CupSide) -> Bool {
        guard let before = base.amount(side), let after = selection.amount(side) else { return false }
        let minimumRise: Double = side == .sugar ? 5 : 20
        return after - before >= minimumRise && after >= before * 1.2
    }

    private static func sharesTemperature(_ lhs: Drink, _ rhs: Drink) -> Bool {
        lhs.temperature == rhs.temperature || lhs.temperature == .both || rhs.temperature == .both
    }

    private static func sharesFlavor(_ lhs: DrinkTaxonomy, _ rhs: DrinkTaxonomy) -> Bool {
        let left = Set(lhs.flavors ?? [])
        let right = Set(rhs.flavors ?? [])
        return left.isEmpty && right.isEmpty || !left.isDisjoint(with: right)
    }

    /// 둘 다 용량이 있으면 원래 잔 용량으로 맞춘 값(100ml당 값 비교와 같은 순서), 아니면 한 잔 값.
    private static func sameVolumeAmount(_ amount: Double, _ serving: Serving, _ base: Serving) -> Double {
        guard let baseVolume = base.volumeMl, let volume = serving.volumeMl, volume > 0 else { return amount }
        return amount / Double(volume) * Double(baseVolume)
    }
}
