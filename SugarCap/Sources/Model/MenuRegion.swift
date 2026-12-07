import Foundation
import StoreKit

/// 메뉴 국가 화면의 대륙(대표님 2026-12-07 세계지도 시안). 묶음은 CLDR territoryContainment를 따르고
/// 아메리카는 남북을 하나로 둔다. 그래서 러시아는 통째로 유럽이다(iOS `Locale.Region.continent`와 같은 데이터).
enum Continent: String, CaseIterable, Codable, Sendable {
    case asia
    case europe
    case americas
    case africa
    case oceania

    var name: String {
        switch self {
        case .asia: String(localized: "아시아")
        case .europe: String(localized: "유럽")
        case .americas: String(localized: "아메리카")
        case .africa: String(localized: "아프리카")
        case .oceania: String(localized: "오세아니아")
        }
    }
}

/// 메뉴 국가로 고를 수 있는 나라 하나. 목록은 App Store 판매 지역 174곳(2026-12-07 ASC 조회, 중국 본토 제외)이고
/// `Resources/regions.json`에 있다. 카탈로그가 있는 일곱 나라는 코드가 `MenuCountry` 값과 같고, 나머지는 `global` 메뉴를 쓴다.
struct MenuRegion: Codable, Hashable, Sendable, Identifiable {
    /// ISO 3166-1 두 글자, 소문자. 저장값(`AppSettings.menuCountryCode`)도 이 코드다.
    let code: String
    /// StoreKit `Storefront.countryCode`(세 글자)와 맞춰 보는 데 쓴다.
    let alpha3: String
    /// CLDR(UN M49) 하위 지역. 가까운 나라를 앞에 세우는 데 쓴다.
    let subregion: String
    let continent: Continent

    var id: String { code }

    var catalog: MenuCountry { MenuCountry(rawValue: code) ?? .global }

    /// 원형 국기(circle-flags, MIT, `Resources/LICENSE-circle-flags.txt`).
    var flagAsset: String { "cf-\(code)" }

    func name(in locale: Locale) -> String {
        locale.localizedString(forRegionCode: code.uppercased()) ?? code.uppercased()
    }
}

struct RegionTable: Sendable {
    let regions: [MenuRegion]

    enum LoadError: Error {
        case missingResource
    }

    static func load(from bundle: Bundle) throws -> RegionTable {
        guard let url = bundle.url(forResource: "regions", withExtension: "json") else {
            throw LoadError.missingResource
        }
        return RegionTable(regions: try JSONDecoder().decode([MenuRegion].self, from: Data(contentsOf: url)))
    }

    /// 앱 번들의 표. 번들에 파일이 없으면 빌드가 잘못된 것이라 바로 멈춘다.
    static let bundled: RegionTable = {
        do {
            return try load(from: .main)
        } catch {
            fatalError("regions.json을 읽지 못함: \(error)")
        }
    }()

    func region(code: String) -> MenuRegion? {
        regions.first { $0.code == code.lowercased() }
    }

    func region(alpha3: String) -> MenuRegion? {
        regions.first { $0.alpha3 == alpha3.uppercased() }
    }

    func regions(in continent: Continent) -> [MenuRegion] {
        regions.filter { $0.continent == continent }
    }

    /// 기준 나라 → 같은 하위 지역 → 같은 대륙 → 나머지. 같은 묶음 안은 그 언어 이름순.
    func ordered(_ list: [MenuRegion], origin: MenuRegion?, locale: Locale) -> [MenuRegion] {
        func rank(_ region: MenuRegion) -> Int {
            guard let origin else { return 3 }
            if region == origin { return 0 }
            if region.subregion == origin.subregion { return 1 }
            if region.continent == origin.continent { return 2 }
            return 3
        }
        let keyed: [(region: MenuRegion, rank: Int, name: String)] = list.map { region in
            (region: region, rank: rank(region), name: region.name(in: locale))
        }
        let sorted = keyed.sorted { lhs, rhs in
            if lhs.rank != rhs.rank {
                return lhs.rank < rhs.rank
            }
            return lhs.name.compare(rhs.name, locale: locale) == .orderedAscending
        }
        return sorted.map { $0.region }
    }

    /// 그 언어 이름, 영어 이름, 두 글자 코드로 찾는다. 대소문자·악센트는 가리지 않는다.
    func search(_ query: String, locale: Locale) -> [MenuRegion] {
        let text = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return [] }
        let english = Locale(identifier: "en")
        let options: String.CompareOptions = [.caseInsensitive, .diacriticInsensitive]
        return regions.filter {
            $0.name(in: locale).range(of: text, options: options) != nil
                || $0.name(in: english).range(of: text, options: options) != nil
                || $0.code.caseInsensitiveCompare(text) == .orderedSame
        }
    }

    /// 처음 보여 줄 나라: App Store 나라(위치 권한 없이 읽힌다), 없으면 기기 지역.
    func initialRegion(storefrontAlpha3: String?, deviceRegion: Locale.Region?) -> MenuRegion? {
        if let storefrontAlpha3, let region = region(alpha3: storefrontAlpha3) {
            return region
        }
        return deviceRegion.flatMap { region(code: $0.identifier) }
    }

    static func storefrontAlpha3() async -> String? {
        await Storefront.current?.countryCode
    }
}
