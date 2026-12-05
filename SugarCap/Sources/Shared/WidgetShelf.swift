import Foundation

/// Large 위젯 아래 선반의 음료 한 칸(SPEC §4.6, 시안 design/proto/widget-large.html A 대표님 2026-11-09 확정).
/// 위젯은 카탈로그를 읽지 않는다(1.7만 행). 앱이 카탈로그로 풀어 둔 값을 공용 저장소에 쓰고, 위젯은 이 값으로 1잔을 기록한다.
struct ShelfDrink: Codable, Equatable, Identifiable {
    /// `DrinkKey.make`.
    let key: String
    let servingID: String
    let variantLabel: String?
    let name: String
    let brandName: String
    let sizeLabel: String
    /// 1잔 값. nil은 브랜드 미공개.
    let sugarG: Double?
    let caffeineMg: Double?
    let estimated: Bool
    /// 액체 색 "#RRGGBB". 옛 카탈로그엔 없다.
    let liquidHex: String?
    /// 이용 기록(`entry_logged`)의 `brandID`.
    var brandID: String?
    /// `Entry.estimatedOnly`. 옛 선반 데이터엔 없다.
    var estimatedOnly: String? = nil

    var id: String { key }

    /// 앱 기록 시트의 즐겨찾기 `+`와 같은 기록(`ServingSelection.makeEntry`, 수량 1).
    func makeEntry(at date: Date) -> Entry {
        Entry(
            servingID: servingID,
            variantLabel: variantLabel,
            quantity: 1,
            loggedAt: date,
            sugarG: sugarG,
            caffeineMg: caffeineMg,
            estimated: estimated,
            estimatedOnly: estimatedOnly.flatMap(CupSide.init(rawValue:)),
            drinkName: name,
            brandName: brandName,
            sizeLabel: sizeLabel
        )
    }
}

/// 위젯에서 기록한 잔의 이용 기록. 위젯은 이용 기록을 못 보내서 공용 저장소에 쌓고 앱이 앞으로 올 때 보낸다.
struct WidgetEntryEvent: Codable, Equatable {
    let brandID: String?
    let at: Date
}

/// 위젯 선반에서 마지막으로 기록한 1잔. 기록 뒤 `WidgetShelf.undoWindow` 동안 그 칸이 되돌리기 버튼이 된다.
struct WidgetRecord: Codable, Equatable {
    let entryID: UUID
    let key: String
    let at: Date

    var undoUntil: Date { at.addingTimeInterval(WidgetShelf.undoWindow) }
}

enum WidgetShelf {
    static let limit = 4
    /// 앱 되돌리기 안내(약 10초)와 같은 길이.
    static let undoWindow: TimeInterval = 10
    private static let storeKey = "widgetShelf"
    private static let recordKey = "widgetShelfRecord"
    private static let eventsKey = "widgetShelfEvents"

    static func appendEvent(_ event: WidgetEntryEvent, to store: UserDefaults) throws {
        try saveEvents(try loadEvents(from: store) + [event], to: store)
    }

    /// 쌓인 이용 기록을 꺼내고 비운다.
    static func takeEvents(from store: UserDefaults) throws -> [WidgetEntryEvent] {
        let events = try loadEvents(from: store)
        store.removeObject(forKey: eventsKey)
        return events
    }

    private static func loadEvents(from store: UserDefaults) throws -> [WidgetEntryEvent] {
        guard let data = store.data(forKey: eventsKey) else { return [] }
        return try JSONDecoder().decode([WidgetEntryEvent].self, from: data)
    }

    private static func saveEvents(_ events: [WidgetEntryEvent], to store: UserDefaults) throws {
        store.set(try JSONEncoder().encode(events), forKey: eventsKey)
    }

    static func loadRecord(from store: UserDefaults) throws -> WidgetRecord? {
        guard let data = store.data(forKey: recordKey) else { return nil }
        return try JSONDecoder().decode(WidgetRecord.self, from: data)
    }

    static func saveRecord(_ record: WidgetRecord?, to store: UserDefaults) throws {
        guard let record else {
            store.removeObject(forKey: recordKey)
            return
        }
        store.set(try JSONEncoder().encode(record), forKey: recordKey)
    }

    /// 선반 후보 키: 즐겨찾기(별표한 순) → 최근 마신 음료(최신순), 겹치지 않게.
    /// 카탈로그에서 안 풀리는 키(사라진 메뉴)가 섞여도 4칸이 차게 최근은 넉넉히 둔다.
    static func candidates(favoriteKeys: [String], recentKeysNewestFirst: [String]) -> [String] {
        favoriteKeys
            + RecentDrinks.pick(keysNewestFirst: recentKeysNewestFirst, favorites: Set(favoriteKeys), limit: limit * 2)
    }

    /// 후보를 앞에서부터 풀어 최대 `limit`칸. 풀리지 않는 키는 `resolve`가 nil로 뺀다.
    static func pick(_ candidates: [String], resolve: (String) -> ShelfDrink?) -> [ShelfDrink] {
        Array(candidates.lazy.compactMap(resolve).prefix(limit))
    }

    static func load(from store: UserDefaults) throws -> [ShelfDrink] {
        guard let data = store.data(forKey: storeKey) else { return [] }
        return try JSONDecoder().decode([ShelfDrink].self, from: data)
    }

    static func save(_ drinks: [ShelfDrink], to store: UserDefaults) throws {
        store.set(try JSONEncoder().encode(drinks), forKey: storeKey)
    }
}
