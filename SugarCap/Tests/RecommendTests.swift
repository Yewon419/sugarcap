import XCTest
#if canImport(UIKit)
import UIKit
#endif

@testable import SugarCap

/// 실제 한국 카탈로그로 추천 규칙을 검증한다(목 없음, SPEC §9.13·`docs/TAXONOMY.md` §5).
final class RecommendTests: XCTestCase {
    private var calendar: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Asia/Seoul")!
        return calendar
    }

    private func index() throws -> CatalogIndex {
        CatalogIndex(catalog: try CatalogStore.loadBundled(.kr, from: Bundle(for: Self.self)))
    }

    private func date(daysAgo: Int = 0, hour: Int) throws -> Date {
        let base = try XCTUnwrap(calendar.date(from: DateComponents(year: 2026, month: 12, day: 30, hour: hour)))
        return try XCTUnwrap(calendar.date(byAdding: .day, value: -daysAgo, to: base))
    }

    private func quick(_ brandID: String, _ name: String, in catalog: CatalogIndex) throws -> QuickDrink {
        let drink = try XCTUnwrap(catalog.drinks(brandID: brandID).first { $0.name == name }, "\(brandID) \(name) 없음")
        return try XCTUnwrap(QuickDrink(firstServingOf: drink, catalog: catalog))
    }

    private func logs(_ quick: QuickDrink, daysAgo: [Int], hour: Int) throws -> [DrinkLog] {
        try daysAgo.map { DrinkLog(key: quick.key, loggedAt: try date(daysAgo: $0, hour: hour)) }
    }

    private func budget(leftSugarG: Double, leftCaffeineMg: Double, sides: [CupSide] = CupSide.allCases) -> DrinkBudget {
        let limits = DailyLimits.default
        let used = Consumption(sugarG: limits.sugarG - leftSugarG, caffeineMg: limits.caffeineMg - leftCaffeineMg)
        return DrinkBudget(totals: DayMath.totals([used], limits: limits), limits: limits, trackedSides: sides)
    }

    // MARK: - 분류 읽기

    func testTaxonomyDecodesForKoreanCafesOnly() throws {
        let catalog = try index()
        XCTAssertGreaterThan(catalog.classifiedDrinks.count, 1_900)
        XCTAssertFalse(catalog.classifiedDrinks.contains { $0.brandId == CatalogIndex.convenienceStoreID })

        let decaf = try XCTUnwrap(catalog.classifiedDrinks.first { $0.taxonomy?.decafOf != nil })
        XCTAssertEqual(decaf.taxonomy?.caffeineSource, "decaf")

        let us = CatalogIndex(catalog: try CatalogStore.loadBundled(.us, from: Bundle(for: Self.self)))
        XCTAssertTrue(us.classifiedDrinks.isEmpty)
    }

    // MARK: - 취향

    func testRecentAndNearbyHourLogsWeighMore() throws {
        let now = try date(hour: 9)
        let today = TasteProfile.weight(loggedAt: now, now: now, calendar: calendar)
        let twoWeeks = TasteProfile.weight(loggedAt: try date(daysAgo: 14, hour: 9), now: now, calendar: calendar)
        let evening = TasteProfile.weight(loggedAt: try date(daysAgo: 14, hour: 20), now: now, calendar: calendar)

        XCTAssertEqual(today, 1, accuracy: 1e-9)
        XCTAssertEqual(twoWeeks, 0.5, accuracy: 1e-9)
        XCTAssertLessThan(evening, twoWeeks)
        // 자정을 넘는 시각 차이도 짧은 쪽으로 잰다.
        let late = TasteProfile.weight(loggedAt: try date(daysAgo: 1, hour: 23), now: try date(hour: 1), calendar: calendar)
        XCTAssertGreaterThan(late, 0.9)
    }

    func testProfileIgnoresUnknownKeysAndKeepsUsualDrink() throws {
        let catalog = try index()
        let americano = try quick("starbucks", "아이스 카페 아메리카노", in: catalog)
        let all = try logs(americano, daysAgo: [0, 1, 2], hour: 9) + [DrinkLog(key: "없는메뉴|", loggedAt: try date(hour: 9))]
        let profile = TasteProfile(logs: all, catalog: catalog, now: try date(hour: 9), calendar: calendar)

        XCTAssertEqual(profile.logCount, 3)
        XCTAssertEqual(profile.drinks.first?.quick.key, americano.key)
        XCTAssertEqual(profile.drinkShare(americano.selection.drink), 1, accuracy: 1e-9)
    }

    // MARK: - 지금 어울리는 음료

    func testEveryPersonaStaysInsideBudgetWithDistinctTypes() throws {
        let catalog = try index()
        for persona in try personas(catalog) {
            let picks = recommend(persona, catalog)
            XCTAssertFalse(picks.isEmpty, persona.name)
            XCTAssertLessThanOrEqual(picks.count, DrinkRecommender.limit, persona.name)
            for pick in picks {
                XCTAssertTrue(persona.budget.allows(pick.quick.selection), "\(persona.name): \(pick.quick.name)")
            }
            let types = picks.compactMap { $0.quick.selection.drink.taxonomy?.type }
            XCTAssertEqual(Set(types).count, picks.count, persona.name)
            XCTAssertLessThanOrEqual(picks.filter { $0.reason == .usual }.count, DrinkRecommender.usualLimit, persona.name)
        }
    }

    func testUsualDrinkComesFirstAndFavoritesAreHidden() throws {
        let catalog = try index()
        let americano = try quick("starbucks", "아이스 카페 아메리카노", in: catalog)
        let now = try date(hour: 9)
        let profile = TasteProfile(
            logs: try logs(americano, daysAgo: [0, 1, 2, 3], hour: 9), catalog: catalog, now: now, calendar: calendar
        )
        let full = budget(leftSugarG: 50, leftCaffeineMg: 400)

        let picks = DrinkRecommender.recommend(profile: profile, budget: full, catalog: catalog, now: now, calendar: calendar)
        XCTAssertEqual(picks.first?.quick.key, americano.key)
        XCTAssertEqual(picks.first?.reason, .usual)

        let hidden = DrinkRecommender.recommend(
            profile: profile, budget: full, catalog: catalog, excluding: [americano.key], now: now, calendar: calendar
        )
        XCTAssertFalse(hidden.isEmpty)
        XCTAssertFalse(hidden.contains { $0.quick.key == americano.key })
    }

    func testNothingLeftLeavesOnlyLightDrinks() throws {
        let catalog = try index()
        let frappuccino = try quick("starbucks", "자바 칩 프라푸치노", in: catalog)
        let profile = TasteProfile(
            logs: try logs(frappuccino, daysAgo: [0, 1, 2, 3], hour: 15), catalog: catalog, now: try date(hour: 20), calendar: calendar
        )
        let picks = DrinkRecommender.recommend(
            profile: profile, budget: budget(leftSugarG: 0, leftCaffeineMg: 0), catalog: catalog,
            now: try date(hour: 20), calendar: calendar
        )
        XCTAssertFalse(picks.isEmpty)
        for pick in picks {
            let taxonomy = try XCTUnwrap(pick.quick.selection.drink.taxonomy)
            XCTAssertTrue(CupSide.allCases.allSatisfy(taxonomy.isLight), pick.quick.name)
            XCTAssertLessThanOrEqual(try XCTUnwrap(pick.quick.selection.sugarG), 1, pick.quick.name)
        }
    }

    func testNewUserGetsModestFlagshipsFromDifferentBrands() throws {
        let catalog = try index()
        let profile = TasteProfile(logs: [], catalog: catalog, now: try date(hour: 12), calendar: calendar)
        let full = budget(leftSugarG: 50, leftCaffeineMg: 400)
        let picks = DrinkRecommender.recommend(profile: profile, budget: full, catalog: catalog, now: try date(hour: 12), calendar: calendar)

        XCTAssertEqual(picks.count, DrinkRecommender.limit)
        XCTAssertTrue(picks.allSatisfy { $0.reason == .flagship })
        XCTAssertEqual(Set(picks.map(\.quick.brand.id)).count, picks.count)
        XCTAssertTrue(picks.allSatisfy { full.share($0.quick.selection) <= DrinkRecommender.flagshipBudgetShare })
    }

    func testEveningStartsAtSixAndEndsAtFour() throws {
        for (hour, expected) in [(3, true), (4, false), (17, false), (18, true), (23, true)] {
            XCTAssertEqual(DrinkRecommender.isEvening(try date(hour: hour), calendar: calendar), expected, "\(hour)시")
        }
    }

    /// 저녁엔 늘 마시던 음료 말고는 디카페인·무카페인만 앞에 온다. 카페인을 기록하지 않으면 낮과 같다.
    func testEveningPutsCaffeineFreeDrinksFirst() throws {
        let catalog = try index()
        let latte = try quick("starbucks", "아이스 카페 라떼", in: catalog)
        let profile = TasteProfile(
            logs: try logs(latte, daysAgo: [0, 1, 2, 3], hour: 18), catalog: catalog, now: try date(hour: 18), calendar: calendar
        )
        func picks(hour: Int, sides: [CupSide]) throws -> [DrinkRecommendation] {
            DrinkRecommender.recommend(
                profile: profile, budget: budget(leftSugarG: 50, leftCaffeineMg: 400, sides: sides), catalog: catalog,
                now: try date(hour: hour), calendar: calendar
            )
        }
        func isCaffeineFree(_ pick: DrinkRecommendation) -> Bool {
            pick.quick.selection.drink.taxonomy?.isLight(.caffeine) == true
        }

        let evening = try picks(hour: 18, sides: CupSide.allCases)
        XCTAssertEqual(evening.count, DrinkRecommender.limit)
        XCTAssertTrue(evening.contains { $0.quick.key == latte.key }, "늘 마시던 음료가 빠짐")
        XCTAssertTrue(evening.allSatisfy { $0.reason == .usual || isCaffeineFree($0) })

        let afternoon = try picks(hour: 17, sides: CupSide.allCases)
        XCTAssertFalse(afternoon.allSatisfy { $0.reason == .usual || isCaffeineFree($0) })
        XCTAssertEqual(try picks(hour: 18, sides: [.sugar]).map(\.id), try picks(hour: 17, sides: [.sugar]).map(\.id))
    }

    func testUntrackedSideIsIgnored() throws {
        let catalog = try index()
        let americano = try quick("starbucks", "아이스 카페 아메리카노", in: catalog)
        XCTAssertFalse(budget(leftSugarG: 50, leftCaffeineMg: 0).allows(americano.selection))
        XCTAssertTrue(budget(leftSugarG: 50, leftCaffeineMg: 0, sides: [.sugar]).allows(americano.selection))
    }

    // MARK: - 더 가벼운 선택

    /// 분류된 메뉴 전부를 돌려 규칙을 어기는 대안이 하나도 없는지, 충분히 많은 메뉴에 대안이 나오는지 본다.
    func testAlternativesFollowTheRulesAcrossTheCatalog() throws {
        let catalog = try index()
        for (side, minimum) in [(CupSide.sugar, 0.0), (.caffeine, 50.0)] {
            var bases = 0
            var found = 0
            for drink in catalog.classifiedDrinks {
                let base = try XCTUnwrap(QuickDrink(firstServingOf: drink, catalog: catalog))
                guard let amount = base.selection.amount(side), amount >= minimum else { continue }
                let isCounted = side == .caffeine || amount >= 10
                if isCounted { bases += 1 }
                guard let alternative = LighterAlternatives.find(for: base, side: side, catalog: catalog, accepting: { _ in true })
                else { continue }
                if isCounted { found += 1 }
                let lighter = try XCTUnwrap(alternative.quick.selection.publishedAmount(side), alternative.id)
                let saved = amount - lighter
                XCTAssertTrue(saved >= amount * 0.2 || (side == .sugar && saved >= 5), alternative.id)
                XCTAssertTrue(side == .caffeine || saved >= 3, alternative.id)
                XCTAssertFalse(alternative.quick.brand == base.brand && alternative.quick.name == base.name, alternative.id)
                let temperatures = [drink.temperature, alternative.quick.selection.drink.temperature]
                XCTAssertTrue(temperatures[0] == temperatures[1] || temperatures.contains(.both), alternative.id)
                XCTAssertEqual(alternative.saved == nil, base.selection.publishedAmount(side) == nil, alternative.id)
                if let before = base.selection.amount(side.other), let after = alternative.quick.selection.amount(side.other) {
                    let rise = side == .sugar ? 20.0 : 5.0
                    XCTAssertFalse(after - before >= rise && after >= before * 1.2, alternative.id)
                }
            }
            print("[추천] \(side.rawValue) 대안 \(found)/\(bases)")
            XCTAssertGreaterThan(Double(found) / Double(bases), 0.85, side.rawValue)
        }
    }

    func testDecafPairComesFirstForCaffeine() throws {
        let catalog = try index()
        let pairs = Dictionary(grouping: catalog.classifiedDrinks.filter { $0.taxonomy?.decafOf != nil }) { $0.taxonomy?.decafOf ?? "" }
        var checked = 0
        for drink in catalog.classifiedDrinks {
            guard let decafs = pairs[drink.id] else { continue }
            let base = try XCTUnwrap(QuickDrink(firstServingOf: drink, catalog: catalog))
            guard let alternative = LighterAlternatives.find(for: base, side: .caffeine, catalog: catalog, accepting: { _ in true }),
                decafs.contains(where: { $0.id == alternative.quick.selection.drink.id })
            else { continue }
            checked += 1
        }
        XCTAssertGreaterThan(checked, 100)
    }

    func testHabitAlternativesFitTheBudget() throws {
        let catalog = try index()
        for persona in try personas(catalog) {
            let profile = TasteProfile(logs: persona.logs, catalog: catalog, now: persona.now, calendar: calendar)
            let picks = recommend(persona, catalog)
            for side in persona.budget.trackedSides {
                let found = LighterAlternatives.forHabits(
                    profile: profile, side: side, budget: persona.budget, catalog: catalog, picks: picks)
                XCTAssertLessThanOrEqual(found.count, LighterAlternatives.limit)
                XCTAssertTrue(found.allSatisfy { persona.budget.allows($0.quick.selection) }, persona.name)
            }
        }
    }

    /// 위에 추천으로 나온 음료는 "더 가벼운 선택"에 다시 나오지 않는다(대표님 2026-12-30).
    func testHabitAlternativesSkipDrinksAlreadyRecommended() throws {
        let catalog = try index()
        var skipped = 0
        for persona in try personas(catalog) {
            let profile = TasteProfile(logs: persona.logs, catalog: catalog, now: persona.now, calendar: calendar)
            for side in persona.budget.trackedSides {
                let before = LighterAlternatives.forHabits(
                    profile: profile, side: side, budget: persona.budget, catalog: catalog, picks: [])
                for item in before {
                    let pick = DrinkRecommendation(quick: item.quick, reason: .usual, score: 1)
                    let after = LighterAlternatives.forHabits(
                        profile: profile, side: side, budget: persona.budget, catalog: catalog, picks: [pick])
                    XCTAssertFalse(after.contains { $0.quick.selection.drink.id == item.quick.selection.drink.id }, persona.name)
                    skipped += 1
                }
            }
        }
        XCTAssertGreaterThan(skipped, 0)
    }

    // MARK: - 결과표

    private struct Persona {
        let name: String
        let logs: [DrinkLog]
        let budget: DrinkBudget
        let now: Date
    }

    private func personas(_ catalog: CatalogIndex) throws -> [Persona] {
        let americano = try quick("starbucks", "아이스 카페 아메리카노", in: catalog)
        let latte = try quick("starbucks", "아이스 카페 라떼", in: catalog)
        let dolce = try quick("starbucks", "아이스 스타벅스 돌체 라떼", in: catalog)
        let frappuccino = try quick("starbucks", "자바 칩 프라푸치노", in: catalog)
        let milkTea = try quick("gongcha", "블랙 밀크티 + 펄", in: catalog)
        let coffee = try logs(americano, daysAgo: Array(0..<8), hour: 9) + logs(latte, daysAgo: [1, 4, 6], hour: 15)
        let sweet = try logs(dolce, daysAgo: [0, 2, 5], hour: 14) + logs(frappuccino, daysAgo: [1, 3], hour: 15)
        return [
            Persona(name: "커피 오전", logs: coffee, budget: budget(leftSugarG: 50, leftCaffeineMg: 400), now: try date(hour: 9)),
            Persona(name: "단 음료 오후", logs: sweet, budget: budget(leftSugarG: 30, leftCaffeineMg: 300), now: try date(hour: 15)),
            Persona(name: "단 음료 당 0", logs: sweet, budget: budget(leftSugarG: 0, leftCaffeineMg: 200), now: try date(hour: 20)),
            Persona(name: "둘 다 0", logs: coffee, budget: budget(leftSugarG: 0, leftCaffeineMg: 0), now: try date(hour: 20)),
            Persona(
                name: "당만 기록", logs: try logs(milkTea, daysAgo: [0, 1, 2, 3], hour: 15),
                budget: budget(leftSugarG: 40, leftCaffeineMg: 400, sides: [.sugar]), now: try date(hour: 15)
            ),
            Persona(name: "신규", logs: [], budget: budget(leftSugarG: 50, leftCaffeineMg: 400), now: try date(hour: 12)),
        ]
    }

    private func recommend(_ persona: Persona, _ catalog: CatalogIndex) -> [DrinkRecommendation] {
        let profile = TasteProfile(logs: persona.logs, catalog: catalog, now: persona.now, calendar: calendar)
        return DrinkRecommender.recommend(profile: profile, budget: persona.budget, catalog: catalog, now: persona.now, calendar: calendar)
    }

    /// CI 로그에서 사람이 읽는 표. 메뉴가 매주 바뀌므로 이름은 단정하지 않는다.
    func testPrintPersonaTable() throws {
        let catalog = try index()
        for persona in try personas(catalog) {
            print("[추천] ## \(persona.name)")
            let picks = recommend(persona, catalog)
            for pick in picks {
                print("[추천] \(pick.reason) | \(line(pick.quick))")
            }
            let profile = TasteProfile(logs: persona.logs, catalog: catalog, now: persona.now, calendar: calendar)
            for side in persona.budget.trackedSides {
                let found = LighterAlternatives.forHabits(
                    profile: profile, side: side, budget: persona.budget, catalog: catalog, picks: picks)
                for item in found {
                    print("[추천] 대안 \(side.rawValue) \(line(item.base)) → \(line(item.quick))")
                }
            }
        }
    }

    private func line(_ quick: QuickDrink) -> String {
        "\(quick.meta) \(quick.name) 당 \(Amount.text(quick.selection.sugarG, unit: "g")) 카페인 \(Amount.text(quick.selection.caffeineMg, unit: "mg"))"
    }

    // MARK: - 화면 문구·사진

    func testLongNamesBreakBetweenWords() {
        XCTAssertEqual(TitleLines.balanced("아이스 스타벅스 돌체 라떼"), "아이스 스타벅스\n돌체 라떼")
        XCTAssertEqual(TitleLines.balanced("디카페인 빽사이즈 아메리카노"), "디카페인 빽사이즈\n아메리카노")
        XCTAssertEqual(TitleLines.balanced("블랙 밀크티 + 펄"), "블랙 밀크티\n+ 펄")
        XCTAssertEqual(TitleLines.balanced("짱구는 못말려 청포도맛(PET 병)"), "짱구는 못말려\n청포도맛(PET 병)")
        XCTAssertNil(TitleLines.balanced("카페라떼"))
    }

    func testEveryTypeFamilyAndFlavorInCatalogHasAName() throws {
        for drink in try index().classifiedDrinks {
            guard let taxonomy = drink.taxonomy, taxonomy.type != "other" else { continue }
            XCTAssertNotNil(RecommendationText.typeName(taxonomy.type), taxonomy.type)
            XCTAssertNotNil(RecommendationText.familyName(taxonomy.family) ?? (taxonomy.family == "other" ? "" : nil), taxonomy.family)
            for flavor in taxonomy.flavors ?? [] {
                XCTAssertNotNil(RecommendationText.flavorName(flavor), flavor)
            }
        }
    }

    func testPhotoMatchesTheDrink() throws {
        let catalog = try index()
        let americano = try quick("starbucks", "아이스 카페 아메리카노", in: catalog).selection.drink
        XCTAssertEqual(RecommendPhoto.card(for: americano), .coldBrew)
        XCTAssertEqual(RecommendPhoto.lead(for: americano, side: .caffeine), .leadAmericano)
        XCTAssertEqual(RecommendPhoto.lead(for: americano, side: .sugar), .leadAmericanoLight)
        let ade = try quick("mega", "자몽에이드", in: catalog).selection.drink
        XCTAssertEqual(RecommendPhoto.lead(for: ade, side: .caffeine), .leadGrapefruitAde)

        func card(_ id: String) throws -> RecommendPhoto? {
            RecommendPhoto.card(for: try XCTUnwrap(catalog.classifiedDrinks.first { $0.id == id }, id))
        }
        XCTAssertEqual(try card("gongcha:타로-밀크티-+-펄:hot"), .taroMilkTea)
        XCTAssertEqual(try card("gongcha:타로-밀크티-+-펄:iced"), .taroMilkTea)
        XCTAssertNil(try card("gongcha:타로-밀크티:iced"))
        XCTAssertEqual(try card("starbucks:아이스-카푸치노:iced"), .icedCappuccino)
        XCTAssertEqual(try card("mega:카푸치노:hot"), .hotLatte)
        XCTAssertEqual(try card("oozy:홍시카푸치노:both"), .icedLatte)
        XCTAssertEqual(try card("mega:제로-부스트-에이드:iced"), .lemonAde)

        for drink in catalog.classifiedDrinks where drink.temperature == .hot {
            XCTAssertTrue([nil, .hotLatte, .hotAmericano, .taroMilkTea].contains(RecommendPhoto.card(for: drink)), "\(drink.name)에 차가운 음료 사진")
        }
    }

    #if canImport(UIKit)
    func testEveryPhotoIsInTheAssetCatalog() {
        for photo in RecommendPhoto.allCases {
            XCTAssertNotNil(UIImage(named: photo.assetName, in: .main, with: nil), "\(photo.assetName) 에셋 없음")
        }
    }
    #endif
}
