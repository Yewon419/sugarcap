import SwiftData
import SwiftUI
import UIKit
import XCTest

@testable import SugarCap

/// 목을 쓰지 않고 실제 `data/catalog.json`을 읽는다.
/// 여기서 깨지면 수집 파이프라인이 계약을 어긴 것이다(`data/SCHEMA.md` 불변식).
final class CatalogTests: XCTestCase {
    private static let brandsWithSizeChoice: Set<String> = ["compose", "ediya", "twosome", "gongcha", "paulbassett", "baskin", "cvs"]

    private func loadCatalog() throws -> Catalog {
        try CatalogStore.loadBundled(.kr, from: Bundle(for: Self.self))
    }

    func testBundledCatalogLoadsWithSupportedSchema() throws {
        let catalog = try loadCatalog()

        XCTAssertTrue(CatalogStore.supportedSchemaVersions.contains(catalog.schemaVersion), "schema_version \(catalog.schemaVersion)")
        XCTAssertNotNil(catalog.builtAtDate, "built_at이 ISO 8601이 아님: \(catalog.builtAt)")
        XCTAssertEqual(catalog.brands.count, 18)
        XCTAssertEqual(catalog.brands.first?.id, "basic", "기본 메뉴가 격자 맨 앞이 아님")
        XCTAssertFalse(catalog.drinks.isEmpty)
    }

    func testEveryDrinkPointsAtAKnownBrand() throws {
        let catalog = try loadCatalog()
        let brandIDs = Set(catalog.brands.map(\.id))

        for drink in catalog.drinks {
            XCTAssertTrue(
                brandIDs.contains(drink.brandId),
                "\(drink.id)의 brand_id \(drink.brandId)가 brands에 없음"
            )
        }
    }

    func testIdentifiersAreUnique() throws {
        let catalog = try loadCatalog()

        let drinkIDs = catalog.drinks.map(\.id)
        XCTAssertEqual(Set(drinkIDs).count, drinkIDs.count, "drink.id 중복")

        let servingIDs = catalog.drinks.flatMap(\.servings).map(\.id)
        XCTAssertEqual(Set(servingIDs).count, servingIDs.count, "serving.id 중복")
    }

    func testServingIdentifiersAreNamespacedByDrink() throws {
        let catalog = try loadCatalog()

        for drink in catalog.drinks {
            for serving in drink.servings {
                XCTAssertTrue(
                    serving.id.hasPrefix(drink.id + ":"),
                    "\(serving.id)가 \(drink.id) 접두사를 따르지 않음"
                )
            }
        }
    }

    func testOnlySizeChoiceBrandsHaveMultipleServings() throws {
        let catalog = try loadCatalog()
        let sizeChoice = Set(catalog.brands.filter(\.hasSizeChoice).map(\.id))

        XCTAssertEqual(sizeChoice, Self.brandsWithSizeChoice)

        for drink in catalog.drinks where !sizeChoice.contains(drink.brandId) {
            XCTAssertEqual(
                drink.servings.count, 1,
                "\(drink.id)는 사이즈 선택이 없는 브랜드인데 serving이 \(drink.servings.count)개"
            )
        }
    }

    /// 통째 추정은 영양정보를 아예 공개하지 않는 브랜드와 기본 메뉴에만 있다(SPEC §2 예외). 게시 브랜드의 추정은
    /// 빈 칸 채우기뿐이라 채운 면이 적혀 있다(2026-12-01). 편의점은 어느 쪽도 아니다.
    func testEstimatesStayInBrandsThatPublishNothing() throws {
        let catalog = try loadCatalog()
        let wholeBrands = Set(
            catalog.drinks.filter { $0.servings.contains { $0.isEstimated && $0.estimatedSides == nil } }.map(\.brandId)
        )
        XCTAssertEqual(wholeBrands, ["basic", "bluebottle", "amasvin", "oozy"])
        let gaps = catalog.drinks.filter { $0.servings.contains { $0.estimatedSides != nil } }
        XCTAssertFalse(gaps.isEmpty)
        XCTAssertTrue(Set(gaps.map(\.brandId)).isDisjoint(with: wholeBrands.union(["cvs"])))

        let caffeineOnly = try XCTUnwrap(
            catalog.drinks.flatMap(\.servings).first { $0.estimatedSides == ["caffeine"] }
        )
        XCTAssertEqual(caffeineOnly.estimatedOnly, .caffeine)
        XCTAssertTrue(caffeineOnly.isEstimated(.caffeine))
        XCTAssertFalse(caffeineOnly.isEstimated(.sugar))

        let latte = try XCTUnwrap(catalog.drinks.first { $0.brandId == "bluebottle" && $0.name == "카페라떼" })
        let cup = try XCTUnwrap(latte.servings.first)
        XCTAssertTrue(cup.isEstimated)
        XCTAssertNotNil(cup.sugarG)
    }

    func testEveryDrinkHasAtLeastOneServing() throws {
        let catalog = try loadCatalog()

        for drink in catalog.drinks {
            XCTAssertFalse(drink.servings.isEmpty, "\(drink.id)에 serving이 없음")
        }
    }

    func testCaffeineMatchesTheFirstVariantWhenVariantsExist() throws {
        let catalog = try loadCatalog()
        var withVariants = 0

        for serving in catalog.drinks.flatMap(\.servings) where !serving.caffeineVariants.isEmpty {
            withVariants += 1
            XCTAssertEqual(
                serving.caffeineMg, serving.caffeineVariants[0].caffeineMg,
                "\(serving.id)의 caffeine_mg가 첫 변형과 다름"
            )
        }

        // 현재 더벤티 원두별 값만 해당한다(SPEC §10).
        XCTAssertGreaterThan(withVariants, 0)
    }

    func testMissingValuesAreKeptRatherThanDropped() throws {
        // SPEC §9.2: 카페인 미공개를 이유로 행을 버리지 않는다.
        // 당류를 가진 논커피 메뉴가 통째로 빠지는 걸 막는 규칙이다.
        let catalog = try loadCatalog()
        let servings = catalog.drinks.flatMap(\.servings)

        let caffeineMissing = servings.filter { $0.caffeineMg == nil }
        XCTAssertGreaterThan(caffeineMissing.count, 0)
        XCTAssertTrue(
            caffeineMissing.contains { $0.sugarG != nil },
            "카페인 미공개인데 당류는 있는 행이 하나도 없음 — 드롭 규칙이 잘못 적용된 듯"
        )
    }

    func testValuesStayInsideSanityBounds() throws {
        // `validate.py`의 이상치 범위와 같다. 걸리면 신메뉴가 아니라 파싱 버그다.
        let catalog = try loadCatalog()

        for serving in catalog.drinks.flatMap(\.servings) {
            if let sugar = serving.sugarG {
                XCTAssertTrue((0...200).contains(sugar), "\(serving.id) 당류 \(sugar)g")
            }
            if let caffeine = serving.caffeineMg {
                XCTAssertTrue((0...800).contains(caffeine), "\(serving.id) 카페인 \(caffeine)mg")
            }
            if let volume = serving.volumeMl {
                XCTAssertTrue((20...1200).contains(volume), "\(serving.id) 용량 \(volume)ml")
            }
        }
    }

    func testEveryDrinkHasAReadableLiquidColor() throws {
        // 썸네일 색(SPEC §9.7). 빠지면 기본색으로 그려지지만 번들 카탈로그에선 빠지면 안 된다.
        let catalog = try loadCatalog()

        for drink in catalog.drinks {
            let hex = try XCTUnwrap(drink.liquidColor, "\(drink.id)에 liquid_color가 없음")
            XCTAssertNotNil(Color(liquidHex: hex), "\(drink.id)의 liquid_color 형식이 틀림: \(hex)")
        }
    }

    func testUnsupportedSchemaVersionIsRejected() throws {
        let payload = Data(
            #"{"schema_version": 4, "built_at": "2026-09-16T04:06:26+00:00", "brands": [], "drinks": []}"#
                .utf8
        )

        XCTAssertThrowsError(try CatalogStore.load(from: payload)) { error in
            guard case CatalogError.unsupportedSchemaVersion(let found, let supported) = error else {
                return XCTFail("예상과 다른 에러: \(error)")
            }
            XCTAssertEqual(found, 4)
            XCTAssertEqual(supported, 3)
        }
    }

    func testDuplicateServingIdentifierIsRejected() throws {
        // 중복 id는 CatalogIndex의 사전 생성에서 트랩한다. 그 전에 에러로 잡아야 한다.
        let payload = Data(
            """
            {"schema_version": 1, "built_at": "2026-09-16T04:06:26+00:00", "brands": [],
             "drinks": [{"id": "x:a:hot", "brand_id": "x", "name": "A", "name_en": null,
              "category": "c", "temperature": "hot", "servings": [
               {"id": "x:a:hot:r", "size_label": "R", "volume_ml": null, "sugar_g": 1,
                "caffeine_mg": null, "caffeine_variants": []},
               {"id": "x:a:hot:r", "size_label": "L", "volume_ml": null, "sugar_g": 2,
                "caffeine_mg": null, "caffeine_variants": []}]}]}
            """.utf8
        )

        XCTAssertThrowsError(try CatalogStore.load(from: payload)) { error in
            guard case CatalogError.duplicateIdentifier(let kind, let id) = error else {
                return XCTFail("예상과 다른 에러: \(error)")
            }
            XCTAssertEqual(kind, "serving")
            XCTAssertEqual(id, "x:a:hot:r")
        }
    }

    func testDuplicateBrandIdentifierIsRejected() throws {
        let payload = Data(
            """
            {"schema_version": 1, "built_at": "2026-09-16T04:06:26+00:00", "drinks": [],
             "brands": [
              {"id": "x", "name": "X", "serving_note": "", "has_size_choice": false},
              {"id": "x", "name": "X2", "serving_note": "", "has_size_choice": false}]}
            """.utf8
        )

        XCTAssertThrowsError(try CatalogStore.load(from: payload)) { error in
            guard case CatalogError.duplicateIdentifier(let kind, _) = error else {
                return XCTFail("예상과 다른 에러: \(error)")
            }
            XCTAssertEqual(kind, "brand")
        }
    }

    func testMalformedJSONIsRejected() throws {
        XCTAssertThrowsError(try CatalogStore.load(from: Data("{ not json".utf8))) { error in
            guard case CatalogError.decodingFailed = error else {
                return XCTFail("예상과 다른 에러: \(error)")
            }
        }
    }
}

final class CatalogIndexTests: XCTestCase {
    func testLookupsResolveAgainstTheRealCatalog() throws {
        let catalog = try CatalogStore.loadBundled(.kr, from: Bundle(for: Self.self))
        let index = CatalogIndex(catalog: catalog)

        for brand in catalog.brands {
            XCTAssertEqual(index.brand(id: brand.id)?.id, brand.id)
            XCTAssertFalse(index.drinks(brandID: brand.id).isEmpty, "\(brand.id) 메뉴가 비었음")
        }

        guard let anyServing = catalog.drinks.first?.servings.first else {
            return XCTFail("카탈로그에 serving이 없음")
        }
        XCTAssertEqual(index.serving(id: anyServing.id)?.id, anyServing.id)
        XCTAssertNil(index.serving(id: "없는:아이디:regular"))
    }

    func testBundledCatalogLoadTime() throws {
        // 편의점이 들어와 카탈로그가 약 8.3MB가 됐고, 앱은 `App.init`에서 동기로 읽는다(2026-10-01).
        // 시뮬레이터 값이라 실기기와 다르다. 크게 늘면 비동기 로드·포맷 변경을 다시 검토한다.
        let start = Date()
        let catalog = try CatalogStore.loadBundled(.kr, from: Bundle(for: Self.self))
        let decoded = Date()
        _ = CatalogIndex(catalog: catalog)
        let indexed = Date()

        let decode = decoded.timeIntervalSince(start)
        let index = indexed.timeIntervalSince(decoded)
        print("catalog load: decode \(decode)s, index \(index)s, drinks \(catalog.drinks.count)")
        XCTAssertLessThan(decode + index, 5, "카탈로그 로드가 너무 느림: decode \(decode)s, index \(index)s")
    }

    func testLatteSearchPutsCafeLatteAboveFlavoredLattes() throws {
        let catalog = try CatalogStore.loadBundled(.kr, from: Bundle(for: Self.self))
        let index = CatalogIndex(catalog: catalog)

        // 2026-10-04: "라떼"에 딸기 콜드폼 딸기 라떼·편의점 "라떼는 말이야…"가 카페 라떼보다 먼저 왔다.
        let hits = index.search("라떼")
        let first = try XCTUnwrap(hits.first)
        XCTAssertNotEqual(first.brandId, CatalogIndex.convenienceStoreID)
        XCTAssertTrue(DrinkQuery.fold(first.name).hasSuffix("카페라떼"), "맨 위가 카페 라떼가 아님: \(first.name)")
        XCTAssertFalse(hits.prefix(10).contains { $0.name.contains("딸기") }, "딸기라떼가 카페 라떼 묶음에 섞임")

        let starbucks = index.drinks(brandID: "starbucks", matching: DrinkQuery("라떼"))
        XCTAssertTrue(["카페 라떼", "아이스 카페 라떼"].contains(starbucks.first?.name ?? "-"), "브랜드 안 검색 맨 위: \(starbucks.first?.name ?? "-")")
    }

    func testSearchOrderFollowsRankThenCafeBeforeStoreThenBrandGrid() throws {
        let catalog = try CatalogStore.loadBundled(.kr, from: Bundle(for: Self.self))
        let index = CatalogIndex(catalog: catalog)
        let order = Dictionary(uniqueKeysWithValues: catalog.brands.enumerated().map { ($1.id, $0) })

        for text in ["라떼", "아메리카노", "콜라", "커피", "허니자몽", "바닐라라떼"] {
            let query = DrinkQuery(text)
            let hits = index.search(text, limit: 5_000)
            XCTAssertFalse(hits.isEmpty, text)
            let keys = try hits.map { drink -> [Int] in
                let rank = try XCTUnwrap(query.rank(drink.searchNames, temperature: drink.temperature))
                return [
                    rank.isScattered ? 1 : 0,
                    rank.isExact ? 0 : 1,
                    CatalogIndex.flagshipMenus[drink.brandId]?.contains(drink.name) == true ? 0 : 1,
                    drink.brandId == CatalogIndex.convenienceStoreID ? 1 : 0,
                    rank.extraLength,
                    rank.isPrefix ? 0 : 1,
                    order[drink.brandId] ?? -1,
                ]
            }
            XCTAssertEqual(keys, keys.sorted { $0.lexicographicallyPrecedes($1) }, "\(text) 검색 순서가 규칙과 다름")
        }
    }

    func testBrandMatchesNameAndCarriesMenuQuery() throws {
        let index = CatalogIndex(catalog: try CatalogStore.loadBundled(.kr, from: Bundle(for: Self.self)))

        XCTAssertEqual(index.brandMatches("스타벅").map(\.brand.id), ["starbucks"])
        XCTAssertEqual(index.brandMatches("스타 벅스").first?.menuQuery, "")
        XCTAssertTrue(index.brandMatches("라떼").isEmpty, "메뉴 검색어가 브랜드에 걸림")
        XCTAssertTrue(index.brandMatches(" ").isEmpty)

        // 브랜드 이름 뒤에 친 말은 띄어쓰기를 살려 메뉴 검색어로 넘긴다.
        let scoped = try XCTUnwrap(index.brandMatches("스타벅스 카페 라떼").first)
        XCTAssertEqual(scoped.brand.id, "starbucks")
        XCTAssertEqual(scoped.menuQuery, "카페 라떼")
        XCTAssertEqual(index.brandMatches("스타벅스라떼").first?.menuQuery, "라떼")
        XCTAssertFalse(index.drinks(brandID: "starbucks", matching: DrinkQuery(scoped.menuQuery)).isEmpty)
    }

    func testBrandAliasesMatchAndCarryMenuQuery() throws {
        let index = CatalogIndex(catalog: try CatalogStore.loadBundled(.kr, from: Bundle(for: Self.self)))
        let brandIDs = Set(index.catalog.brands.map(\.id))
        XCTAssertTrue(Set(CatalogIndex.brandAliases.keys).isSubset(of: brandIDs), "없는 브랜드에 줄임말이 걸림")

        XCTAssertEqual(index.brandMatches("스벅").map(\.brand.id), ["starbucks"])
        XCTAssertEqual(index.brandMatches("배라").map(\.brand.id), ["baskin"])
        XCTAssertEqual(index.brandMatches("메가커피").map(\.brand.id), ["mega"])
        let scoped = try XCTUnwrap(index.brandMatches("스벅 아이스 라떼").first)
        XCTAssertEqual(scoped.brand.id, "starbucks")
        XCTAssertEqual(scoped.menuQuery, "아이스 라떼")
    }

    func testTemperatureWordScopesSearchToThatTemperature() throws {
        let index = CatalogIndex(catalog: try CatalogStore.loadBundled(.kr, from: Bundle(for: Self.self)))

        // 2026-11-12: 이름에 "아이스"를 안 붙이는 브랜드가 많아 "아이스 라떼"가 아무것도 안 잡았다.
        let starbucks = index.drinks(brandID: "starbucks", matching: DrinkQuery("아이스 라떼"))
        XCTAssertEqual(starbucks.first?.name, "아이스 카페 라떼")
        XCTAssertFalse(starbucks.contains { $0.temperature == .hot }, "아이스 검색에 뜨거운 메뉴가 섞임")
        for brandID in ["mega", "compose", "ediya"] {
            let hits = index.drinks(brandID: brandID, matching: DrinkQuery("아이스 라떼"))
            XCTAssertFalse(hits.isEmpty, brandID)
            XCTAssertFalse(hits.contains { $0.temperature == .hot }, brandID)
        }
        XCTAssertFalse(index.search("아이스 라떼").isEmpty)

        // 붙여 쓴 이름의 앞말은 온도 말이 아니다.
        XCTAssertNil(DrinkQuery("아이스크림").temperatureScope)
        XCTAssertNil(DrinkQuery("핫식스 제로").temperatureScope)
        XCTAssertNil(DrinkQuery("아이스").temperatureScope)
    }

    func testIcedAmericanoSlangFindsIcedAmericano() throws {
        let index = CatalogIndex(catalog: try CatalogStore.loadBundled(.kr, from: Bundle(for: Self.self)))

        let starbucks = index.drinks(brandID: "starbucks", matching: DrinkQuery("아아"))
        XCTAssertEqual(starbucks.first?.name, "아이스 카페 아메리카노")
        XCTAssertFalse(starbucks.contains { $0.temperature == .hot }, "아아에 뜨거운 메뉴가 섞임")
        XCTAssertFalse(index.search("아아").isEmpty)
        let scoped = try XCTUnwrap(index.brandMatches("스벅 아아").first)
        XCTAssertEqual(scoped.menuQuery, "아아")

        XCTAssertEqual(index.drinks(brandID: "starbucks", matching: DrinkQuery("아바라")).first?.name, "아이스 바닐라 라떼")
        XCTAssertEqual(index.drinks(brandID: "starbucks", matching: DrinkQuery("자허블")).first?.name, "아이스 자몽 허니 블랙 티")
        XCTAssertFalse(index.drinks(brandID: "starbucks", matching: DrinkQuery("뜨아")).contains { $0.temperature == .iced })
        for (slang, _) in DrinkQuery.menuAliases {
            XCTAssertFalse(index.search(slang).isEmpty, "\(slang)로 아무것도 안 잡힘")
        }
    }

    @MainActor
    func testStarredBrandsLeadInStarOrderAndToggleOff() throws {
        let container = try ModelContainer(for: SharedStore.schema, configurations: ModelConfiguration(isStoredInMemoryOnly: true))
        let context = container.mainContext
        let ids = ["starbucks", "mega", "compose", "ediya", "paik"]

        let start = Date(timeIntervalSince1970: 1_800_000_000)
        context.insert(FavoriteBrand(brandID: "paik", addedAt: start))
        context.insert(FavoriteBrand(brandID: "mega", addedAt: start.addingTimeInterval(60)))
        try context.save()
        var stars = try context.fetch(FetchDescriptor<FavoriteBrand>())
        XCTAssertEqual(Favorites.starredFirst(ids, brandID: { $0 }, favorites: stars), ["paik", "mega", "starbucks", "compose", "ediya"])

        // 다른 나라 브랜드 별표는 이 나라 순서에 끼어들지 않는다.
        try Favorites.toggleBrand("us-starbucks", favorites: stars, in: context)
        stars = try context.fetch(FetchDescriptor<FavoriteBrand>())
        XCTAssertEqual(Favorites.starredFirst(ids, brandID: { $0 }, favorites: stars).prefix(3), ["paik", "mega", "starbucks"])

        try Favorites.toggleBrand("paik", favorites: stars, in: context)
        stars = try context.fetch(FetchDescriptor<FavoriteBrand>())
        XCTAssertFalse(stars.contains { $0.brandID == "paik" }, "별표 해제가 안 됨")
        XCTAssertEqual(Favorites.starredFirst(ids, brandID: { $0 }, favorites: stars), ["mega", "starbucks", "compose", "ediya", "paik"])
    }

    func testShorterNamesBeatPrefixMatches() throws {
        let index = CatalogIndex(catalog: try CatalogStore.loadBundled(.kr, from: Bundle(for: Self.self)))

        // 앞부분 일치를 길이보다 앞에 두면 콜라겐 제품이 코카콜라를 덮는다.
        let hits = index.search("콜라", limit: 100).map(\.name)
        let cola = try XCTUnwrap(hits.firstIndex(of: "코카콜라"), "코카콜라가 상위 100개에 없음")
        XCTAssertLessThan(cola, 10, "코카콜라가 너무 아래: \(hits.prefix(cola + 1))")

        // 떼어 내는 앞말은 띄어 쓴 낱말만: "아이스크림"의 본체는 "크림"이 아니다.
        XCTAssertEqual(DrinkSearchName("아이스크림 카페라떼").core, "아이스크림카페라떼")
        XCTAssertEqual(DrinkSearchName("아이스 카페 라떼").core, "라떼")
        XCTAssertEqual(DrinkSearchName("Caffe Latte").core, "latte")
        XCTAssertEqual(DrinkSearchName("카페").core, "카페", "이름 전체를 떼지는 않는다")
    }

    func testFlagshipDrinksComeFirst() throws {
        let catalog = try CatalogStore.loadBundled(.kr, from: Bundle(for: Self.self))
        let index = CatalogIndex(catalog: catalog)

        // 카탈로그를 다시 빌드해 메뉴 이름이 바뀌면 목록이 조용히 무력해진다.
        for (brandID, names) in CatalogIndex.flagshipMenus {
            let menu = Set(index.drinks(brandID: brandID).map(\.name))
            XCTAssertEqual(names.subtracting(menu), [], "\(brandID) 카탈로그에 없는 대표 메뉴")
        }

        // 2026-11-19 대표님 "콜라 치면 코카콜라가 제일 위에".
        XCTAssertEqual(index.search("콜라").first?.name, "코카콜라")
        XCTAssertEqual(index.search("사이다").first?.name, "칠성사이다")
        XCTAssertEqual(index.search("바나나").first?.name, "바나나맛우유")
        // 온도별로 실린 대표 메뉴는 둘 다 올라온다(어느 쪽이 먼저인지는 카탈로그 순서).
        XCTAssertEqual(index.search("자몽").prefix(2).map(\.name).sorted(), ["아이스 자몽 허니 블랙 티", "자몽 허니 블랙 티"])
        let pearl = try XCTUnwrap(index.search("펄").first)
        XCTAssertTrue(CatalogIndex.flagshipMenus["gongcha"]?.contains(pearl.name) == true, "펄: \(pearl.name)")
        // 이름이 검색어와 같은 메뉴가 대표 메뉴보다 먼저다: "라떼"는 카페 라떼, 그다음 돌체 라떼.
        let lattes = index.search("라떼", limit: 200).map(\.name)
        let plain = try XCTUnwrap(lattes.firstIndex(of: "카페 라떼"))
        let dolce = try XCTUnwrap(lattes.firstIndex(of: "스타벅스 돌체 라떼"))
        let strawberry = try XCTUnwrap(lattes.firstIndex(of: "딸기라떼"), "메가 딸기라떼가 상위 200개에 없음")
        XCTAssertLessThan(plain, dolce)
        XCTAssertLessThan(dolce, strawberry)
    }

    func testTypedKeysFindMenusDespiteTyposAndKeyboardMode() throws {
        let index = CatalogIndex(catalog: try CatalogStore.loadBundled(.kr, from: Bundle(for: Self.self)))
        func first(_ text: String) -> String { DrinkQuery.normalize(index.search(text).first?.name ?? "(없음)") }

        // 두벌식 키 순서: 겹모음·겹받침은 두 키, 된소리·ㅖ는 Shift 키, 조합 중인 낱자도 같은 키.
        XCTAssertEqual(HangulKeys.typed("뗴"), Array("EP".utf8))
        XCTAssertEqual(HangulKeys.typed("닭과"), Array("ekfrrhk".utf8))
        XCTAssertEqual(HangulKeys.typed("콜ㄹ"), Array("zhff".utf8))
        XCTAssertEqual(HangulKeys.typed("ZHFFK"), Array("zhffk".utf8), "Shift가 없는 대문자는 소문자 키")

        // 오타(2026-11-19 대표님 "검색 알고리즘이 별로면 금방 알아채").
        XCTAssertEqual(first("아메리카도"), "아메리카노")
        XCTAssertEqual(first("카페라뗴"), "카페라떼")
        XCTAssertEqual(first("바닐리라떼"), "바닐라라떼")
        // 조합 중인 글자: "콜라"를 치는 사이 "콜ㄹ"에서 결과가 비지 않는다.
        XCTAssertEqual(first("콜ㄹ"), "코카콜라")
        XCTAssertEqual(first("카페라ㄸ"), "카페라떼")
        // 한/영 자판 실수: 영문 자판으로 친 "콜라"·"딸기라떼".
        XCTAssertEqual(first("zhffk"), "코카콜라")
        XCTAssertTrue(first("Ekfrlfkep").contains("딸기라떼"))
        // 글자로 걸리는 검색은 키 셈을 쓰지 않는다: "라떼"는 그대로 카페 라떼가 먼저.
        XCTAssertTrue(first("라떼").hasSuffix("카페라떼"), first("라떼"))
    }

    func testFirstSoundSearch() throws {
        let index = CatalogIndex(catalog: try CatalogStore.loadBundled(.kr, from: Bundle(for: Self.self)))
        func first(_ text: String) -> String { DrinkQuery.normalize(index.search(text).first?.name ?? "(없음)") }

        XCTAssertEqual(HangulKeys.firstSounds("코카콜라zero"), "ㅋㅋㅋㄹzero")
        XCTAssertNil(DrinkQuery("ㅋㅋ콜라").firstSounds, "완성 글자가 섞이면 초성 검색이 아니다")

        // 2026-11-19 대표님 "초성 검색도".
        XCTAssertEqual(first("ㅋㅋㅋㄹ"), "코카콜라")
        XCTAssertEqual(first("ㅋㅋㄹ"), "코카콜라", "대표 메뉴가 앞부분 일치(코코리치)보다 먼저")
        XCTAssertEqual(first("ㅇㅁㄹㅋㄴ"), "아메리카노")
        XCTAssertEqual(first("ㅊㅅㅅㅇㄷ"), "칠성사이다")
        XCTAssertEqual(first("ㅂㄴㄴㅁㅇㅇ"), "바나나맛우유")
        XCTAssertEqual(first("ㅈㅁ ㅎㄴ ㅂㄹㅌ"), "자몽허니블랙티", "띄어 써도 된다")
        // 자음 하나는 이름 맨 앞만 본다.
        let single = index.search("ㅌ", limit: 500)
        XCTAssertFalse(single.isEmpty)
        XCTAssertTrue(single.allSatisfy { $0.searchNames.contains { $0.firstSounds.hasPrefix("ㅌ") } })
    }

    func testScatteredWordsAndSpellingsFindSameDrink() throws {
        let index = CatalogIndex(catalog: try CatalogStore.loadBundled(.kr, from: Bundle(for: Self.self)))

        // 2026-11-18 대표님: "허니자몽"으로 자몽 허니 블랙 티가 안 나왔다.
        for text in ["허니자몽", "허니 자몽", "블랙티 자몽"] {
            let names = index.drinks(brandID: "starbucks", matching: DrinkQuery(text)).map(\.name)
            XCTAssertTrue(names.contains("아이스 자몽 허니 블랙 티"), "\(text): \(names.prefix(5))")
        }
        // 통째로 걸리는 메뉴가 조각으로 걸린 메뉴보다 먼저다.
        let hits = index.search("허니자몽", limit: 500)
        let query = DrinkQuery("허니자몽")
        let firstScattered = hits.firstIndex { query.rank($0.searchNames, temperature: $0.temperature)?.isScattered == true }
        let lastWhole = hits.lastIndex { query.rank($0.searchNames, temperature: $0.temperature)?.isScattered == false }
        if let firstScattered, let lastWhole { XCTAssertLessThan(lastWhole, firstScattered) }
        // 1글자 조각은 쓰지 않는다.
        XCTAssertTrue(index.search("라티").allSatisfy { DrinkQuery.normalize($0.name).contains("라티") || DrinkQuery.normalize($0.nameEn ?? "").contains("라티") })

        // 표기 묶기: 초콜릿↔초코, 그린티↔녹차, 마끼아또↔마키아또.
        XCTAssertEqual(DrinkQuery("초콜릿 라떼").needle, DrinkQuery("초코라떼").needle)
        XCTAssertTrue(index.drinks(brandID: "compose", matching: DrinkQuery("캬라멜마끼아또")).contains { $0.name.contains("마키아또") || $0.name.contains("마끼아또") })
        XCTAssertFalse(index.drinks(brandID: "mega", matching: DrinkQuery("그린티라떼")).isEmpty)
    }

    func testConvenienceStoreSearchIgnoresSpaces() throws {
        let catalog = try CatalogStore.loadBundled(.kr, from: Bundle(for: Self.self))
        let index = CatalogIndex(catalog: catalog)

        let spaced = index.drinks(brandID: "cvs", matching: DrinkQuery("바나나 맛 우유"))
        XCTAssertTrue(spaced.contains { $0.name == "바나나맛우유" }, "띄어 쓴 검색어로 바나나맛우유를 못 찾음")

        let all = index.drinks(brandID: "cvs", matching: DrinkQuery("  "))
        XCTAssertEqual(all.count, index.drinks(brandID: "cvs").count, "공백만 친 검색어는 전체여야 함")
    }
}

/// 미국 카탈로그(`data/catalog-us.json`, SPEC §9.9). 한국과 같은 계약을 지키고 ID가 겹치지 않아야 한다.
final class USCatalogTests: XCTestCase {
    private func load(_ country: MenuCountry) throws -> Catalog {
        try CatalogStore.loadBundled(country, from: Bundle(for: Self.self))
    }

    func testUSCatalogLoadsWithItsOwnBrands() throws {
        let catalog = try load(.us)

        XCTAssertTrue(CatalogStore.supportedSchemaVersions.contains(catalog.schemaVersion), "schema_version \(catalog.schemaVersion)")
        XCTAssertEqual(catalog.brands.map(\.id), ["us-basic", "us-starbucks", "us-dutchbros"])
        // Basic(기본 메뉴)만 사이즈 없이 1잔 1값이다.
        XCTAssertTrue(catalog.brands.filter { $0.id != "us-basic" }.allSatisfy(\.hasSizeChoice))
        let index = CatalogIndex(catalog: catalog)
        for brand in catalog.brands {
            XCTAssertFalse(index.drinks(brandID: brand.id).isEmpty, "\(brand.id) 메뉴가 비었음")
        }
    }

    func testCountryCatalogsShareNoIdentifiers() throws {
        let kr = try load(.kr)
        let us = try load(.us)
        let krServings = Set(kr.drinks.flatMap(\.servings).map(\.id))
        let shared = us.drinks.flatMap(\.servings).map(\.id).filter(krServings.contains)
        XCTAssertTrue(shared.isEmpty, "나라끼리 serving id가 겹침: \(shared.prefix(5))")
        XCTAssertTrue(Set(kr.brands.map(\.id)).isDisjoint(with: us.brands.map(\.id)))
    }

    func testEnglishSearchFindsLattes() throws {
        let index = CatalogIndex(catalog: try load(.us))
        let first = try XCTUnwrap(index.search("latte").first, "latte 검색 결과가 없음")
        XCTAssertTrue(first.name.lowercased().contains("latte"), "맨 위가 라떼가 아님: \(first.name)")
    }
}

/// 그 밖의 지역 카탈로그(`data/catalog-global.json`, 2026-11-28). 영어 기본 메뉴 한 브랜드, 값은 전부 추정.
final class GlobalCatalogTests: XCTestCase {
    private func load() throws -> Catalog {
        try CatalogStore.loadBundled(.global, from: Bundle(for: Self.self))
    }

    func testGlobalCatalogIsBasicOnly() throws {
        let catalog = try load()

        XCTAssertTrue(CatalogStore.supportedSchemaVersions.contains(catalog.schemaVersion), "schema_version \(catalog.schemaVersion)")
        XCTAssertEqual(catalog.brands.map(\.id), ["global-basic"])
        XCTAssertFalse(catalog.brands[0].hasSizeChoice)
        let servings = catalog.drinks.flatMap(\.servings)
        XCTAssertGreaterThanOrEqual(servings.count, 20)
        XCTAssertTrue(servings.allSatisfy { $0.isEstimated && $0.sugarG != nil && $0.caffeineMg != nil })
    }

    func testEnglishSearchFindsLattes() throws {
        let index = CatalogIndex(catalog: try load())
        let first = try XCTUnwrap(index.search("latte").first, "latte 검색 결과가 없음")
        XCTAssertTrue(first.name.lowercased().contains("latte"), "맨 위가 라떼가 아님: \(first.name)")
    }
}

/// 대만 카탈로그(`data/catalog-tw.json`, schema 2). 카페인 구간(`caffeine_range`)을 읽는다.
final class TWCatalogTests: XCTestCase {
    private func load() throws -> Catalog {
        try CatalogStore.loadBundled(.tw, from: Bundle(for: Self.self))
    }

    func testTWCatalogLoadsWithItsOwnBrands() throws {
        let catalog = try load()

        XCTAssertEqual(catalog.schemaVersion, 3)
        XCTAssertEqual(catalog.brands.map(\.id), ["tw-basic", "tw-cama", "tw-kebuke"])
        let index = CatalogIndex(catalog: catalog)
        for brand in catalog.brands {
            XCTAssertFalse(index.drinks(brandID: brand.id).isEmpty, "\(brand.id) 메뉴가 비었음")
        }
    }

    func testCaffeineBandsCarryTheirBound() throws {
        let servings = try load().drinks.flatMap(\.servings)
        let banded = servings.filter { $0.caffeineRange != nil }
        XCTAssertFalse(banded.isEmpty, "구간으로 게시된 카페인이 하나도 없음")
        for serving in banded {
            let range = try XCTUnwrap(serving.caffeineRange)
            XCTAssertEqual(serving.caffeineMg, range.maxMg ?? range.minMg, serving.id)
        }
        let open = try XCTUnwrap(banded.first { $0.caffeineRange?.maxMg == nil }, "201mg 이상 구간이 없음")
        XCTAssertEqual(open.caffeineRange?.numbers, "≥201")
    }

    func testCountryCatalogsShareNoIdentifiers() throws {
        let tw = try load()
        for other in [MenuCountry.kr, .us, .global] {
            let ids = try Set(CatalogStore.loadBundled(other, from: Bundle(for: Self.self)).drinks.flatMap(\.servings).map(\.id))
            XCTAssertTrue(tw.drinks.flatMap(\.servings).allSatisfy { !ids.contains($0.id) }, other.rawValue)
        }
    }
}

/// 영국·아일랜드·캐나다·호주 카탈로그(2026-11-28). 맨 앞은 그 밖의 지역과 같은 영어 기본 메뉴, 뒤로 그 나라 브랜드.
final class EnglishCountryCatalogTests: XCTestCase {
    private let brands: [MenuCountry: [String]] = [
        .gb: ["gb-basic", "gb-caffenero", "gb-pret", "gb-greggs", "gb-timhortons"],
        .ie: ["ie-basic", "ie-insomnia"],
        .ca: ["ca-basic", "ca-starbucks", "ca-boosterjuice"],
        .au: ["au-basic", "au-starbucks", "au-zarraffas"],
    ]

    private func load(_ country: MenuCountry) throws -> Catalog {
        try CatalogStore.loadBundled(country, from: Bundle(for: Self.self))
    }

    func testEachCatalogStartsWithBasicAndHasItsBrands() throws {
        for (country, ids) in brands {
            let catalog = try load(country)
            XCTAssertTrue(CatalogStore.supportedSchemaVersions.contains(catalog.schemaVersion), country.rawValue)
            XCTAssertEqual(catalog.brands.map(\.id), ids)
            let index = CatalogIndex(catalog: catalog)
            for brand in catalog.brands {
                XCTAssertFalse(index.drinks(brandID: brand.id).isEmpty, "\(brand.id) 메뉴가 비었음")
            }
        }
    }

    func testBasicIsTheGlobalListUnderItsOwnBrand() throws {
        let values = { (drinks: [Drink]) in
            Dictionary(uniqueKeysWithValues: drinks.map { ($0.name, $0.servings.map { [$0.sugarG, $0.caffeineMg] }) })
        }
        let global = try values(load(.global).drinks)
        for country in brands.keys {
            let basic = try values(load(country).drinks.filter { $0.brandId == "\(country.rawValue)-basic" })
            XCTAssertEqual(basic, global, country.rawValue)
        }
    }

    func testCountryCatalogsShareNoIdentifiers() throws {
        var seen: [String: MenuCountry] = [:]
        for country in MenuCountry.allCases {
            for serving in try load(country).drinks.flatMap(\.servings) {
                XCTAssertNil(seen[serving.id], "\(serving.id): \(country.rawValue)와 \(seen[serving.id]?.rawValue ?? "")")
                seen[serving.id] = country
            }
        }
    }
}

final class MenuCountryTests: XCTestCase {
    func testDeviceRegionPicksTheCatalogUntilTheUserChooses() {
        XCTAssertEqual(MenuCountry.resolve(storedCode: nil, region: .unitedStates), .us)
        XCTAssertEqual(MenuCountry.resolve(storedCode: nil, region: .taiwan), .tw)
        XCTAssertEqual(MenuCountry.resolve(storedCode: nil, region: .southKorea), .kr)
        XCTAssertEqual(MenuCountry.resolve(storedCode: nil, region: .unitedKingdom), .gb)
        XCTAssertEqual(MenuCountry.resolve(storedCode: nil, region: .ireland), .ie)
        XCTAssertEqual(MenuCountry.resolve(storedCode: nil, region: .canada), .ca)
        XCTAssertEqual(MenuCountry.resolve(storedCode: nil, region: .australia), .au)
        // 카탈로그가 없는 지역·지역 없음은 그 밖의 지역(2026-11-28 전 세계 출시, 전에는 한국).
        XCTAssertEqual(MenuCountry.resolve(storedCode: nil, region: .japan), .global)
        XCTAssertEqual(MenuCountry.resolve(storedCode: nil, region: .germany), .global)
        XCTAssertEqual(MenuCountry.resolve(storedCode: nil, region: nil), .global)
    }

    func testStoredChoiceBeatsTheDeviceRegion() {
        XCTAssertEqual(MenuCountry.resolve(storedCode: "kr", region: .unitedStates), .kr)
        XCTAssertEqual(MenuCountry.resolve(storedCode: "us", region: .southKorea), .us)
        XCTAssertEqual(MenuCountry.resolve(storedCode: "tw", region: .unitedStates), .tw)
        XCTAssertEqual(MenuCountry.resolve(storedCode: "global", region: .southKorea), .global)
        XCTAssertEqual(MenuCountry.resolve(storedCode: "gb", region: .australia), .gb)
        // 카탈로그 없는 나라를 고른 사용자(2026-12-07부터 174곳)는 기기 지역이 카탈로그 나라여도 기본 메뉴다.
        XCTAssertEqual(MenuCountry.resolve(storedCode: "jp", region: .southKorea), .global)
        XCTAssertEqual(MenuCountry.resolve(storedCode: "de", region: .unitedStates), .global)
    }
}

final class RegionTableTests: XCTestCase {
    private let table = RegionTable.bundled

    func testTableIsTheAppStoreTerritories() {
        XCTAssertEqual(table.regions.count, 174)
        XCTAssertEqual(Set(table.regions.map(\.code)).count, 174)
        XCTAssertNil(table.region(code: "cn"), "중국 본토는 판매하지 않는다")
        XCTAssertEqual(table.region(alpha3: "JPN")?.code, "jp")
        XCTAssertEqual(table.region(code: "RU")?.continent, .europe)
        XCTAssertEqual(table.regions(in: .oceania).count, 10)
    }

    func testEveryRegionHasAFlag() {
        for region in table.regions {
            XCTAssertNotNil(UIImage(named: region.flagAsset), region.code)
        }
    }

    func testCatalogCountriesKeepTheirCatalog() {
        for country in MenuCountry.allCases where country != .global {
            XCTAssertEqual(table.region(code: country.rawValue)?.catalog, country)
        }
        XCTAssertEqual(table.region(code: "jp")?.catalog, .global)
    }

    func testNearCountriesComeFirst() throws {
        let japan = try XCTUnwrap(table.region(code: "jp"))
        let locale = Locale(identifier: "en")
        let ordered = table.ordered(table.regions(in: .asia), origin: japan, locale: locale)
        XCTAssertEqual(ordered.first, japan)
        XCTAssertEqual(Set(ordered.prefix(6).map(\.code)), ["jp", "kr", "tw", "hk", "mo", "mn"])
        let names = ordered.dropFirst(6).map { $0.name(in: locale) }
        XCTAssertEqual(names, names.sorted { $0.compare($1, locale: locale) == .orderedAscending })
    }

    func testSearchMatchesLocalEnglishAndCode() {
        let korean = Locale(identifier: "ko")
        XCTAssertEqual(table.search("일본", locale: korean).map(\.code), ["jp"])
        XCTAssertTrue(table.search("japan", locale: korean).map(\.code).contains("jp"))
        XCTAssertTrue(table.search("JP", locale: korean).map(\.code).contains("jp"))
        XCTAssertTrue(table.search("cote", locale: Locale(identifier: "en")).map(\.code).contains("ci"), "악센트 무시")
        XCTAssertTrue(table.search("  ", locale: korean).isEmpty)
    }

    func testStorefrontBeatsTheDeviceRegion() {
        XCTAssertEqual(table.initialRegion(storefrontAlpha3: "DEU", deviceRegion: .southKorea)?.code, "de")
        XCTAssertEqual(table.initialRegion(storefrontAlpha3: nil, deviceRegion: .southKorea)?.code, "kr")
        XCTAssertEqual(table.initialRegion(storefrontAlpha3: "CHN", deviceRegion: .japan)?.code, "jp")
        XCTAssertNil(table.initialRegion(storefrontAlpha3: nil, deviceRegion: nil))
    }

    func testOldGlobalChoiceMovesOnlyForTheNewCountries() {
        XCTAssertEqual(MenuCountry.movedFromGlobal(storedCode: "global", region: .unitedKingdom), .gb)
        XCTAssertEqual(MenuCountry.movedFromGlobal(storedCode: "global", region: .ireland), .ie)
        XCTAssertEqual(MenuCountry.movedFromGlobal(storedCode: "global", region: .canada), .ca)
        XCTAssertEqual(MenuCountry.movedFromGlobal(storedCode: "global", region: .australia), .au)
        XCTAssertNil(MenuCountry.movedFromGlobal(storedCode: "global", region: .japan))
        XCTAssertNil(MenuCountry.movedFromGlobal(storedCode: "global", region: .unitedStates), "global을 직접 고른 미국 사용자")
        XCTAssertNil(MenuCountry.movedFromGlobal(storedCode: "us", region: .unitedKingdom), "다른 나라를 고른 사용자")
        XCTAssertNil(MenuCountry.movedFromGlobal(storedCode: nil, region: .unitedKingdom))
    }

    func testCaffeineAdviceFollowsTheCountry() {
        XCTAssertEqual(MenuCountry.kr.caffeineAdviceMg, 400)
        XCTAssertEqual(MenuCountry.us.caffeineAdviceMg, 400)
        XCTAssertEqual(MenuCountry.tw.caffeineAdviceMg, 300)
        XCTAssertEqual(MenuCountry.global.caffeineAdviceMg, 400)
        for country in [MenuCountry.gb, .ie, .ca, .au] {
            XCTAssertEqual(country.caffeineAdviceMg, 400, country.rawValue)
        }
    }

    @MainActor
    func testFirstSettingsTakeTheRegionsCaffeineAdvice() throws {
        for (region, expected) in [(Locale.Region.taiwan, 300.0), (.unitedStates, 400), (.southKorea, 400), (.germany, 400)] {
            let container = try ModelContainer(
                for: AppSettings.self, configurations: ModelConfiguration(isStoredInMemoryOnly: true)
            )
            let context = container.mainContext
            XCTAssertEqual(try AppSettings.current(in: context, region: region).caffeineLimitMg, expected, region.identifier)
            // 이미 있는 설정은 지역이 달라도 그대로다.
            XCTAssertEqual(try AppSettings.current(in: context, region: .southKorea).caffeineLimitMg, expected)
        }
    }

    func testEveryCountryHasABundledCatalog() throws {
        for country in MenuCountry.allCases {
            XCTAssertNoThrow(try CatalogStore.loadBundled(country, from: Bundle(for: Self.self)), country.rawValue)
        }
    }
}
