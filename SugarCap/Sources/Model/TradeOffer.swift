import Foundation
import SwiftData

/// 캐릭터가 들고 온 거래 제안 1건(SPEC §4.10). 병뚜껑을 내고 잔 세트를 받는다.
/// 수락한 행이 "가진 잔"과 "쓴 병뚜껑"의 근거다. 결정해도 행은 남긴다.
@Model
final class TradeOffer {
    @Attribute(.unique) var id: UUID
    /// `TradeItem.id`(= 잔 세트 id).
    var itemID: String
    /// `CupSide.rawValue`. 상품 주인 면.
    var side: String
    /// 병뚜껑 개수. 제안할 때 정해 둔다.
    var price: Int
    var offeredAt: Date
    var decidedAt: Date?
    /// nil = 아직 안 정함.
    var accepted: Bool?
    /// 결정할 때 한 번 정해 저장한다(거절 3~4일, 수락 2~4주 뒤). 다시 계산하지 않는다.
    var nextOfferAt: Date?

    init(itemID: String, side: CupSide, price: Int, offeredAt: Date) {
        id = UUID()
        self.itemID = itemID
        self.side = side.rawValue
        self.price = price
        self.offeredAt = offeredAt
    }

    var cupSide: CupSide? { CupSide(rawValue: side) }
    var isAccepted: Bool { accepted == true }
}

/// 거래 상품 = 잔 세트. 주인 면에서만 쓴다(대표님 2026-10-24 "산 잔은 주인 면만").
struct TradeItem: Sendable, Identifiable {
    /// 잔 세트 id(`cup-<id>-<단계>` 에셋).
    let id: String
    let side: CupSide

    var dropAsset: String { "drop-\(id)" }

    var name: String {
        switch id {
        case "choco-frappe": return String(localized: "초코 프라페")
        case "cafe-latte": return String(localized: "카페라떼")
        case "matcha": return String(localized: "말차 라떼")
        case "mango": return String(localized: "망고 스무디")
        case "einspanner": return String(localized: "아인슈페너")
        case "grape": return String(localized: "청포도 에이드")
        case "glass-soda": return String(localized: "유리 과일 소다")
        case "glass-beans": return String(localized: "유리 원두")
        case "peach-tea": return String(localized: "복숭아 아이스티")
        case "grapefruit": return String(localized: "자몽 에이드")
        case "blue-lemonade": return String(localized: "블루 레몬에이드")
        case "brown-sugar": return String(localized: "흑당 라떼")
        case "caramel-macchiato": return String(localized: "카라멜 마키아또")
        default: return id
        }
    }
}

/// 상품 목록(§4.10). 상품은 여기에만 더한다.
/// 순서 = 튜토리얼 우선순위. 첫 선물(딸기)은 로슈가 주니까 첫 거래는 카인 차례다(대표님 2026-10-24).
enum TradeCatalog {
    static let items = [
        TradeItem(id: "cafe-latte", side: .caffeine), TradeItem(id: "choco-frappe", side: .sugar),
        TradeItem(id: "matcha", side: .caffeine), TradeItem(id: "mango", side: .sugar),
        TradeItem(id: "einspanner", side: .caffeine), TradeItem(id: "grape", side: .sugar),
        TradeItem(id: "brown-sugar", side: .caffeine), TradeItem(id: "peach-tea", side: .sugar),
        TradeItem(id: "caramel-macchiato", side: .caffeine), TradeItem(id: "grapefruit", side: .sugar),
        TradeItem(id: "blue-lemonade", side: .sugar),
    ]

    /// 2026 특전 유리 공예 잔(2026-11-05). 거래 제안·도장 룰렛에는 안 나와 `items`와 따로 둔다. 잔 조회(`item`)는 둘 다 본다.
    static let perks = [TradeItem(id: "glass-soda", side: .sugar), TradeItem(id: "glass-beans", side: .caffeine)]

    static func item(_ id: String) -> TradeItem? {
        (items + perks).first { $0.id == id }
    }

    /// 첫 거래 상품. 기록하는 면 중 목록 앞의 것. 튜토리얼 병뚜껑도 이 상품 주인이 가져온다.
    static func tutorialItem(tracked: [CupSide]) -> TradeItem? {
        items.first { tracked.contains($0.side) }
    }
}
