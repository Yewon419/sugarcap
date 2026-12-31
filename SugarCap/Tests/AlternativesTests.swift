import XCTest
@testable import SugarCap

/// TAXONOMY §5 대안 규칙. Android `AlternativesTests.kt`와 같은 사례다.
final class AlternativesTests: XCTestCase {
    /// 규칙 경계를 보려고 만든 작은 카탈로그. a 브랜드 라떼 tall(355 ml) 당 13 g·카페인 75 mg이 기준이다.
    static let fixture = """
    {"schema_version": 3, "built_at": "2026-12-30T00:00:00Z",
     "brands": [
      {"id": "a", "name": "A", "serving_note": "", "has_size_choice": true},
      {"id": "b", "name": "B", "serving_note": "", "has_size_choice": true},
      {"id": "c", "name": "C", "serving_note": "", "has_size_choice": false},
      {"id": "d", "name": "D", "serving_note": "", "has_size_choice": false}],
     "drinks": [
      {"id": "a:latte:hot", "brand_id": "a", "name": "라떼", "category": "커피", "temperature": "hot", "servings": [
        {"id": "a:latte:hot:tall", "size_label": "Tall", "volume_ml": 355, "sugar_g": 13, "caffeine_mg": 75, "caffeine_variants": []},
        {"id": "a:latte:hot:grande", "size_label": "Grande", "volume_ml": 473, "sugar_g": 17, "caffeine_mg": 150, "caffeine_variants": []}],
       "taxonomy": {"family": "coffee", "type": "cafe_latte", "components": ["espresso", "milk"], "caffeine_source": "coffee", "sweetness": "unsweetened"}},
      {"id": "a:decaf-latte:hot", "brand_id": "a", "name": "디카페인 라떼", "category": "커피", "temperature": "hot", "servings": [
        {"id": "a:decaf-latte:hot:tall", "size_label": "Tall", "volume_ml": 355, "sugar_g": 13, "caffeine_mg": 10, "caffeine_variants": []}],
       "taxonomy": {"family": "coffee", "type": "cafe_latte", "flavors": [], "components": [], "caffeine_source": "decaf", "sweetness": "unsweetened", "decaf_of": "a:latte:hot"}},
      {"id": "a:oat-latte:iced", "brand_id": "a", "name": "오트 라떼", "category": "커피", "temperature": "iced", "servings": [
        {"id": "a:oat-latte:iced:tall", "size_label": "Tall", "volume_ml": 355, "sugar_g": 8, "caffeine_mg": 75, "caffeine_variants": []}],
       "taxonomy": {"family": "coffee", "type": "cafe_latte", "caffeine_source": "coffee", "sweetness": "regular"}},
      {"id": "a:light-latte:hot", "brand_id": "a", "name": "라이트 라떼", "category": "커피", "temperature": "hot", "servings": [
        {"id": "a:light-latte:hot:tall", "size_label": "Tall", "volume_ml": 355, "sugar_g": 9.5, "caffeine_mg": 61, "caffeine_variants": []}],
       "taxonomy": {"family": "coffee", "type": "cafe_latte", "caffeine_source": "coffee", "sweetness": "less_sugar"}},
      {"id": "a:vanilla-latte:hot", "brand_id": "a", "name": "바닐라 라떼", "category": "커피", "temperature": "hot", "servings": [
        {"id": "a:vanilla-latte:hot:tall", "size_label": "Tall", "volume_ml": 355, "sugar_g": 5, "caffeine_mg": 75, "caffeine_variants": []}],
       "taxonomy": {"family": "coffee", "type": "flavored_latte", "flavors": ["vanilla"], "caffeine_source": "coffee", "sweetness": "regular"}},
      {"id": "a:guess-latte:hot", "brand_id": "a", "name": "추정 라떼", "category": "커피", "temperature": "hot", "servings": [
        {"id": "a:guess-latte:hot:tall", "size_label": "Tall", "volume_ml": 355, "sugar_g": 1, "caffeine_mg": 75, "caffeine_variants": [], "estimated": true, "estimated_sides": ["sugar"]}],
       "taxonomy": {"family": "coffee", "type": "cafe_latte", "caffeine_source": "coffee", "sweetness": "regular"}},
      {"id": "a:mocha:hot", "brand_id": "a", "name": "모카", "category": "커피", "temperature": "hot", "servings": [
        {"id": "a:mocha:hot:tall", "size_label": "Tall", "volume_ml": 355, "sugar_g": 20, "caffeine_mg": 100, "caffeine_variants": []}],
       "taxonomy": {"family": "coffee", "type": "mocha", "flavors": ["chocolate"], "caffeine_source": "coffee", "sweetness": "regular"}},
      {"id": "a:yuja-tea:hot", "brand_id": "a", "name": "제로 유자차", "category": "티", "temperature": "hot", "servings": [
        {"id": "a:yuja-tea:hot:tall", "size_label": "Tall", "volume_ml": 355, "sugar_g": 0, "caffeine_mg": 0, "caffeine_variants": []}],
       "taxonomy": {"family": "tea", "type": "fruit_tea", "flavors": ["yuzu"], "caffeine_source": "none", "sweetness": "zero"}},
      {"id": "b:latte:hot", "brand_id": "b", "name": "라떼", "category": "커피", "temperature": "hot", "servings": [
        {"id": "b:latte:hot:regular", "size_label": "Regular", "volume_ml": 355, "sugar_g": 2, "caffeine_mg": 20, "caffeine_variants": []}],
       "taxonomy": {"family": "coffee", "type": "cafe_latte", "caffeine_source": "coffee", "sweetness": "unsweetened"}},
      {"id": "b:mocha:hot", "brand_id": "b", "name": "모카", "category": "커피", "temperature": "hot", "servings": [
        {"id": "b:mocha:hot:regular", "size_label": "Regular", "volume_ml": 355, "sugar_g": 30, "caffeine_mg": 100, "caffeine_variants": []}],
       "taxonomy": {"family": "coffee", "type": "mocha", "flavors": ["chocolate"], "caffeine_source": "coffee", "sweetness": "regular"}},
      {"id": "c:latte:hot", "brand_id": "c", "name": "라떼", "category": "커피", "temperature": "hot", "servings": [
        {"id": "c:latte:hot:기본", "size_label": "기본", "volume_ml": null, "sugar_g": 20, "caffeine_mg": 150, "caffeine_variants": [], "estimated": true}],
       "taxonomy": {"family": "coffee", "type": "cafe_latte", "caffeine_source": "coffee", "sweetness": "regular"}},
      {"id": "d:mystery:both", "brand_id": "d", "name": "미스터리", "category": "기타", "temperature": "both", "servings": [
        {"id": "d:mystery:both:기본", "size_label": "기본", "volume_ml": null, "sugar_g": 40, "caffeine_mg": null, "caffeine_variants": []}]}]}
    """

    private func fixtureIndex() throws -> CatalogIndex {
        CatalogIndex(catalog: try CatalogStore.load(from: Data(Self.fixture.utf8)))
    }

    private func lighter(_ servingID: String, _ side: CupSide, in index: CatalogIndex) throws -> [Alternative] {
        let serving = try XCTUnwrap(index.serving(id: servingID))
        let drink = try XCTUnwrap(index.drink(servingID: servingID))
        return Alternatives.lighter(than: serving, of: drink, side: side, in: index)
    }

    func testTaxonomyDecodesWithMissingListsAndPairs() throws {
        let index = try fixtureIndex()
        let oat = try XCTUnwrap(index.drink(servingID: "a:oat-latte:iced:tall")?.taxonomy)
        XCTAssertEqual(oat.flavors, [])
        XCTAssertEqual(oat.components, [])
        XCTAssertNil(oat.decafOf)
        XCTAssertEqual(index.drink(servingID: "a:decaf-latte:hot:tall")?.taxonomy?.decafOf, "a:latte:hot")
        XCTAssertNil(index.drink(servingID: "d:mystery:both:기본")?.taxonomy)
        XCTAssertEqual(index.drinks(type: "cafe_latte").map(\.id), [
            "a:latte:hot", "a:decaf-latte:hot", "a:oat-latte:iced", "a:light-latte:hot", "a:guess-latte:hot", "b:latte:hot", "c:latte:hot",
        ])
    }

    func testSugarKeepsFiveGramsOrTwentyPercentAndSameTemperatureFirst() throws {
        // 오트 -5 g(경계 포함), 라이트 -3.5 g이지만 27%. 디카페인은 당이 같고 추정 라떼는 빠진다. 바닐라는 맛이 안 겹친다.
        let found = try lighter("a:latte:hot:tall", .sugar, in: fixtureIndex())
        XCTAssertEqual(found.map(\.serving.id), ["a:light-latte:hot:tall", "a:oat-latte:iced:tall"])
        XCTAssertEqual(found.map(\.saved), [3.5, 5])
    }

    func testCaffeineNeedsTwentyPercentAndPairsComeFirst() throws {
        // 라이트 -14 mg은 19%라 빠진다. 다른 브랜드(b)는 같은 브랜드에 후보가 있어서 안 본다.
        let found = try lighter("a:latte:hot:tall", .caffeine, in: fixtureIndex())
        XCTAssertEqual(found.map(\.serving.id), ["a:decaf-latte:hot:tall"])
        XCTAssertEqual(found.first?.saved, 65)
    }

    func testCandidateCupFallsBackToNearestVolume() throws {
        // Grande(473 ml)는 후보에 같은 사이즈가 없어 가장 가까운 Tall과 견준다. 디카페인 짝은 -4 g이지만 24%라 들어오고 맨 앞이다.
        let found = try lighter("a:latte:hot:grande", .sugar, in: fixtureIndex())
        XCTAssertEqual(found.map(\.serving.id), ["a:decaf-latte:hot:tall", "a:light-latte:hot:tall", "a:oat-latte:iced:tall"])
    }

    func testOtherBrandsOnlyWhenTheBrandHasNothing() throws {
        let index = try fixtureIndex()
        XCTAssertEqual(try lighter("b:mocha:hot:regular", .sugar, in: index).map(\.serving.id), ["a:mocha:hot:tall"])
        XCTAssertEqual(try lighter("b:mocha:hot:regular", .caffeine, in: index), [])
        XCTAssertEqual(try lighter("b:latte:hot:regular", .sugar, in: index), [])
    }

    func testEstimatedBaseShowsAlternativesWithoutSaving() throws {
        // 용량 미공개 기준이라 순위는 한 잔 값. 같은 온도 먼저, 같은 값이면 카탈로그 순서.
        let found = try lighter("c:latte:hot:기본", .sugar, in: fixtureIndex())
        XCTAssertEqual(found.map(\.serving.id), ["b:latte:hot:regular", "a:light-latte:hot:tall", "a:latte:hot:tall"])
        XCTAssertEqual(found.map(\.saved), [nil, nil, nil])
    }

    func testUnclassifiedOrUnpublishedBaseHasNoAlternatives() throws {
        let index = try fixtureIndex()
        XCTAssertEqual(try lighter("d:mystery:both:기본", .sugar, in: index), [])
        XCTAssertEqual(try lighter("d:mystery:both:기본", .caffeine, in: index), [])
    }

    func testFilters() throws {
        let index = try fixtureIndex()
        let ids = { (filter: TaxonomyFilter) in index.catalog.drinks.filter(filter.admits).map(\.id) }
        XCTAssertEqual(ids(.decaf), ["a:decaf-latte:hot"])
        XCTAssertEqual(ids(.zero), ["a:yuja-tea:hot"])
        XCTAssertEqual(ids(.nonCoffee), ["a:yuja-tea:hot"])
    }

    func testQueryWordsMapToTypes() throws {
        XCTAssertEqual(TaxonomyQuery.types(matching: "카페 라테"), ["cafe_latte"])
        XCTAssertEqual(TaxonomyQuery.types(matching: "아아"), ["americano"])
        XCTAssertEqual(TaxonomyQuery.types(matching: "콜드브류"), ["cold_brew", "cold_brew_latte"])
        XCTAssertEqual(TaxonomyQuery.types(matching: "바닐라"), [])
        let catalog = try CatalogStore.loadBundled(.kr, from: Bundle(for: Self.self))
        let known = Set(catalog.drinks.compactMap { $0.taxonomy?.type })
        for (word, types) in TaxonomyQuery.typesByWord {
            XCTAssertTrue(types.isSubset(of: known), "\(word)에 카탈로그에 없는 유형: \(types.subtracting(known))")
        }
    }

    func testRealCatalog() throws {
        let index = CatalogIndex(catalog: try CatalogStore.loadBundled(.kr, from: Bundle(for: Self.self)))

        // 제로 짝이 맨 앞(2026-12-30 카탈로그).
        XCTAssertEqual(try lighter("mega:복숭아아이스티:iced:기본", .sugar, in: index).first?.drink.id, "mega:제로-복숭아-아이스티:iced")

        let latte = try lighter("starbucks:카페-라떼:both:tall", .sugar, in: index)
        XCTAssertFalse(latte.isEmpty)
        for alternative in latte {
            XCTAssertEqual(alternative.drink.brandId, "starbucks")
            let saved = try XCTUnwrap(alternative.saved)
            XCTAssertTrue(saved >= Alternatives.sugarDropG || saved / 13 >= Alternatives.dropRatio, alternative.serving.id)
        }

        // 통째 추정 브랜드는 대안은 주되 아끼는 양은 없다.
        let basic = try lighter("basic:바닐라라떼:both:기본", .sugar, in: index)
        XCTAssertFalse(basic.isEmpty)
        XCTAssertTrue(basic.allSatisfy { $0.saved == nil && !$0.serving.isEstimated(.sugar) })

        // 분류한 카페 메뉴 첫 잔의 81%(2026-12-30)가 당 대안을 받는다. 크게 떨어지면 분류나 규칙이 깨진 것이다.
        let classified = index.catalog.drinks.filter { $0.taxonomy != nil }
        let covered = classified.filter { drink in
            guard let first = drink.servings.first else { return false }
            return !Alternatives.lighter(than: first, of: drink, side: .sugar, in: index).isEmpty
        }
        XCTAssertGreaterThan(Double(covered.count) / Double(classified.count), 0.75)
    }
}
