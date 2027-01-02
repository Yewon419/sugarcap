#if DEBUG
import Foundation

/// CI 스크린샷용 추천 입력(`-screenshotRecommend coffee|fruit`, Debug 빌드만). 저장하지 않고 추천 계산에만 넣는다.
/// 데모 기록(`DemoData`)은 카탈로그 음료가 아니라 취향이 안 잡힌다. 시각은 오후 3시로 고정한다(저녁 규칙이 섞이지 않게).
struct RecommendSample {
    let logs: [DrinkLog]
    let now: Date

    private typealias Habit = (brandID: String, name: String, daysAgo: [Int])

    private static let habits: [String: [Habit]] = [
        "coffee": [
            ("starbucks", "아이스 스타벅스 돌체 라떼", [1, 2, 5]),
            ("starbucks", "아이스 카페 아메리카노", [1, 2, 3, 5, 6]),
            ("starbucks", "자바 칩 프라푸치노", [3, 8]),
            ("gongcha", "블랙 밀크티 + 펄", [4, 7]),
        ],
        "fruit": [
            ("mega", "자몽에이드", [1, 3, 5, 8]),
            ("mega", "딸기라떼", [2, 6]),
            ("mega", "골드망고스무디", [4, 9]),
            ("mega", "복숭아아이스티", [2, 5]),
        ],
    ]

    static func current(catalog: CatalogIndex, now: Date) -> RecommendSample? {
        guard let name = UserDefaults.standard.string(forKey: "screenshotRecommend"), let rows = habits[name],
            let afternoon = Calendar.current.date(bySettingHour: 15, minute: 0, second: 0, of: now)
        else { return nil }
        let logs = rows.flatMap { habit -> [DrinkLog] in
            guard let drink = catalog.drinks(brandID: habit.brandID).first(where: { $0.name == habit.name }),
                let quick = QuickDrink(firstServingOf: drink, catalog: catalog)
            else { return [] }
            return habit.daysAgo.map { DrinkLog(key: quick.key, loggedAt: afternoon.addingTimeInterval(-86_400 * Double($0))) }
        }
        return RecommendSample(logs: logs, now: afternoon)
    }
}
#endif
