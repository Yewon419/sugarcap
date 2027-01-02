import Foundation

/// 추천 이유 한 줄. 유형·대분류·맛 이름은 `docs/TAXONOMY.md` §3 표시명을 따른다.
enum RecommendationText {
    static func reason(_ reason: RecommendationReason) -> String {
        let usual = String(localized: "자주 마시는 음료")
        switch reason {
        case .usual: return usual
        case .type(let id): return typeName(id).map { String(localized: "자주 마시는 \($0)") } ?? usual
        case .family(let id): return familyName(id).map { String(localized: "자주 마시는 \($0)") } ?? usual
        case .flavor(let id): return flavorName(id).map { String(localized: "자주 마시는 \($0) 맛") } ?? usual
        case .light: return String(localized: "가벼운 한 잔")
        case .flagship: return String(localized: "대표 메뉴")
        }
    }

    /// 이름이 없는 유형(`other`)은 nil.
    static func typeName(_ id: String) -> String? {
        switch id {
        case "americano": return String(localized: "아메리카노")
        case "espresso": return String(localized: "에스프레소")
        case "brewed": return String(localized: "드립커피")
        case "cold_brew": return String(localized: "콜드브루")
        case "cafe_latte": return String(localized: "카페라떼")
        case "flat_white": return String(localized: "플랫화이트")
        case "cappuccino": return String(localized: "카푸치노")
        case "flavored_latte": return String(localized: "향 라떼")
        case "caramel_macchiato": return String(localized: "카라멜마키아또")
        case "mocha": return String(localized: "모카")
        case "sweet_milk_latte": return String(localized: "돌체·연유라떼")
        case "cream_coffee": return String(localized: "크림커피")
        case "cold_brew_latte": return String(localized: "콜드브루 라떼")
        case "sparkling_coffee": return String(localized: "커피 에이드")
        case "instant_coffee": return String(localized: "믹스커피")
        case "hot_tea": return String(localized: "잎차·허브티")
        case "fruit_tea": return String(localized: "과일청 차")
        case "iced_tea": return String(localized: "아이스티")
        case "grain_tea": return String(localized: "곡물·한방차")
        case "milk_tea": return String(localized: "밀크티")
        case "bubble_tea": return String(localized: "버블티")
        case "chai_latte": return String(localized: "차이라떼")
        case "matcha_latte": return String(localized: "말차·녹차라떼")
        case "tea_latte": return String(localized: "티라떼")
        case "chocolate": return String(localized: "초코 음료")
        case "grain_latte": return String(localized: "곡물라떼")
        case "fruit_latte": return String(localized: "과일라떼")
        case "steamed_milk": return String(localized: "스팀 밀크")
        case "coffee_frappe": return String(localized: "커피 프라페")
        case "non_coffee_frappe": return String(localized: "논커피 프라페")
        case "smoothie": return String(localized: "과일 스무디")
        case "yogurt_smoothie": return String(localized: "요거트 스무디")
        case "shake": return String(localized: "쉐이크")
        case "ade": return String(localized: "에이드")
        case "refresher": return String(localized: "리프레셔")
        case "soda": return String(localized: "탄산음료")
        case "fresh_juice": return String(localized: "생과일주스")
        case "bottled_juice": return String(localized: "병·팩 주스")
        case "drinking_yogurt": return String(localized: "드링킹 요거트")
        case "fermented": return String(localized: "유산균음료")
        case "milk": return String(localized: "우유")
        case "flavored_milk": return String(localized: "가공우유")
        case "soy_milk": return String(localized: "두유")
        case "energy_drink": return String(localized: "에너지드링크")
        case "energy_mix": return String(localized: "에너지 음료")
        case "water": return String(localized: "생수·탄산수")
        case "traditional": return String(localized: "식혜·수정과")
        case "ginseng": return String(localized: "인삼·홍삼")
        default: return nil
        }
    }

    static func familyName(_ id: String) -> String? {
        switch id {
        case "coffee": return String(localized: "커피")
        case "tea": return String(localized: "티")
        case "milk_tea": return String(localized: "밀크티·티라떼")
        case "non_coffee_latte": return String(localized: "논커피 라떼")
        case "blended": return String(localized: "블렌디드")
        case "ade_soda": return String(localized: "에이드·탄산")
        case "juice": return String(localized: "주스")
        case "yogurt": return String(localized: "요거트·발효")
        case "milk": return String(localized: "우유·두유")
        case "energy": return String(localized: "에너지")
        default: return nil
        }
    }

    static func flavorName(_ id: String) -> String? {
        switch id {
        case "vanilla": return String(localized: "바닐라")
        case "caramel": return String(localized: "카라멜")
        case "hazelnut": return String(localized: "헤이즐넛")
        case "chocolate": return String(localized: "초코")
        case "matcha": return String(localized: "말차")
        case "strawberry": return String(localized: "딸기")
        case "grapefruit": return String(localized: "자몽")
        case "lemon": return String(localized: "레몬")
        case "yuzu": return String(localized: "유자")
        case "peach": return String(localized: "복숭아")
        case "mango": return String(localized: "망고")
        case "blueberry": return String(localized: "블루베리")
        case "grape": return String(localized: "포도")
        case "apple": return String(localized: "사과")
        case "citron": return String(localized: "감귤")
        case "orange": return String(localized: "오렌지")
        case "cherry": return String(localized: "체리")
        case "plum": return String(localized: "자두·매실")
        case "banana": return String(localized: "바나나")
        case "coconut": return String(localized: "코코넛")
        case "mint": return String(localized: "민트")
        case "earl_grey": return String(localized: "얼그레이")
        case "chamomile": return String(localized: "캐모마일")
        case "honey": return String(localized: "꿀")
        case "brown_sugar": return String(localized: "흑당")
        case "sweet_potato": return String(localized: "고구마")
        case "grain": return String(localized: "곡물")
        case "cinnamon": return String(localized: "시나몬")
        case "pistachio": return String(localized: "피스타치오")
        default: return nil
        }
    }
}
