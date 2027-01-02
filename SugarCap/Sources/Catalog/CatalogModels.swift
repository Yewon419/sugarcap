import Foundation

/// `data/catalog.json`의 디코딩 모델. 필드 정의와 불변식의 계약서는 `data/SCHEMA.md`다.
/// snake_case는 디코더의 `.convertFromSnakeCase`가 처리한다.
struct Catalog: Decodable {
    let schemaVersion: Int
    let builtAt: String
    let brands: [Brand]
    let drinks: [Drink]

    /// `built_at`은 UTC ISO 8601. 설정 화면의 "데이터 갱신 날짜"와
    /// 원격 갱신 비교(§2.3)가 이 값을 쓴다.
    var builtAtDate: Date? {
        ISO8601DateFormatter().date(from: builtAt)
    }
}

struct Brand: Decodable, Identifiable, Hashable {
    let id: String
    let name: String
    /// 이 브랜드 수치가 어느 잔 기준인지. 상세 화면에 그대로 노출한다.
    let servingNote: String
    /// false면 해당 브랜드의 drink는 serving이 정확히 1개다(수집 단계 검증이 강제).
    let hasSizeChoice: Bool

    /// 영양정보를 공개하지 않아 값이 통째 추정인 브랜드(SPEC §2 예외). 나라마다 기본 메뉴(`basic`, `us-basic` 등)와 한국 세 곳.
    var publishesNothing: Bool {
        id == "basic" || id.hasSuffix("-basic") || ["bluebottle", "amasvin", "oozy"].contains(id)
    }

    /// 메뉴 화면에 보일 잔 기준 안내. 추정치 안내뿐인 브랜드는 보이지 않고 설정 > 메뉴 상세정보에서만 본다(대표님 2026-12-12).
    var shownServingNote: String? {
        publishesNothing ? nil : servingNote
    }
}

struct Drink: Decodable, Identifiable, Hashable {
    let id: String
    let brandId: String
    let name: String
    let nameEn: String?
    /// 브랜드의 자체 분류명. 표준화하지 않는다.
    let category: String
    let temperature: Temperature
    /// 썸네일 액체 색 "#RRGGBB"(SPEC §9.7). 이름으로 고른 표시용 값이다. 옛 형식 카탈로그엔 없다.
    let liquidColor: String?
    let servings: [Serving]
    /// 표준 분류(SPEC §9.12, `docs/TAXONOMY.md`). 한국 카페 메뉴에만 있고, 편의점·해외·정체 모를 메뉴는 nil.
    let taxonomy: DrinkTaxonomy?

    enum Temperature: String, Decodable {
        case hot
        case iced
        /// 브랜드가 온도를 구분해 게시하지 않았다는 뜻이다. "둘 다 가능"이 아니다.
        case both
    }
}

/// 값은 enum이 아니라 문자열로 읽는다. 파이프라인이 유형을 늘려도 옛 앱이 카탈로그 전체 디코딩에 실패하지 않게.
struct DrinkTaxonomy: Decodable, Hashable {
    let family: String
    let type: String
    let flavors: [String]
    let components: [String]
    let caffeineSource: String
    let sweetness: String
    /// 이 메뉴가 디카페인 짝인 원래 메뉴의 drink id.
    let decafOf: String?
    /// 이 메뉴가 제로 짝인 원래 메뉴의 drink id.
    let zeroOf: String?

    private enum CodingKeys: String, CodingKey {
        case family, type, flavors, components, caffeineSource, sweetness, decafOf, zeroOf
    }

    init(from decoder: any Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        family = try container.decode(String.self, forKey: .family)
        type = try container.decode(String.self, forKey: .type)
        flavors = try container.decodeIfPresent([String].self, forKey: .flavors) ?? []
        components = try container.decodeIfPresent([String].self, forKey: .components) ?? []
        caffeineSource = try container.decode(String.self, forKey: .caffeineSource)
        sweetness = try container.decode(String.self, forKey: .sweetness)
        decafOf = try container.decodeIfPresent(String.self, forKey: .decafOf)
        zeroOf = try container.decodeIfPresent(String.self, forKey: .zeroOf)
    }
}

struct Serving: Decodable, Identifiable, Hashable {
    let id: String
    let sizeLabel: String
    /// 브랜드가 게시한 컵용량. 미게시는 nil — ml 환산·추정은 하지 않는다.
    let volumeMl: Int?
    /// nil은 0이 아니라 "브랜드 미공개"다(SCHEMA.md "null 값 처리").
    let sugarG: Double?
    /// nil은 "브랜드 미공개". 변형이 있으면 첫 변형 값과 같다.
    let caffeineMg: Double?
    /// 원두 선택에 따라 카페인이 갈리는 경우만. 현재 더벤티뿐이다.
    let caffeineVariants: [CaffeineVariant]
    /// 브랜드가 숫자 대신 구간으로 게시한 카페인(대만, schema 2). 있으면 `caffeineMg`는 구간의 위 끝,
    /// 위가 열린 구간("201mg 이상")이면 아래 끝이다. schema 1 파일엔 키가 없어 nil이다.
    let caffeineRange: CaffeineRange?
    /// 참이면 당·카페인은 브랜드 게시값이 아니라 다른 카페 같은 메뉴로 낸 추정치다(schema 3, SPEC §2 예외).
    /// 게시값이면 키가 없어 nil이다.
    let estimated: Bool?
    /// 게시하는 브랜드의 빈 칸만 추정으로 채웠을 때 채운 면("sugar"·"caffeine", SPEC §2.1 2026-12-01).
    /// 통째 추정 브랜드와 게시값엔 키가 없어 nil이다. 옛 앱은 이 키를 모르고 `estimated`만 본다.
    let estimatedSides: [String]?

    var isEstimated: Bool { estimated == true }

    /// 한 면만 추정이면 그 면. 두 면 다 추정이거나 통째 추정이면 nil.
    var estimatedOnly: CupSide? {
        guard isEstimated, let estimatedSides, estimatedSides.count == 1 else { return nil }
        return CupSide(rawValue: estimatedSides[0])
    }

    func isEstimated(_ side: CupSide) -> Bool {
        isEstimated && (estimatedOnly ?? side) == side
    }
}

struct CaffeineRange: Decodable, Hashable {
    let minMg: Double
    /// nil이면 위가 열린 구간("201mg 이상").
    let maxMg: Double?

    /// "101–200", "≤100", "≥201". 대만 표기를 기호로 그대로 쓴다(언어마다 바꿀 말이 없다).
    var numbers: String {
        guard let maxMg else { return "≥\(Amount.number(minMg))" }
        return minMg == 0 ? "≤\(Amount.number(maxMg))" : "\(Amount.number(minMg))–\(Amount.number(maxMg))"
    }
}

struct CaffeineVariant: Decodable, Hashable {
    let label: String
    let caffeineMg: Double
}
