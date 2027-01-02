import Foundation

/// 오늘 더 마셔도 되는 양. 추천은 이 안에서만 고른다(SPEC §9.13).
struct DrinkBudget {
    let totals: DayTotals
    let limits: DailyLimits
    /// 설정 "기록할 것"에서 켠 면. 끈 면은 보지 않는다.
    let trackedSides: [CupSide]

    /// 켠 면 모두 게시값이 있고 남은 양을 넘지 않는다. 남은 양이 없어도 무가당·제로·디카페인은 흔적량까지 받는다.
    func allows(_ selection: ServingSelection) -> Bool {
        trackedSides.allSatisfy { side in
            guard let amount = selection.publishedAmount(side) else { return false }
            if amount <= side.remaining(totals) { return true }
            return amount <= side.traceAmount && selection.drink.taxonomy?.isLight(side) == true
        }
    }

    /// 켠 면 중 하루 기준에서 가장 크게 차지하는 비율.
    func share(_ selection: ServingSelection) -> Double {
        trackedSides.compactMap { side -> Double? in
            let limit = side.limit(limits)
            guard limit > 0, let amount = selection.publishedAmount(side) else { return nil }
            return amount / limit
        }.max() ?? 0
    }
}

extension CupSide {
    /// 블랙 음료에 게시된 0에 가까운 값(당 0.1 g, 디카페인 1~12 mg)을 0으로 보는 선.
    fileprivate var traceAmount: Double {
        switch self {
        case .sugar: return 1
        case .caffeine: return 15
        }
    }
}

extension DrinkTaxonomy {
    func isLight(_ side: CupSide) -> Bool {
        switch side {
        case .sugar: return sweetness == "unsweetened" || sweetness == "zero"
        case .caffeine: return caffeineSource == "decaf" || caffeineSource == "none"
        }
    }
}

extension ServingSelection {
    /// 브랜드가 게시한 값만. 미공개·추정값·위가 열린 카페인 구간("201mg 이상")은 nil이다.
    func publishedAmount(_ side: CupSide) -> Double? {
        if serving.isEstimated(side) { return nil }
        if side == .caffeine, let range = serving.caffeineRange, range.maxMg == nil { return nil }
        return amount(side)
    }
}
