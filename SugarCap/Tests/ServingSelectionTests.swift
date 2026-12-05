import XCTest

@testable import SugarCap

/// 실제 카탈로그의 메뉴로 패널 선택 → 기록 스냅샷까지 검증한다(목 없음).
final class ServingSelectionTests: XCTestCase {
    private func catalog() throws -> Catalog {
        try CatalogStore.loadBundled(.kr, from: Bundle(for: Self.self))
    }

    private func firstDrink(in catalog: Catalog, where predicate: (Drink) -> Bool) throws -> Drink {
        try XCTUnwrap(catalog.drinks.first(where: predicate), "조건에 맞는 메뉴가 카탈로그에 없음")
    }

    func testQuantityMultipliesBothValuesIntoTheSnapshot() throws {
        let drink = try firstDrink(in: catalog()) {
            $0.servings[0].sugarG != nil && $0.servings[0].caffeineMg != nil
                && $0.servings[0].caffeineVariants.isEmpty
        }
        let serving = drink.servings[0]

        var selection = ServingSelection(drink: drink)
        selection.quantity = 3
        let entry = selection.makeEntry(brandName: "브랜드", at: Date(timeIntervalSince1970: 0))

        XCTAssertEqual(try XCTUnwrap(entry.sugarG), try XCTUnwrap(serving.sugarG) * 3, accuracy: 1e-9)
        XCTAssertEqual(try XCTUnwrap(entry.caffeineMg), try XCTUnwrap(serving.caffeineMg) * 3, accuracy: 1e-9)
        XCTAssertEqual(entry.quantity, 3)
        XCTAssertEqual(entry.servingID, serving.id)
        XCTAssertEqual(entry.drinkName, drink.name)
        XCTAssertEqual(entry.sizeLabel, serving.sizeLabel)
        XCTAssertNil(entry.variantLabel)
    }

    /// 반 잔(2026-11-22): 1에서 한 칸 더 내리면 ½, 다시 올리면 1. 값은 절반, 잔 수는 1로 남는다.
    func testHalfCupHalvesTheSnapshotAndStepsBackToOne() throws {
        let drink = try firstDrink(in: catalog()) {
            $0.servings[0].sugarG != nil && $0.servings[0].caffeineMg != nil
                && $0.servings[0].caffeineVariants.isEmpty
        }
        let serving = drink.servings[0]

        var selection = ServingSelection(drink: drink)
        selection.stepUp()
        selection.stepDown()
        XCTAssertFalse(selection.isHalf, "2에서 내리면 1이어야 함")
        selection.stepDown()
        XCTAssertTrue(selection.isHalf)
        XCTAssertFalse(selection.canStepDown, "반 잔 아래로는 못 내려감")
        selection.stepDown()
        XCTAssertTrue(selection.isHalf)

        let entry = selection.makeEntry(brandName: "브랜드", at: Date(timeIntervalSince1970: 0))
        XCTAssertTrue(entry.halfCup)
        XCTAssertEqual(entry.quantity, 1, "잔 수 통계는 반 잔도 1잔")
        XCTAssertEqual(try XCTUnwrap(entry.sugarG), try XCTUnwrap(serving.sugarG) / 2, accuracy: 1e-9)
        XCTAssertEqual(try XCTUnwrap(entry.caffeineMg), try XCTUnwrap(serving.caffeineMg) / 2, accuracy: 1e-9)

        selection.stepUp()
        XCTAssertFalse(selection.isHalf)
        XCTAssertEqual(selection.quantity, 1, "반 잔에서 올리면 2가 아니라 1")
        XCTAssertFalse(selection.makeEntry(brandName: "브랜드", at: Date()).halfCup)
    }

    /// 하루 기록 편집의 잔 수 바꾸기(2026-11-29). 저장된 총량을 한 잔 값으로 되돌려 다시 곱한다. 미공개는 nil 그대로.
    func testSetCountRescalesTheStoredTotals() throws {
        let drink = try firstDrink(in: catalog()) {
            $0.servings[0].sugarG != nil && $0.servings[0].caffeineMg != nil
                && $0.servings[0].caffeineVariants.isEmpty
        }
        let serving = drink.servings[0]
        let sugar = try XCTUnwrap(serving.sugarG)
        let caffeine = try XCTUnwrap(serving.caffeineMg)

        var selection = ServingSelection(drink: drink)
        selection.quantity = 2
        let entry = selection.makeEntry(brandName: "브랜드", at: Date(timeIntervalSince1970: 0))

        var count = entry.count
        count.stepDown()
        count.stepDown()
        XCTAssertTrue(count.isHalf, "2에서 두 번 내리면 반 잔")
        entry.setCount(count)
        XCTAssertTrue(entry.halfCup)
        XCTAssertEqual(entry.quantity, 1)
        XCTAssertEqual(try XCTUnwrap(entry.sugarG), sugar / 2, accuracy: 1e-9)
        XCTAssertEqual(try XCTUnwrap(entry.caffeineMg), caffeine / 2, accuracy: 1e-9)

        entry.setCount(CupCount(quantity: 3))
        XCTAssertFalse(entry.halfCup)
        XCTAssertEqual(entry.quantity, 3)
        XCTAssertEqual(try XCTUnwrap(entry.sugarG), sugar * 3, accuracy: 1e-9)
        XCTAssertEqual(try XCTUnwrap(entry.caffeineMg), caffeine * 3, accuracy: 1e-9)

        let manual = Entry(
            servingID: nil, quantity: 1, loggedAt: Date(timeIntervalSince1970: 0), sugarG: 12, caffeineMg: nil,
            drinkName: "직접", brandName: "", sizeLabel: ""
        )
        manual.setCount(CupCount(quantity: 2))
        XCTAssertEqual(manual.sugarG, 24)
        XCTAssertNil(manual.caffeineMg, "미공개는 곱해도 미공개")
    }

    func testPrimarySideSplitsCaffeineDrinksFromSugarDrinks() {
        XCTAssertEqual(CupSide.primary(name: "", sugarG: 8, caffeineMg: 75), .caffeine, "우유 당이 있는 카페라떼")
        XCTAssertEqual(CupSide.primary(name: "", sugarG: 43, caffeineMg: 75), .caffeine, "카페인이 한 샷 이상이면 단 커피도 카페인")
        XCTAssertEqual(CupSide.primary(name: "", sugarG: 62, caffeineMg: 73), .sugar, "카페인보다 당이 훨씬 많은 리프레셔")
        XCTAssertEqual(CupSide.primary(name: "", sugarG: 24, caffeineMg: 75), .caffeine, "바닐라 라떼")
        XCTAssertEqual(CupSide.primary(name: "", sugarG: 41, caffeineMg: 0), .sugar, "딸기라떼")
        XCTAssertEqual(CupSide.primary(name: "", sugarG: 0, caffeineMg: 25), .caffeine, "당 없는 차")
        XCTAssertEqual(CupSide.primary(name: "", sugarG: 30, caffeineMg: 30), .sugar, "카페인이 적은 단 음료")
        XCTAssertEqual(CupSide.primary(name: "", sugarG: 20, caffeineMg: nil), .sugar, "카페인 미공개는 당 음료")
        XCTAssertEqual(CupSide.primary(name: "", sugarG: nil, caffeineMg: nil), .sugar)
        XCTAssertEqual(CupSide.primary(name: "흑당 카페라떼", sugarG: 40.6, caffeineMg: 123.87), .sugar, "흑당은 카페인과 상관없이 당")
    }

    func testEachCupShowsItsOwnSideForEveryDrink() {
        let both = CupSide.allCases
        XCTAssertEqual(CupSide.shown(in: .caffeine, primary: .sugar, tracked: both), .caffeine, "카페인 컵에서 연 딸기라떼")
        XCTAssertEqual(CupSide.shown(in: .sugar, primary: .caffeine, tracked: both), .sugar, "당 컵에서 연 카페라떼")
        XCTAssertEqual(CupSide.shown(in: .sugar, primary: .sugar, tracked: both), .sugar)
        XCTAssertEqual(CupSide.shown(in: nil, primary: .caffeine, tracked: both), .caffeine, "하루 기록처럼 컵 밖은 대표 면")
    }

    func testCupSideDrinksComeFirstInTheirOriginalOrder() throws {
        let drinks = try catalog().drinks.filter { $0.brandId == "starbucks" }
        let both = CupSide.allCases

        let sugarFirst = CupSide.leading(drinks, in: .sugar, tracked: both)
        let sugarCount = drinks.filter { CupSide.primary(of: $0) == .sugar }.count
        XCTAssertGreaterThan(sugarCount, 0)
        XCTAssertLessThan(sugarCount, drinks.count)
        XCTAssertTrue(sugarFirst.prefix(sugarCount).allSatisfy { CupSide.primary(of: $0) == .sugar })
        XCTAssertEqual(sugarFirst.count, drinks.count)
        XCTAssertEqual(
            sugarFirst.prefix(sugarCount).map(\.id),
            drinks.filter { CupSide.primary(of: $0) == .sugar }.map(\.id),
            "같은 면 안에서는 원래 순서"
        )
        XCTAssertEqual(CupSide.leading(drinks, in: nil, tracked: both).map(\.id), drinks.map(\.id), "컵 밖은 그대로")
        XCTAssertEqual(CupSide.leading(drinks, in: .sugar, tracked: [.sugar]).map(\.id), drinks.map(\.id), "한 면만 켜면 그대로")
    }

    func testOneTrackedSideIsAlwaysShown() {
        XCTAssertEqual(CupSide.shown(in: nil, primary: .caffeine, tracked: [.sugar]), .sugar, "당만 기록하면 카페라떼도 당")
        XCTAssertEqual(CupSide.shown(in: .sugar, primary: .sugar, tracked: [.caffeine]), .caffeine)
    }

    func testTrackedSidesNeverEmptyAndVisibleSideFollows() {
        XCTAssertEqual(CupSide.tracked(sugar: true, caffeine: true), [.sugar, .caffeine])
        XCTAssertEqual(CupSide.tracked(sugar: true, caffeine: false), [.sugar])
        XCTAssertEqual(CupSide.tracked(sugar: false, caffeine: true), [.caffeine])
        XCTAssertEqual(CupSide.tracked(sugar: false, caffeine: false), [.sugar, .caffeine], "둘 다 꺼진 값은 빈 화면 대신 둘 다")
        XCTAssertEqual(CupSide.visible(.caffeine, in: [.sugar]), .sugar, "보던 카페인을 끄면 당으로")
        XCTAssertEqual(CupSide.visible(.caffeine, in: [.sugar, .caffeine]), .caffeine)
    }

    func testBrownSugarCafeLatteIsASugarDrink() throws {
        let latte = try firstDrink(in: catalog()) { $0.brandId == "compose" && $0.name == "흑당 카페라떼" }
        XCTAssertEqual(ServingSelection(drink: latte).primarySide, .sugar)
    }

    func testIcedCafeLatteIsACaffeineDrinkAndStaysSoWhenQuantityChanges() throws {
        let catalog = try catalog()
        let latte = try firstDrink(in: catalog) { $0.brandId == "starbucks" && $0.name == "아이스 카페 라떼" }
        let strawberry = try firstDrink(in: catalog) { $0.brandId == "mega" && $0.name == "딸기라떼" }

        var selection = ServingSelection(drink: latte)
        XCTAssertEqual(selection.primarySide, .caffeine)
        selection.quantity = 9
        XCTAssertEqual(selection.primarySide, .caffeine)
        XCTAssertEqual(selection.amount(.caffeine), selection.caffeineMg)
        XCTAssertEqual(ServingSelection(drink: strawberry).primarySide, .sugar)
    }

    func testUndisclosedValuesStayNilAfterMultiplying() throws {
        let drink = try firstDrink(in: catalog()) { $0.servings[0].caffeineMg == nil }

        var selection = ServingSelection(drink: drink)
        selection.quantity = 2

        XCTAssertNil(selection.caffeineMg, "미공개가 0으로 바뀌면 안 됨")
    }

    func testCaffeineVariantOverridesTheServingValue() throws {
        let drink = try firstDrink(in: catalog()) { $0.servings[0].caffeineVariants.count >= 2 }
        let variants = drink.servings[0].caffeineVariants

        var selection = ServingSelection(drink: drink)
        selection.variantIndex = 1

        XCTAssertEqual(selection.caffeineMg, variants[1].caffeineMg)
        let entry = selection.makeEntry(brandName: "더벤티", at: Date())
        XCTAssertEqual(entry.variantLabel, variants[1].label)
    }

    func testChangingSizeResetsTheVariant() throws {
        let drink = try firstDrink(in: catalog()) { $0.servings.count >= 2 }

        var selection = ServingSelection(drink: drink)
        selection.variantIndex = 1
        selection.servingIndex = 1

        XCTAssertEqual(selection.variantIndex, 0)
        XCTAssertEqual(selection.serving.id, drink.servings[1].id)
    }

    func testOutOfRangeIndicesAreClampedInsteadOfTrapping() throws {
        let drink = try firstDrink(in: catalog()) { $0.servings.count == 1 }

        var selection = ServingSelection(drink: drink)
        selection.servingIndex = 5

        XCTAssertEqual(selection.serving.id, drink.servings[0].id)
    }

    func testSearchMatchesKoreanAndEnglishNamesIgnoringCase() throws {
        let drink = try firstDrink(in: catalog()) { $0.nameEn != nil }
        let english = try XCTUnwrap(drink.nameEn)

        XCTAssertTrue(drink.matches(""))
        XCTAssertTrue(drink.matches(String(drink.name.prefix(2))))
        XCTAssertTrue(drink.matches(english.uppercased()))
        XCTAssertFalse(drink.matches("존재하지않는메뉴명zzz"))
    }

    func testSearchIgnoresSpacesOnBothSides() throws {
        // 편의점 제품명은 "핫식스 제로"·"핫식스제로"처럼 띄어쓰기가 섞여 있다(2026-10-01).
        let drink = try firstDrink(in: catalog()) { $0.name.contains(" ") }
        let joined = drink.name.replacingOccurrences(of: " ", with: "")
        let spaced = joined.map(String.init).joined(separator: " ")

        XCTAssertTrue(drink.matches(joined))
        XCTAssertTrue(drink.matches(spaced))
        XCTAssertTrue(drink.matches("   "), "공백만 친 검색어는 빈 검색어와 같다")
    }
}

final class ManualAmountTests: XCTestCase {
    func testBlankMeansUnknownNotZero() {
        XCTAssertEqual(ManualAmount(""), .empty)
        XCTAssertEqual(ManualAmount("   "), .empty)
        XCTAssertNil(ManualAmount("").number)
    }

    func testNumbersAreParsed() {
        XCTAssertEqual(ManualAmount("30"), .value(30))
        XCTAssertEqual(ManualAmount(" 12.5 "), .value(12.5))
        XCTAssertEqual(ManualAmount("0"), .value(0))
    }

    func testNegativeAndGarbageAreRejected() {
        XCTAssertEqual(ManualAmount("-3"), .invalid)
        XCTAssertEqual(ManualAmount("abc"), .invalid)
        XCTAssertEqual(ManualAmount("inf"), .invalid)
    }
}
