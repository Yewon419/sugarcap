import SwiftData
import SwiftUI

/// 주 화면(SPEC §4.9). 먹이기 화면을 닫으면 오늘 화면 대신 뜨는 추이처럼 생긴 별도 화면.
/// 머리줄 → "남긴 당" → 큰 숫자 → 식탁 위 그 주 잔 7개와 캐릭터. 두 가지로 뜬다.
/// - 기준 지킨 주 축하(2026-10-12, 강화 2026-12-09): 다섯 번째 지킨 날을 마감한 자리에서. 월→마감 날 잔이 차례로 튀며
///   큰 숫자가 그날 남긴 양만큼 올라가고, 마감 날 잔과 함께 "주 목표 달성!"이 멈춘다(스크램블). 그 순간 팡파레·색종이와
///   캐릭터가 세 번 방방. 두 면이면 당 → 카페인으로 넘겨 한 번 더 하고, 끝에 로슈가 카인 옆으로 올라와 같이 뛴다.
///   선물을 든 캐릭터 면에서 "○○가 선물을 챙겨 왔어요." 한 줄.
/// - 못 지킨 주 요약(2026-12-09): 일요일을 마감했는데 다섯 날을 못 채운 주(마감한 날 2일 이상). 지킨 날 잔만 튀고
///   "지킨 날 3 / 5"에 멈춘다. 팡파레·색종이 없이 캐릭터가 한 번 가볍게. 아래에 제일 많이 넘긴 날·지난주와 비교.
///   지킨 날이 0일이면 큰 숫자를 뺀다(대표님 2026-12-11).
/// 아무 데나 누르면 시계가 부드럽게 빨라진다(뚝 건너뛰지 않는다). 뒤로 가기는 없다(전체 화면).
struct WeekKeptCelebration: Identifiable, Equatable {
    enum Outcome: Equatable {
        case kept
        /// `lastWeekKept`: 바로 앞 주 지킨 날. 그 주에 마감이 없었으면 nil.
        case summary(lastWeekKept: Int?)
    }

    let id = UUID()
    /// 이 화면을 연 마감 날(축하 = 다섯 번째 지킨 날, 요약 = 일요일).
    let closed: DayKey
    /// 보여 줄 면(기록하는 면, 당 → 카페인 순).
    let sides: [CupSide]
    /// 선물을 들고 오는 캐릭터의 면. 끝나면 이쪽 오늘 화면을 띄운다.
    let carrier: CupSide
    let outcome: Outcome
    /// 그 주 월~일 칸(`GiftMath.weekSlots`). 지킨 날 잔만 튄다.
    let slots: [GiftMath.WeekSlot]

    var isSummary: Bool { outcome != .kept }
    var keptDays: Int { slots.filter { $0 == .kept }.count }

    /// 마감 날의 칸 번호(월 0 ~ 일 6).
    var closedIndex: Int { GiftMath.weekStart(of: closed).days(until: closed) }

    /// 기록 없이 보여 줄 때(설정 테스트 카드·CI 스크린샷): 마감 날까지 다 지킨 칸.
    static func demoSlots(closed: DayKey) -> [GiftMath.WeekSlot] {
        let index = GiftMath.weekStart(of: closed).days(until: closed)
        return (0 ..< 7).map { $0 <= index ? .kept : .upcoming }
    }
}

/// 주 화면 시간표. `t` = 시작 뒤 초(가속된 시계). 전부 `t`의 순수 함수다.
enum WeekKeptTimeline {
    /// 첫 면은 화면이 올라온 뒤 잠깐 그대로 보여 주고, 다음 면은 넘어오자마자 시작한다.
    static let firstLead = 0.4
    static let nextLead = 0.2
    static let scrambleLength = 0.4
    static let stagger = 0.05
    /// 잔이 월→일 차례로 튀는 간격과 한 번 튀는 길이(대표님 2026-12-09 "쌓아 올리기").
    static let cupGap = 0.11
    static let cupPop = 0.32
    /// 마감 날 잔이 튀기 시작한 뒤 글자가 멈추기까지.
    static let lockAfterLastCup = 0.12
    /// 글자가 멈춘 뒤 점프·팡파레(요약은 아래 두 줄)가 다 끝날 때까지.
    static let keptHold = 1.9
    static let summaryHold = 1.7
    static let slide = 0.5
    /// 두 면을 다 지킨 축하의 마무리: 로슈가 올라오고(`finaleRise`) 둘이 같이 크게 한 번(`finaleJumpAt`부터).
    static let finale = 1.5
    static let finaleRise = 0.35
    static let finaleJumpAt = 0.5
    /// 한마디·요약 줄이 올라오는 때(글자가 멈춘 뒤).
    static let lineAt = 0.6
    static let rowsAt = 0.15

    /// 두 면이면 시계를 이만큼 빨리 돌린다(대표님 "조금 빠른 모션").
    static func baseRate(sides: Int) -> Double { sides > 1 ? 1.25 : 1 }

    static func lead(page: Int) -> Double { page == 0 ? firstLead : nextLead }

    /// 잔 하나가 튀기 시작하는 시각(면 시작 기준).
    static func cupStart(_ index: Int, lead: Double) -> Double { lead + cupGap * Double(index) }

    /// 글자가 다 멈추는 시각(면 시작 기준) = 마감 날 잔이 튄 직후.
    static func lockAt(lead: Double, closedIndex: Int) -> Double {
        cupStart(closedIndex, lead: lead) + lockAfterLastCup
    }

    struct Plan: Equatable {
        /// 면마다 시작 시각과 멈춤 시각(전체 시계 기준).
        var starts: [Double]
        var locks: [Double]
        var hold: Double
        /// 마무리가 시작하는 시각(마무리가 없으면 `end`와 같다).
        var finaleAt: Double
        var end: Double
    }

    static func plan(sides: Int, closedIndex: Int, hold: Double, finale: Double) -> Plan {
        var starts: [Double] = []
        var locks: [Double] = []
        var cursor = 0.0
        let count = max(sides, 1)
        for index in 0 ..< count {
            starts.append(cursor)
            let lock = cursor + lockAt(lead: lead(page: index), closedIndex: closedIndex)
            locks.append(lock)
            cursor = lock + hold + (index < count - 1 ? slide : 0)
        }
        return Plan(starts: starts, locks: locks, hold: hold, finaleAt: cursor, end: cursor + finale)
    }

    /// 넘긴 쪽 수(소수). 멈춘 뒤 `hold`가 지나면 다음 쪽으로 미끄러진다.
    static func page(_ t: Double, plan: Plan) -> Double {
        var page = 0.0
        for lock in plan.locks.dropLast() {
            page += Motion.seg(t, lock + plan.hold, lock + plan.hold + slide, Ease.power3InOut)
        }
        return page
    }

    /// 잔 하나(면 시작 기준 `t`). 지킨 날만 14pt 통 튀고 착지에서 살짝 눌린다. `ink`는 잔 아래 숫자 진하기(0.22 → 1).
    static func cup(_ t: Double, index: Int, lead: Double, kept: Bool) -> (lift: Double, squash: Double, ink: Double) {
        let start = cupStart(index, lead: lead)
        let ink: Double = 0.22 + 0.78 * Motion.seg(t, start, start + 0.15)
        guard kept else { return (0, 0, ink) }
        let p = Motion.seg(t, start, start + cupPop)
        let lift: Double = p > 0 && p < 1 ? 14 * sin(Double.pi * p) : 0
        let land = Motion.seg(t, start + cupPop, start + cupPop + 0.12)
        let squash: Double = land > 0 && land < 1 ? sin(Double.pi * land) : 0
        return (lift, squash, ink)
    }

    /// 큰 숫자: 잔이 튈 때마다 그날 남긴 양이 더해진다(면 시작 기준 `t`).
    static func countUp(_ t: Double, lefts: [Double], lead: Double) -> Double {
        var total = 0.0
        for (index, left) in lefts.enumerated() {
            let start = cupStart(index, lead: lead)
            total += left * Motion.seg(t, start, start + 0.18, Ease.power2Out)
        }
        return total
    }

    /// 바닥에서 시작해 세 번 방방(점점 낮게). `u` = 글자가 멈춘 뒤 초. 반환: 뜬 정도(키 대비), 눌림(+ 납작, - 길쭉).
    /// 첫 도약 직전에 살짝 웅크렸다가 멈추는 순간 발이 떨어진다. 회전 없음(카인 360도 금지 규칙).
    static func jump(_ u: Double) -> (lift: Double, squash: Double) {
        hops(u, [(0, 0.42, 0.3), (0.52, 0.34, 0.18), (0.96, 0.28, 0.1)])
    }

    /// 요약: 가볍게 한 번.
    static func softHop(_ u: Double) -> (lift: Double, squash: Double) {
        hops(u, [(0.05, 0.36, 0.12)])
    }

    /// 마무리: 둘이 같이 크게 한 번. `u` = 마무리 시작 뒤 초.
    static func finaleHop(_ u: Double) -> (lift: Double, squash: Double) {
        hops(u, [(finaleJumpAt, 0.5, 0.34)])
    }

    private static func hops(_ u: Double, _ list: [(at: Double, length: Double, height: Double)]) -> (lift: Double, squash: Double) {
        var lift = 0.0
        var squash = 0.0
        for hop in list {
            let p: Double = (u - hop.at) / hop.length
            if p > 0, p < 1 {
                lift += 4 * p * (1 - p) * hop.height
                squash -= 0.5 * (1 - abs(2 * p - 1))
            }
            // 뛰기 직전 웅크림, 착지 눌림.
            squash += bump(u, hop.at - 0.08, 0.08) * hop.height / 0.3
            squash += bump(u, hop.at + hop.length, 0.1) * hop.height / 0.3
        }
        return (lift, squash)
    }

    private static func bump(_ t: Double, _ a: Double, _ length: Double) -> Double {
        let k = Motion.seg(t, a, a + length)
        return k > 0 && k < 1 ? sin(Double.pi * k) : 0
    }

    /// 한 글자가 바뀌기 시작하는 시각과 멈추는 시각(면 시작 기준). 앞 글자부터 멈추고 마지막 글자가 `lock`에 멈춘다.
    static func letterWindow(_ index: Int, letters: Int, lock: Double) -> (start: Double, lock: Double) {
        let stop: Double = lock - stagger * Double(max(letters - 1 - index, 0))
        return (stop - scrambleLength, stop)
    }

    /// 지금 보일 글자. 아직 차례가 안 온 자리는 원래 글자, 바뀌는 중이면 섞인 글자, 멈췄으면 목표 글자.
    /// 띄어쓰기는 처음부터 제자리라 줄이 흔들리지 않는다.
    static func scramble(from source: String, to target: String, t: Double, lock: Double) -> String {
        let from = Array(source)
        let to = Array(target)
        var out = ""
        for index in 0 ..< max(from.count, to.count) {
            let window = letterWindow(index, letters: to.count, lock: lock)
            let goal: Character? = index < to.count ? to[index] : nil
            if t < window.start {
                if index < from.count { out.append(from[index]) }
            } else if t >= window.lock {
                if let goal { out.append(goal) }
            } else if let goal, goal == " " {
                out.append(goal)
            } else {
                // 1/20초마다 바뀐다. 자리마다 다른 순서라 같이 깜빡이지 않는다.
                let tick = Int(t * 20)
                out.append(randomLetter(like: goal ?? from[min(index, from.count - 1)], seed: tick &* 31 &+ index &* 17))
            }
        }
        return out
    }

    private static let hangul = Array("가날담롱뭉별솔앙잔콩탕퐁훅달목표주성당남긴지킨")
    private static let latin = Array("ABCDEFGHJKLMNPRSTUVWXYZ")
    private static let han = Array("週目標達成糖咖啡留杯日好")
    private static let digits = Array("0123456789")

    /// 목표 글자와 같은 문자 체계에서 하나(글자 폭이 덜 흔들린다).
    private static func randomLetter(like goal: Character, seed: Int) -> Character {
        let pool: [Character]
        if let scalar = goal.unicodeScalars.first, (0xAC00 ... 0xD7A3).contains(scalar.value) {
            pool = hangul
        } else if goal.isNumber {
            pool = digits
        } else if goal.isLetter, goal.isASCII {
            pool = latin
        } else if goal.isLetter {
            pool = han
        } else {
            pool = hangul
        }
        let mixed = (seed &* 2_654_435_761) >> 7
        return pool[abs(mixed) % pool.count]
    }

    /// 위에서 내리는 색종이(축하만). 단색 납작 조각이 흔들리며 떨어진다(글로우·그라데이션 없음). `since` = 시작 뒤 초.
    static func drawRain(in context: GraphicsContext, width: Double, since: Double, colors: [Color]) {
        guard since > 0, !colors.isEmpty else { return }
        for i in 0 ..< 90 {
            let s: Double = since - noise(i, 4) * 0.5
            guard s > 0, s < 2.6 else { continue }
            let speed: Double = 210 + noise(i, 6) * 160
            let y: Double = -20 + speed * s + 40 * s * s
            let sway: Double = sin(s * (3 + noise(i, 7) * 3) + Double(i)) * 16
            let x: Double = noise(i, 5) * width + sway
            let flip: Double = abs(cos(s * (5 + noise(i, 8) * 6) + Double(i)))
            var piece = context
            piece.opacity = s > 2.1 ? max(0, 1 - (s - 2.1) / 0.5) : 1
            piece.translateBy(x: x, y: y)
            piece.rotate(by: .degrees(noise(i, 9) * 360 + s * 200))
            piece.scaleBy(x: 1, y: 0.25 + 0.75 * flip)
            let color = colors[i % colors.count]
            switch i % 3 {
            case 0: piece.fill(Path(CGRect(x: -4, y: -6, width: 8, height: 12)), with: .color(color))
            case 1: piece.fill(Path(CGRect(x: -2, y: -7, width: 4, height: 14)), with: .color(color))
            default: piece.fill(Path(ellipseIn: CGRect(x: -4, y: -4, width: 8, height: 8)), with: .color(color))
            }
        }
    }

    /// 0..<1 고정 난수(번호·채널마다 같은 값).
    private static func noise(_ i: Int, _ channel: Int) -> Double {
        let x: Double = sin(Double(i) * 127.1 + Double(channel) * 311.7) * 43_758.5453
        return x - x.rounded(.down)
    }
}

/// 누를 때마다 빨라지는 시계. 빨라질 때도 0.35초에 걸쳐 속도가 올라가 장면이 뚝 건너뛰지 않는다.
struct CelebrationClock: Equatable {
    var since: Date
    var start: Double
    var fromRate: Double
    var toRate: Double

    static let ramp = 0.35
    static let maxRate = 4.0

    init(at date: Date, rate: Double) {
        since = date
        start = 0
        fromRate = rate
        toRate = rate
    }

    func time(at date: Date) -> Double {
        let u = max(0, date.timeIntervalSince(since))
        let extra = toRate - fromRate
        if u < Self.ramp { return start + fromRate * u + extra * u * u / (2 * Self.ramp) }
        return start + fromRate * u + extra * (u - Self.ramp / 2)
    }

    private func rate(at date: Date) -> Double {
        let u = max(0, date.timeIntervalSince(since))
        return fromRate + (toRate - fromRate) * min(1, u / Self.ramp)
    }

    /// 누를 때마다 두 배(최대 4배). 지금 시각·속도에서 이어 간다.
    func tapped(at date: Date) -> CelebrationClock {
        var next = self
        next.start = time(at: date)
        next.fromRate = rate(at: date)
        next.toRate = min(Self.maxRate, max(next.fromRate, toRate) * 2)
        next.since = date
        return next
    }
}

struct WeekKeptCelebrationView: View {
    let celebration: WeekKeptCelebration
    let onFinish: () -> Void

    @Query private var settingsRows: [AppSettings]
    @Query(sort: \Entry.loggedAt, order: .reverse) private var entries: [Entry]
    @Query private var settlements: [DaySettlement]
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var clock: CelebrationClock?
    /// 글자가 멈춘 면 수. 멈출 때마다 축하는 성공, 요약은 부드러운 톡.
    @State private var locked = 0
    /// 튄 잔 수(가벼운 톡)와 캐릭터가 크게 착지한 수(쿵).
    @State private var popped = 0
    @State private var landed = 0

    private static let tableTop = Color(red: 0xEC / 255, green: 0xEF / 255, blue: 0xF2 / 255)
    private static let tableEdge = Color(red: 0xE1 / 255, green: 0xE5 / 255, blue: 0xE9 / 255)
    private static let hairline = Color(red: 60 / 255, green: 60 / 255, blue: 67 / 255).opacity(0.18)
    private static let noRecord = Color(red: 60 / 255, green: 60 / 255, blue: 67 / 255).opacity(0.3)
    private static let navigationBarHeight: CGFloat = 54
    private static let dotOff = Color(red: 60 / 255, green: 60 / 255, blue: 67 / 255).opacity(0.22)
    private static let wallHeight: CGFloat = 150
    private static let cupRise: CGFloat = 52
    private static let glassAspect: CGFloat = 1100.0 / 564.0
    private static let appCalendar: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.locale = Locale(identifier: Bundle.main.preferredLocalizations.first ?? "ko")
        return calendar
    }()
    private static let weekdays = appCalendar.veryShortStandaloneWeekdaySymbols
    private static let weekdayNames = appCalendar.standaloneWeekdaySymbols

    private var limits: DailyLimits { settingsRows.first?.limits ?? .default }
    private var boundaryHour: Int { settingsRows.first?.dayBoundaryHour ?? 4 }
    private var sides: [CupSide] { celebration.sides.isEmpty ? [celebration.carrier] : celebration.sides }
    private var target: String {
        if celebration.isSummary {
            return String(localized: "지킨 날 \(celebration.keptDays) / \(GiftMath.requiredKeptDays)")
        }
        return String(localized: "주 목표 달성!")
    }
    /// 두 면을 다 지킨 축하면 끝에 로슈가 카인 옆으로 올라온다.
    private var hasFinale: Bool { !celebration.isSummary && sides.count > 1 }
    private var plan: WeekKeptTimeline.Plan {
        WeekKeptTimeline.plan(
            sides: sides.count, closedIndex: celebration.closedIndex,
            hold: celebration.isSummary ? WeekKeptTimeline.summaryHold : WeekKeptTimeline.keptHold,
            finale: hasFinale ? WeekKeptTimeline.finale : 0
        )
    }

    /// Debug 스크린샷에서 멈출 시각(`-weekKeptAt 2`, 가속 시계 기준).
    private var frozenAt: Double? {
        #if DEBUG
        if UserDefaults.standard.object(forKey: "weekKeptAt") != nil {
            return UserDefaults.standard.double(forKey: "weekKeptAt")
        }
        #endif
        return nil
    }

    var body: some View {
        let closedDays = TrendTable.closedDays(settlements)
        let tables: [CupSide: TrendTable] = Dictionary(uniqueKeysWithValues: sides.map { side in
            (side, TrendTable.calendarWeek(
                entries: entries, closedDays: closedDays, boundaryHour: boundaryHour, today: celebration.closed,
                start: GiftMath.weekStart(of: celebration.closed), side: side, limit: side.limit(limits)
            ))
        })
        TimelineView(.animation(minimumInterval: nil, paused: frozenAt != nil || clock == nil)) { timeline in
            let t: Double = frozenAt ?? clock?.time(at: timeline.date) ?? 0
            GeometryReader { proxy in
                VStack(spacing: 0) {
                    header(t: t, tables: tables)
                    Spacer(minLength: 32)
                    scene(t: t, tables: tables, width: proxy.size.width)
                }
                .background {
                    VStack(spacing: 0) {
                        CupView.wallColor
                        Self.tableTop.frame(height: proxy.safeAreaInsets.bottom + 1)
                    }
                    .ignoresSafeArea()
                }
                .overlay(alignment: .top) {
                    rain(t: t, width: proxy.size.width)
                }
            }
        }
        .contentShape(Rectangle())
        .onTapGesture {
            if let clock { self.clock = clock.tapped(at: Date()) }
        }
        .accessibilityAction(named: Text("건너뛰기")) { onFinish() }
        .accessibilityIdentifier("week-kept")
        .sensoryFeedback(.impact(weight: .light, intensity: 0.7), trigger: popped) { old, new in new > old }
        .sensoryFeedback(trigger: locked) {
            guard locked > 0 else { return nil }
            return celebration.isSummary ? .impact(flexibility: .soft) : .success
        }
        .sensoryFeedback(.impact(weight: .heavy), trigger: landed) { old, new in new > old }
        .task {
            guard frozenAt == nil else { return }
            clock = CelebrationClock(at: Date(), rate: WeekKeptTimeline.baseRate(sides: sides.count))
            await run()
        }
    }

    /// 시계를 보며 잔·멈춤·착지마다 햅틱을 울리고, 끝나면 닫는다. 동작 줄이기면 멈춤만 울린다.
    private func run() async {
        let plan = self.plan
        let keptCups = celebration.slots.enumerated().filter { $0.element == .kept }.map(\.offset)
        var pops: [Double] = []
        var lands: [Double] = []
        if !reduceMotion {
            for (page, start) in plan.starts.enumerated() {
                let lead = WeekKeptTimeline.lead(page: page)
                pops += keptCups.map { start + WeekKeptTimeline.cupStart($0, lead: lead) }
            }
            if !celebration.isSummary {
                lands = plan.locks.map { $0 + 0.42 }
                if hasFinale { lands.append(plan.finaleAt + WeekKeptTimeline.finaleJumpAt + 0.5) }
            }
        }
        while !Task.isCancelled {
            guard let clock else { return }
            let t = clock.time(at: Date())
            let reached = plan.locks.filter { t >= $0 }.count
            if reached > locked { locked = reached }
            let cups = pops.filter { t >= $0 }.count
            if cups > popped { popped = cups }
            let landings = lands.filter { t >= $0 }.count
            if landings > landed { landed = landings }
            if t >= plan.end {
                onFinish()
                return
            }
            try? await Task.sleep(for: .milliseconds(50))
        }
    }

    /// 지금 보이는 면 번호. 넘기는 중간을 지나면 다음 면 글자로 바뀐다(글자는 제자리, 그림만 밀린다).
    private func sideIndex(_ t: Double) -> Int {
        min(sides.count - 1, Int((WeekKeptTimeline.page(t, plan: plan) + 0.5).rounded(.down)))
    }

    // MARK: - 지면

    private func header(t: Double, tables: [CupSide: TrendTable]) -> some View {
        let index = sideIndex(t)
        let side = sides[index]
        let local: Double = t - plan.starts[index]
        let lead = WeekKeptTimeline.lead(page: index)
        let lock: Double = WeekKeptTimeline.lockAt(lead: lead, closedIndex: celebration.closedIndex)
        let source = String(localized: "남긴 \(side.label)")
        let title: String
        if reduceMotion {
            title = local >= lock ? target : source
        } else {
            title = WeekKeptTimeline.scramble(from: source, to: target, t: local, lock: lock)
        }
        let table = tables[side]
        let digits = tables.values.map { Amount.number($0.total.rounded()).count }.max() ?? 1
        let shown: Double
        if reduceMotion {
            shown = table?.total ?? 0
        } else {
            let lefts: [Double] = (table?.cups ?? []).map { $0.recorded ? max(0, side.limit(limits) - $0.used) : 0 }
            shown = WeekKeptTimeline.countUp(local, lefts: lefts, lead: lead)
        }
        let showsFigure = !(celebration.isSummary && celebration.keptDays == 0)
        let since: Double = local - lock
        return VStack(alignment: .leading, spacing: 0) {
            masthead(table: table)
            Text(verbatim: title)
                .font(AppFont.pretendard(34, .extraBold, relativeTo: .largeTitle))
                .tracking(AppFont.displayTracking(for: 34))
                .foregroundStyle(Color.ink)
                .lineLimit(1)
                .minimumScaleFactor(0.6)
                .padding(.top, 18)
                .accessibilityLabel(target)
                .accessibilityAddTraits(.isHeader)
                .accessibilityIdentifier("week-kept-title")
            if showsFigure {
                figure(total: shown, digits: digits, side: side)
                    .padding(.top, 4)
            }
            deck(side: side)
                .padding(.top, 22)
            if celebration.isSummary {
                summaryRows(table: table, side: side)
                    .modifier(RiseIn(progress: reduceMotion ? (since >= 0 ? 1 : 0) : rise(since, at: WeekKeptTimeline.rowsAt)))
            } else if side == celebration.carrier {
                carrierLine(side)
                    .padding(.top, 14)
                    .modifier(RiseIn(progress: reduceMotion ? (since >= 0 ? 1 : 0) : rise(since, at: WeekKeptTimeline.lineAt)))
            }
        }
        .padding(.horizontal, 24)
        // 추이는 내비게이션 막대(뒤로 버튼 줄) 아래에서 시작한다. 같은 자리에 오도록 그 높이를 비운다(빌드 220 실기기 실측 54pt).
        .padding(.top, 8 + Self.navigationBarHeight)
    }

    private func rise(_ since: Double, at start: Double) -> Double {
        Motion.seg(since, start, start + 0.3, Ease.power2Out)
    }

    /// 추이 지면 끝줄과 같은 자리·모양. 누르는 곳이 아니라 화살표는 없다.
    private func deck(side: CupSide) -> some View {
        HStack(spacing: 6) {
            Spacer(minLength: 0)
            Text("하루 기준")
            Text("\(Amount.number(side.limit(limits))) \(side.unit)")
                .font(AppFont.pretendard(15, .bold, relativeTo: .subheadline))
                .monospacedDigit()
                .foregroundStyle(Color.ink)
        }
        .font(AppFont.pretendard(15, .regular, relativeTo: .subheadline))
        .foregroundStyle(.secondary)
        .lineLimit(1)
        .frame(minHeight: 44)
        .overlay(alignment: .top) {
            Rectangle().fill(Self.hairline).frame(height: 1)
        }
        .accessibilityHidden(true)
    }

    /// 못 지킨 주 요약 두 줄: 제일 많이 넘긴 날(이 면), 지난주와 비교(두 면 합친 지킨 날).
    private func summaryRows(table: TrendTable?, side: CupSide) -> some View {
        let limit = side.limit(limits)
        let worst = (table?.cups ?? [])
            .filter { $0.recorded && $0.used > limit }
            .max { $0.used < $1.used }
        let lastWeek: Int? = {
            if case .summary(let value) = celebration.outcome { return value }
            return nil
        }()
        return VStack(spacing: 0) {
            summaryRow(String(localized: "제일 많이 넘긴 날")) {
                if let worst {
                    HStack(spacing: 4) {
                        Text(verbatim: Self.weekdayNames[worst.day.weekday() - 1])
                            .foregroundStyle(.secondary)
                        Text("+\(Amount.number((worst.used - limit).rounded())) \(side.unit)")
                            .font(AppFont.pretendard(15, .bold, relativeTo: .subheadline))
                            .foregroundStyle(TrendsView.overColor(side))
                    }
                } else {
                    Text(verbatim: "-").foregroundStyle(Color.ink)
                }
            }
            summaryRow(String(localized: "지난주와 비교")) {
                Group {
                    if let lastWeek {
                        Text("\(lastWeek)일 → \(celebration.keptDays)일")
                    } else {
                        Text(verbatim: "-")
                    }
                }
                .font(AppFont.pretendard(15, .bold, relativeTo: .subheadline))
                .foregroundStyle(Color.ink)
            }
            .overlay(alignment: .bottom) {
                Rectangle().fill(Self.hairline).frame(height: 1)
            }
        }
        .monospacedDigit()
    }

    private func summaryRow<Value: View>(_ label: String, @ViewBuilder value: () -> Value) -> some View {
        HStack(spacing: 8) {
            Text(verbatim: label)
                .foregroundStyle(.secondary)
            Spacer(minLength: 8)
            value()
        }
        .font(AppFont.pretendard(15, .regular, relativeTo: .subheadline))
        .lineLimit(1)
        .minimumScaleFactor(0.8)
        .frame(minHeight: 44)
        .overlay(alignment: .top) {
            Rectangle().fill(Self.hairline).frame(height: 1)
        }
        .accessibilityElement(children: .combine)
    }

    /// 선물을 든 캐릭터 면에서만(대표님 2026-12-10 "A만 넣어 담백하게").
    private func carrierLine(_ side: CupSide) -> some View {
        let text: String =
            switch side {
            case .sugar: String(localized: "로슈가 선물을 챙겨 왔어요.")
            case .caffeine: String(localized: "카인이 선물을 챙겨 왔어요.")
            }
        return Text(verbatim: text)
            .font(AppFont.pretendard(17, .bold, relativeTo: .body))
            .foregroundStyle(Color.ink)
            .lineLimit(2)
            .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func masthead(table: TrendTable?) -> some View {
        let thisWeek = GiftMath.weekStart(of: DayKey(at: AppClock.now, boundaryHour: boundaryHour))
            == GiftMath.weekStart(of: celebration.closed)
        return HStack(spacing: 8) {
            Text(thisWeek ? String(localized: "이번 주") : String(localized: "지난주"))
                .font(AppFont.pretendard(15, .bold, relativeTo: .subheadline))
                .foregroundStyle(Color.ink)
                .frame(minHeight: 44)
            Spacer(minLength: 8)
            if let table {
                Text("\(table.first.month).\(table.first.day) – \(table.last.month).\(table.last.day)")
                    .font(AppFont.pretendard(13, .medium, relativeTo: .footnote))
                    .monospacedDigit()
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
        }
        .overlay(alignment: .bottom) {
            Rectangle().fill(Color.ink).frame(height: 1)
        }
    }

    /// 추이 화면의 큰 숫자와 같은 모양(`TrendsView.figureSize`).
    private func figure(total: Double, digits: Int, side: CupSide) -> some View {
        let text = Amount.number(total.rounded())
        let size = TrendsView.figureSize(digits: max(digits, text.count))
        return HStack(alignment: .top, spacing: 6) {
            Text(text)
                .font(AppFont.pretendardFixed(size, .extraBold))
                .tracking(-0.045 * size)
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.5)
                .padding(.trailing, 0.045 * size)
                .padding(.top, -0.18 * size)
                .padding(.bottom, -0.15 * size)
            Text(side.unit)
                .font(AppFont.pretendard(22, .bold, relativeTo: .title2))
                .padding(.top, size * 0.03)
        }
        .foregroundStyle(Color.ink)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("남긴 \(side.label) \(text) \(side.unit)")
    }

    // MARK: - 장면

    /// 추이 화면과 같은 벽·식탁. 캐릭터는 마감 날 잔 뒤에 서고, 식탁이 아랫몸을 가린다.
    private func scene(t: Double, tables: [CupSide: TrendTable], width: CGFloat) -> some View {
        let page = pageOffset(t)
        return VStack(spacing: 0) {
            Color.clear.frame(height: Self.wallHeight - Self.cupRise)
            pager(width: width, page: page.value) { side in
                cupRow(t: t, table: tables[side], side: side)
            }
            dots(t)
                .padding(.top, 10)
                .padding(.bottom, 20)
        }
        .opacity(page.opacity)
        .background(alignment: .top) {
            ZStack(alignment: .top) {
                pager(width: width, page: page.value) { side in
                    characters(t: t, table: tables[side], side: side, width: width)
                }
                .frame(height: Self.wallHeight, alignment: .top)
                VStack(spacing: 0) {
                    Color.clear.frame(height: Self.wallHeight)
                    Self.tableTop
                        .overlay(alignment: .top) { Self.tableEdge.frame(height: 1) }
                }
            }
            .opacity(page.opacity)
        }
    }

    /// 동작 줄이기면 미끄러지지 않고 흐려졌다 다음 면으로 바뀐다.
    private func pageOffset(_ t: Double) -> (value: CGFloat, opacity: Double) {
        let page = WeekKeptTimeline.page(t, plan: plan)
        guard reduceMotion else { return (CGFloat(page), 1) }
        let fraction = page - page.rounded(.down)
        return (CGFloat(page.rounded()), 1 - sin(Double.pi * fraction))
    }

    private func pager<Content: View>(
        width: CGFloat, page: CGFloat, @ViewBuilder content: @escaping (CupSide) -> Content
    ) -> some View {
        HStack(spacing: 0) {
            ForEach(sides) { side in
                content(side).frame(width: width)
            }
        }
        .frame(width: width, alignment: .leading)
        .offset(x: -page * width)
    }

    @ViewBuilder
    private func cupRow(t: Double, table: TrendTable?, side: CupSide) -> some View {
        if let table {
            let page = sides.firstIndex(of: side) ?? 0
            let local: Double = t - plan.starts[page]
            let lead = WeekKeptTimeline.lead(page: page)
            HStack(alignment: .bottom, spacing: 0) {
                ForEach(Array(table.cups.enumerated()), id: \.element.id) { index, cup in
                    let kept = index < celebration.slots.count && celebration.slots[index] == .kept
                    let motion: (lift: Double, squash: Double, ink: Double) = reduceMotion || index > celebration.closedIndex
                        ? (lift: 0.0, squash: 0.0, ink: 1.0)
                        : WeekKeptTimeline.cup(local, index: index, lead: lead, kept: kept)
                    cupFace(cup, side: side, motion: motion)
                }
            }
            .padding(.horizontal, 8)
            .accessibilityElement(children: .ignore)
            .accessibilityHidden(true)
        }
    }

    private func cupFace(_ cup: TableCup, side: CupSide, motion: (lift: Double, squash: Double, ink: Double)) -> some View {
        let limit = side.limit(limits)
        let left = max(0, limit - cup.used)
        let step = cup.recorded ? CupLevel.step(remaining: left, limit: limit) : 0
        let hop: Double = motion.lift / 14
        let scaleX: CGFloat = 1 + 0.05 * CGFloat(motion.squash)
        let scaleY: CGFloat = 1 + 0.06 * CGFloat(hop) - 0.06 * CGFloat(motion.squash)
        return VStack(spacing: 2) {
            CupCrop(asset: CupLevel.cutoutName(setID: side.cupSetID, step: step))
                .frame(width: 50, height: 50 * Self.glassAspect)
                .scaleEffect(x: scaleX, y: scaleY, anchor: .bottom)
                .offset(y: -CGFloat(motion.lift))
            // 추이 잔 아래 숫자와 같은 규칙: 기록 없으면 옅은 "-", 넘겼으면 "+넘긴 양"(면 색).
            Group {
                if !cup.recorded {
                    Text("-")
                        .font(AppFont.pretendard(17, .medium, relativeTo: .body))
                        .foregroundStyle(Self.noRecord)
                } else if cup.used > limit {
                    Text("+\(Amount.number((cup.used - limit).rounded()))")
                        .font(AppFont.pretendard(17, .bold, relativeTo: .body))
                        .foregroundStyle(TrendsView.overColor(side))
                        .opacity(motion.ink)
                } else {
                    Text(Amount.number(left.rounded()))
                        .font(AppFont.pretendard(17, .bold, relativeTo: .body))
                        .foregroundStyle(Color.ink)
                        .opacity(motion.ink)
                }
            }
            .monospacedDigit()
            .tracking(-0.3)
            .lineLimit(1)
            .minimumScaleFactor(0.6)
            .padding(.top, 8)
            Text(isToday(cup.day) ? String(localized: "오늘") : Self.weekdays[cup.day.weekday() - 1])
                .font(AppFont.pretendard(12, isToday(cup.day) ? .semibold : .regular, relativeTo: .caption))
                .foregroundStyle(isToday(cup.day) ? Color.ink : Color.secondary)
                .lineLimit(1)
                .frame(minHeight: 18)
        }
        .frame(maxWidth: .infinity)
    }

    private func isToday(_ day: DayKey) -> Bool {
        day == DayKey(at: AppClock.now, boundaryHour: boundaryHour)
    }

    /// 마감 날 잔 뒤 캐릭터. 축하는 글자가 멈추는 순간 세 번 방방 + 발밑 팡파레, 요약은 가볍게 한 번.
    /// 두 면 축하의 마지막 면에서는 마무리 때 로슈가 두 칸 왼쪽에서 올라와 같이 뛴다.
    @ViewBuilder
    private func characters(t: Double, table: TrendTable?, side: CupSide, width: CGFloat) -> some View {
        if let table {
            let count = CGFloat(max(table.cups.count, 1))
            let at = CGFloat(table.nowIndex)
            let index = sides.firstIndex(of: side) ?? 0
            let since: Double = t - plan.locks[index]
            let finaleSince: Double = t - plan.finaleAt
            let isFinalePage = hasFinale && index == sides.count - 1
            let pose = characterPose(since: since, finaleSince: isFinalePage ? finaleSince : -1)
            let fanfare: Double? = !reduceMotion && !celebration.isSummary ? since : nil
            ZStack(alignment: .top) {
                if isFinalePage, finaleSince > 0 {
                    let rise: Double = reduceMotion ? 1 : Motion.seg(finaleSince, 0, WeekKeptTimeline.finaleRise, Ease.power2Out)
                    let together = reduceMotion ? (lift: 0.0, squash: 0.0) : WeekKeptTimeline.finaleHop(finaleSince)
                    let burst: Double? = reduceMotion ? nil : finaleSince - WeekKeptTimeline.finaleJumpAt
                    figure(
                        side: .sugar, cupX: cupCenter(at - 1.8, count: count, width: width), fromLeft: false, width: width,
                        pose: together, drop: (1 - rise) * 140, fanfare: burst
                    )
                }
                figure(
                    side: side, cupX: cupCenter(at, count: count, width: width), fromLeft: at < count / 2, width: width,
                    pose: pose, drop: 0, fanfare: fanfare
                )
            }
            .frame(width: width, height: Self.wallHeight, alignment: .top)
            .accessibilityHidden(true)
        }
    }

    private func cupCenter(_ at: CGFloat, count: CGFloat, width: CGFloat) -> CGFloat {
        8 + (width - 16) * (at + 0.5) / count
    }

    private func characterPose(since: Double, finaleSince: Double) -> (lift: Double, squash: Double) {
        guard !reduceMotion else { return (0, 0) }
        if celebration.isSummary { return WeekKeptTimeline.softHop(since) }
        let main = WeekKeptTimeline.jump(since)
        guard finaleSince > 0 else { return main }
        let together = WeekKeptTimeline.finaleHop(finaleSince)
        return (main.lift + together.lift, main.squash + together.squash)
    }

    /// 캐릭터 그림 하나를 잔 뒤에 세운다. 몸 한쪽 끝을 잔 가운데 `cupX`에 붙인다(`fromLeft`면 왼쪽 끝, 아니면 오른쪽 끝).
    /// 마무리 로슈는 늘 오른쪽 끝을 붙여 카인 왼쪽에 선다. `drop`만큼 식탁 아래로 내려가 있다(마무리에서 올라올 때).
    /// `fanfare` = 터진 뒤 초(nil이면 안 그림).
    private func figure(
        side: CupSide, cupX: CGFloat, fromLeft: Bool, width: CGFloat, pose: (lift: Double, squash: Double), drop: Double,
        fanfare: Double?
    ) -> some View {
        let height: CGFloat = side == .sugar ? 190 : 168
        let sink: CGFloat = side == .sugar ? 64 : 40
        let boxWidth: CGFloat = fromLeft ? max(0, width - cupX + 4) : cupX + 4
        let lift: CGFloat = CGFloat(pose.lift) * height
        let squash = CGFloat(pose.squash)
        return Image(side.characterAsset)
            .resizable()
            .scaledToFit()
            .frame(height: height)
            .scaleEffect(x: 1 + 0.06 * squash, y: 1 - 0.1 * squash, anchor: .bottom)
            .offset(y: CGFloat(drop) - lift)
            .overlay(alignment: .bottom) {
                if let fanfare, fanfare > 0, fanfare < 1.6 {
                    Canvas { context, size in
                        let foot = CGPoint(x: size.width / 2, y: size.height - sink)
                        LevelUpTimeline.drawFanfare(
                            in: context, foot: foot, height: Double(height),
                            t: fanfare + LevelUpTimeline.burst, colors: LevelUpTimeline.fanfareColors(side)
                        )
                    }
                    .frame(width: 640, height: 900)
                    .allowsHitTesting(false)
                }
            }
            .frame(width: boxWidth, alignment: fromLeft ? .leading : .trailing)
            .frame(maxWidth: .infinity, alignment: fromLeft ? .trailing : .leading)
            .frame(height: Self.wallHeight, alignment: .top)
            .offset(y: Self.wallHeight - height + sink)
    }

    /// 위에서 내리는 색종이(축하만, 동작 줄이기면 없음). 보이는 면 색으로, 마무리는 두 면 색을 섞어 한 번 더.
    @ViewBuilder
    private func rain(t: Double, width: CGFloat) -> some View {
        if !celebration.isSummary, !reduceMotion {
            let index = sideIndex(t)
            let since: Double = t - plan.locks[index]
            let finaleSince: Double = t - plan.finaleAt - WeekKeptTimeline.finaleJumpAt
            let mixed = LevelUpTimeline.fanfareColors(.sugar) + LevelUpTimeline.fanfareColors(.caffeine)
            Canvas { context, _ in
                WeekKeptTimeline.drawRain(
                    in: context, width: Double(width), since: since, colors: LevelUpTimeline.fanfareColors(sides[index])
                )
                if hasFinale {
                    WeekKeptTimeline.drawRain(in: context, width: Double(width), since: finaleSince, colors: mixed)
                }
            }
            .ignoresSafeArea()
            .allowsHitTesting(false)
            .accessibilityHidden(true)
        }
    }

    @ViewBuilder
    private func dots(_ t: Double) -> some View {
        let current = sideIndex(t)
        HStack(spacing: 0) {
            ForEach(Array((sides.count > 1 ? sides : []).enumerated()), id: \.element) { offset, _ in
                Circle()
                    .fill(offset == current ? Color.ink : Self.dotOff)
                    .frame(width: 7, height: 7)
                    .frame(width: 30, height: 44)
            }
        }
        .frame(maxWidth: .infinity)
        .accessibilityHidden(true)
    }
}

/// 요약 줄·한마디가 12pt 아래에서 올라오며 나타난다.
private struct RiseIn: ViewModifier {
    let progress: Double

    func body(content: Content) -> some View {
        content
            .opacity(progress)
            .offset(y: CGFloat(1 - progress) * 12)
    }
}
