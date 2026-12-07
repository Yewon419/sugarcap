import Foundation

/// 메뉴 카탈로그의 나라(SPEC §9.9). 나라마다 번들 카탈로그가 따로 있고, 앱은 고른 나라 하나만 읽는다.
/// 앱 언어와는 따로 간다(미국에 사는 한국어 사용자도 미국 메뉴를 고를 수 있다).
/// `global`은 카탈로그가 없는 나라 전부다(2026-11-28 전 세계 출시): 영어 기본 메뉴만 있다.
/// 영국·아일랜드·캐나다·호주(2026-11-28)는 그 나라 브랜드 앞에 같은 영어 기본 메뉴를 둔다.
enum MenuCountry: String, CaseIterable, Sendable {
    case kr
    case us
    case tw
    case gb
    case ie
    case ca
    case au
    case global

    /// 번들 리소스 이름(`data/catalog.json`, `data/catalog-us.json` 등). 한국은 기존 이름을 그대로 쓴다.
    var catalogResourceName: String {
        switch self {
        case .kr: "catalog"
        case .us: "catalog-us"
        case .tw: "catalog-tw"
        case .gb: "catalog-gb"
        case .ie: "catalog-ie"
        case .ca: "catalog-ca"
        case .au: "catalog-au"
        case .global: "catalog-global"
        }
    }

    /// 첫 실행 나라 화면의 큰 글자. 나라는 지역 코드, 그 밖은 "INTL".
    var code: String {
        switch self {
        case .kr, .us, .tw, .gb, .ie, .ca, .au: rawValue.uppercased()
        case .global: "INTL"
        }
    }

    var name: String {
        switch self {
        case .kr: String(localized: "한국")
        case .us: String(localized: "미국")
        case .tw: String(localized: "대만")
        case .gb: String(localized: "영국")
        case .ie: String(localized: "아일랜드")
        case .ca: String(localized: "캐나다")
        case .au: String(localized: "호주")
        case .global: String(localized: "그 밖의 지역")
        }
    }

    /// 카페인 하루 권고량 칩에 붙는 근거 기관(SPEC §3, 미국·대만은 §9.9). 당 50g은 어디나 WHO.
    /// 영국 FSA·캐나다 보건부는 성인 400mg을 권고하고, 호주 FSANZ는 공식 한도 없이 위해 평가 기준으로 400mg을 쓴다.
    var caffeineAdviceNote: String {
        switch self {
        case .kr: String(localized: "식약처 권고")
        case .us: String(localized: "FDA 권고")
        case .tw: String(localized: "대만 식약서 권고")
        case .gb: String(localized: "영국 FSA 권고")
        case .ie: String(localized: "EFSA 권고")
        case .ca: String(localized: "캐나다 보건부 권고")
        case .au: String(localized: "FSANZ 기준")
        case .global: String(localized: "EFSA·FDA 권고")
        }
    }

    /// 그 기관이 권고하는 성인 하루 카페인. 한국 식약처·미국 FDA·유럽 EFSA 400mg, 대만 식약서(食藥署) 300mg.
    var caffeineAdviceMg: Double {
        switch self {
        case .kr, .us, .gb, .ie, .ca, .au, .global: 400
        case .tw: 300
        }
    }

    /// 사용자가 고른 적이 없으면 기기 지역을 따른다. 카탈로그가 없는 지역(지역 없음 포함)은 `global`이다.
    /// 저장값은 고른 나라 코드(`MenuRegion.code`, 2026-12-07부터 174곳)라 카탈로그 없는 나라(예: `jp`)는 `global`이다.
    static func resolve(storedCode: String?, region: Locale.Region?) -> MenuCountry {
        if let storedCode {
            return MenuCountry(rawValue: storedCode) ?? .global
        }
        switch region {
        case .unitedStates: return .us
        case .taiwan: return .tw
        case .southKorea: return .kr
        case .unitedKingdom: return .gb
        case .ireland: return .ie
        case .canada: return .ca
        case .australia: return .au
        default: return .global
        }
    }

    /// 나라가 생기기 전 빌드(1.1.5 TestFlight 573까지)는 이 네 지역 사용자에게 `global`을 저장했다.
    /// 저장값이 `global`이고 기기 지역이 이제 카탈로그가 있는 나라면 그 나라를 돌려준다. 한 번만 부른다(`SugarCapApp`).
    static func movedFromGlobal(storedCode: String?, region: Locale.Region?) -> MenuCountry? {
        guard storedCode == MenuCountry.global.rawValue else { return nil }
        let regional = resolve(storedCode: nil, region: region)
        return [MenuCountry.gb, .ie, .ca, .au].contains(regional) ? regional : nil
    }
}
