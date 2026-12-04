import OSLog
import SwiftData
import SwiftUI
import WidgetKit

/// 추이(SPEC §4.3). 2026-10-06 HTML 프로토타입 "식탁 위 일주일"(`design/proto/screens-trends-table.js`) 이식.
/// 대표님 "버튼과 글자가 너무 많다, 척 보고 알아야 한다" → 화면 글자는 기간·제목·큰 숫자·잔 숫자·요일뿐이다.
///  - 지면: 날짜 범위(월~일, ◀ ▶) → "남긴 당" → 큰 숫자(기록한 날과 오늘 남긴 양의 합) → 지난주 대비 · 하루 기준. 주 보기는 전부 무료.
///  - 장면: 오늘 탭과 같은 벽·식탁. 잔 = 하루. 캐릭터는 지금 잔 뒤에서 엿본다.
///  - 월(Pro, 2026-10-27)은 캐릭터 없는 달력 `MonthTrendsView`. 주↔월 토글은 막대 오른쪽 위.
///  - 당↔카페인은 옆으로 밀기 + 점 두 개.
struct TrendsView: View {
    /// 하루 기록 시트의 줄 썸네일 색에만 쓴다.
    let catalog: CatalogIndex
    /// 첫 선물로 추이가 열렸을 때 그 선물의 면. 있으면 그 면으로 열고 첫 등장 연출과 안내를 한 번 보여 준다(§4.9).
    var reveal: CupSide?

    @Query private var settingsRows: [AppSettings]
    @Query(sort: \Entry.loggedAt, order: .reverse) private var entries: [Entry]
    @Query private var settlements: [DaySettlement]
    @Query private var goals: [ReductionGoal]
    @Environment(\.modelContext) private var context
    @Environment(ProStore.self) private var pro
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    /// 고른 면. 그 면을 설정에서 껐으면 켜진 면을 보여 준다(`side`).
    @State private var pickedSide: CupSide = .sugar
    @State private var range: TrendRange = .week
    @State private var paywall: ProFeature?
    @State private var pendingMonth = false
    @State private var dayLog: DayKey?
    /// 주 보기에서 보는 주의 월요일. nil = 이번 주(날이 바뀌면 따라간다).
    @State private var weekStart: DayKey?
    /// 월 달력에서 보는 달의 1일. nil = 이번 달.
    @State private var monthShown: DayKey?
    /// 월 달력 아래 통계까지 내려왔는지(`MonthTrendsView`). 막대를 면 색으로 칠하고 제목을 띄운다.
    @State private var monthDigestShown = false
    @State private var failureMessage: String?
    /// 하루 기준 화면으로 넘어간 쪽(2026-10-05 설정에서 옮겨 옴).
    @State private var limitSide: CupSide?
    /// 당↔카페인 넘기기. 잔 층과 캐릭터 층은 쪽 번호(켜진 면 순서)를 따로 움직인다.
    @State private var dragX: CGFloat = 0
    /// 마지막으로 옆으로 끈 시각. 잔 층이 손가락을 따라 밀려서, 넘긴 뒤 손을 떼면 손가락 밑 잔 버튼이 눌린 것으로
    /// 잡혀 하루 기록이 열렸다(빌드 407 대표님 "카페인 쪽에서 당 쪽으로 슬라이드해서 넘어올때 기록 창이 열리는 버그").
    @State private var sideDraggedAt: Date?
    @State private var cupPage: CGFloat = 0
    @State private var castPage: CGFloat = 0
    /// 넘길 때마다 캐릭터 젖힘을 한 번 돌린다. 방향은 화면에서 움직인 쪽(왼쪽 -1, 오른쪽 +1).
    @State private var leanTrigger = 0
    @State private var leanDirection: Double = 1
    /// 가끔 나오는 등장(`TrendEntrance`). 로슈가 걸어 들어오기 시작한 시각, 카인이 매달려 있는지. 화면을 열 때 한 번 뽑는다.
    @State private var roshuWalkAt: Date?
    @State private var kainHanging = false
    @State private var entrancePicked = false
    /// 첫 등장 연출을 시작한 시각. 안내가 뜨면 지운다(시계를 멈춘다).
    @State private var revealStart: Date?
    /// 안내 몇 번째 단계인지. 없으면 안내 없음.
    @State private var coachStep: Int?
    @State private var coachFrames: [TrendCoachSpot: CGRect] = [:]
    /// 하루 기준 단계만 따로 띄우는 중인지(`TrendLimitCoach`).
    @State private var coachOnlyLimit = false
    @AppStorage(TrendLimitCoach.seenKey) private var limitCoachSeen = false
    @AppStorage(TrendReveal.pendingKey) private var revealPending = ""
    @Query private var affinities: [Affinity]
    @Query private var gifts: [GiftEvent]
    @Query private var trades: [TradeOffer]

    private static let logger = Logger(subsystem: "com.sugarcap.app", category: "trends")
    /// 화면에 뜬 번역 언어의 달력 이름(한국어 = 일…토, 일요일…토요일, 10월). 기기 지역이 아니라 앱 언어를 따라
    /// 번역이 없는 언어의 기기에서도 한국어 화면에 한국어 요일이 붙는다.
    private static let appCalendar: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.locale = Locale(identifier: Bundle.main.preferredLocalizations.first ?? "ko")
        return calendar
    }()
    private static let weekdays = appCalendar.veryShortStandaloneWeekdaySymbols
    private static let weekdayNames = appCalendar.standaloneWeekdaySymbols

    /// 오늘 탭 사진에서 잰 벽·식탁 색(프로토 `trends-table.css`).
    private static let tableTop = Color(red: 0xEC / 255, green: 0xEF / 255, blue: 0xF2 / 255)
    private static let tableEdge = Color(red: 0xE1 / 255, green: 0xE5 / 255, blue: 0xE9 / 255)
    private static let hairline = Color(red: 60 / 255, green: 60 / 255, blue: 67 / 255).opacity(0.18)
    private static let dotOff = Color(red: 60 / 255, green: 60 / 255, blue: 67 / 255).opacity(0.22)
    private static let noRecord = Color(red: 60 / 255, green: 60 / 255, blue: 67 / 255).opacity(0.3)
    /// 잔이 식탁 모서리 위로 올라오는 높이와 그 위 벽 높이.
    private static let wallHeight: CGFloat = 150
    private static let cupRise: CGFloat = 52
    /// `CupCrop` 잔 영역의 세로/가로.
    private static let glassAspect: CGFloat = 1100.0 / 564.0

    private var limits: DailyLimits { settingsRows.first?.limits ?? .default }
    private var boundaryHour: Int { settingsRows.first?.dayBoundaryHour ?? 4 }
    private var limit: Double { side.limit(limits) }
    /// 설정 "기록할 것"에서 켠 면. 한 면만 켜면 넘기지 않고 점도 없다.
    private var trackedSides: [CupSide] { settingsRows.first?.trackedSides ?? CupSide.allCases }
    private var side: CupSide { CupSide.visible(pickedSide, in: trackedSides) }
    private func pageIndex(_ cupSide: CupSide) -> CGFloat { CGFloat(trackedSides.firstIndex(of: cupSide) ?? 0) }
    /// 월 보기는 Pro다(§6). Pro가 끝나면 주로 돌아간다.
    private var isMonth: Bool { range == .month && pro.isPro }

    /// 기준을 넘긴 숫자에만 쓰는 색. 당 = 딸기, 카페인 = 라떼 갈색.
    static func overColor(_ side: CupSide) -> Color {
        switch side {
        case .sugar: return Color(red: 0xD2 / 255, green: 0x3B / 255, blue: 0x55 / 255)
        case .caffeine: return Color(red: 0x9A / 255, green: 0x5B / 255, blue: 0x2A / 255)
        }
    }

    var body: some View {
        TimelineView(.everyMinute) { timeline in
            let today = DayKey(at: AppClock.shifted(timeline.date, by: AppClock.dayOffset), boundaryHour: boundaryHour)
            // Group이면 onAppear가 안쪽 뷰마다 붙어 주↔월을 바꿀 때마다 다시 불린다.
            ZStack {
                if isMonth {
                    monthView(today: today)
                } else {
                    weekView(today: today)
                }
            }
            .onAppear {
                applyScreenshotArguments(today: today)
                startReveal()
                pickEntrance()
                startLimitCoach()
            }
        }
        .toolbar {
            ToolbarItem(placement: .principal) { digestTitle }
        }
        .modifier(RangeToggleItem(toggle: rangeToggle))
        // 월 달력은 사진이 막대 밑까지 깔린다. 카페인 사진은 어두워 막대 글자·상태 막대를 흰색으로.
        // 아래 통계까지 내려오면 막대를 통계 바탕색으로 채운다.
        .toolbarBackground(isMonth ? (monthDigestShown ? .visible : .hidden) : .automatic, for: .navigationBar)
        .toolbarBackground(
            isMonth ? AnyShapeStyle(MonthDigestView.background(side)) : AnyShapeStyle(.bar), for: .navigationBar
        )
        .toolbarColorScheme(isMonth && side == .caffeine ? .dark : nil, for: .navigationBar)
        .overlay {
            if let coachStep {
                TrendCoachOverlay(steps: coachSteps, index: coachStep, frames: coachFrames, onNext: advanceCoach)
                    .transition(.opacity)
            }
        }
        .task(id: revealStart) { await runReveal() }
        .task(id: coachOnlyLimit) { await runLimitCoach() }
        .task(id: roshuWalkAt) {
            // 다 걸어 들어오면 서 있는 그림으로 바꿔 끼운다(같은 자리·크기).
            guard let start = roshuWalkAt, walkFrozenAt == nil else { return }
            let left = TrendWalkIn.duration - Date().timeIntervalSince(start)
            if left > 0 { try? await Task.sleep(for: .seconds(left)) }
            guard !Task.isCancelled else { return }
            roshuWalkAt = nil
        }
        .sheet(item: $paywall, onDismiss: {
            // 구매하고 닫히면 누르려던 월 보기로 바로 넘어간다(§6 "구매 후 그 화면으로").
            if pro.isPro, pendingMonth { range = .month }
            pendingMonth = false
        }) { feature in
            PaywallView(feature: feature, origin: PaywallOrigin(feature))
        }
        .sheet(item: $dayLog) { day in
            let today = DayKey(at: AppClock.now, boundaryHour: boundaryHour)
            // 삼항식에 메서드를 바로 넣으면 body 타입 추론이 죽는다(CI 38220722228). 타입을 적어 둔다.
            let onAdd: ((Entry) -> Void)? = day == today ? nil : { add($0) }
            DayLogSheet(
                day: day,
                isToday: day == today,
                entries: entries.filter { $0.dayKey(boundaryHour: boundaryHour) == day },
                limits: limits,
                catalog: catalog,
                onDelete: delete,
                onChangeCount: changeCount,
                onAdd: onAdd
            )
        }
        .navigationDestination(item: $limitSide) { side in
            LimitDetailView(side: side)
        }
        .alert(failureMessage ?? "", isPresented: Binding(get: { failureMessage != nil }, set: { if !$0 { failureMessage = nil } })) {
            Button("확인", role: .cancel) {}
        }
    }

    private func weekView(today: DayKey) -> some View {
        let tables: [CupSide: TrendTable] = Dictionary(
            uniqueKeysWithValues: trackedSides.map { ($0, makeTable(today: today, side: $0)) }
        )
        return GeometryReader { proxy in
            ScrollView {
                VStack(spacing: 0) {
                    if let table = tables[side] {
                        page(
                            table: table, today: today, width: proxy.size.width, kainHangs: kainHangs(today: today),
                            figureDigits: Self.figureDigits(tables)
                        )
                    }
                    Spacer(minLength: 32)
                    scene(tables: tables, width: proxy.size.width, kainHangs: kainHangs(today: today))
                }
                .frame(minHeight: proxy.size.height)
            }
            .scrollBounceBehavior(.basedOnSize)
            .simultaneousGesture(sideDrag(width: proxy.size.width))
            // 식탁 색이 홈 인디케이터 밑까지 이어지게 한다.
            .background {
                VStack(spacing: 0) {
                    CupView.wallColor
                    Self.tableTop.frame(height: proxy.safeAreaInsets.bottom + 1)
                }
                .ignoresSafeArea()
            }
        }
    }

    /// 월 달력(Pro, 2026-10-27). 칸을 누르면 그날이 든 월~일 주 보기로 간다.
    private func monthView(today: DayKey) -> some View {
        let thisMonth = DayKey(year: today.year, month: today.month, day: 1)
        let shown = Binding<DayKey>(
            get: { monthShown ?? thisMonth },
            set: { monthShown = $0 == thisMonth ? nil : $0 }
        )
        let first = earliestDay(today: today)
        return MonthTrendsView(
            entries: entries, closedDays: closedDays, boundaryHour: boundaryHour, limits: limits, today: today, side: side,
            trackedSides: trackedSides, shown: shown, earliest: DayKey(year: first.year, month: first.month, day: 1),
            onPickDay: { day in
                let start = day.weekStart()
                weekStart = start == today.weekStart() ? nil : start
                range = .week
            },
            onPickSide: { show($0) },
            inventory: monthInventory(shown: monthShown ?? thisMonth),
            lastYearHearts: MonthInventory.make(
                gifts: gifts, capBalance: 0, side: side, year: today.year - 1, month: 12, boundaryHour: boundaryHour
            ).hearts,
            digestShown: $monthDigestShown
        )
    }

    /// 월 셰이커 보관함. Debug `-screenshotMonthHearts n`이면 마음 수, `-screenshotInventoryItems`면 그중 이 면 주인 물건.
    /// 병뚜껑은 `CapBalance`가 `-screenshotCaps`를 이미 따른다.
    private func monthInventory(shown: DayKey) -> MonthInventory {
        let made = MonthInventory.make(
            gifts: gifts, capBalance: capTotal, side: side, year: shown.year, month: shown.month, boundaryHour: boundaryHour
        )
        #if DEBUG
        let defaults = UserDefaults.standard
        let hearts = defaults.object(forKey: "screenshotMonthHearts") != nil
            ? defaults.integer(forKey: "screenshotMonthHearts") : made.hearts
        var items = made.items
        if let list = defaults.string(forKey: "screenshotInventoryItems") {
            let mine = Set(GiftContent.items.filter { $0.owner == side }.map(\.id))
            items = list.split(separator: ",").map(String.init).filter { mine.contains($0) }
        }
        return MonthInventory(hearts: hearts, caps: made.caps, items: items)
        #else
        return made
        #endif
    }

    private var closedDays: Set<DayKey> { TrendTable.closedDays(settlements) }

    /// 첫 기록 날과 첫 마감 날 중 이른 날(둘 다 없으면 오늘). 주·달을 그 앞으로는 못 넘긴다.
    private func earliestDay(today: DayKey) -> DayKey {
        let firstEntry = entries.last?.dayKey(boundaryHour: boundaryHour) ?? today
        return min(firstEntry, closedDays.min() ?? today, today)
    }

    /// 넘기기 연출 없이 면을 바꾼다(월 달력). 주 보기로 돌아왔을 때 잔·캐릭터 층이 그 면에 있게 쪽 번호도 맞춘다.
    private func show(_ next: CupSide) {
        pickedSide = next
        cupPage = pageIndex(CupSide.visible(next, in: trackedSides))
        castPage = cupPage
    }

    /// 보는 주의 월요일. `weekStart`가 없으면 이번 주.
    private func shownWeekStart(today: DayKey) -> DayKey {
        weekStart ?? today.weekStart()
    }

    private func makeTable(today: DayKey, side: CupSide) -> TrendTable {
        TrendTable.calendarWeek(
            entries: entries, closedDays: closedDays, boundaryHour: boundaryHour, today: today,
            start: shownWeekStart(today: today), side: side, limit: side.limit(limits)
        )
    }

    // MARK: - 지면

    /// 매거진 지면처럼: 머리(기간·날짜) + 검은 가는 선 → 제목 → 바로 아래 큰 숫자 → 가는 선 + 한 줄.
    /// 2026-10-06 대표님 "남긴 당 아래 붙게": 남는 공간은 지면과 장면 사이로 간다.
    private func page(table: TrendTable, today: DayKey, width: CGFloat, kainHangs: Bool, figureDigits: Int) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            revealLine(0) { masthead(table: table, today: today) }
            revealLine(1) {
                Text("남긴 \(side.label)")
                    .font(AppFont.pretendard(34, .extraBold, relativeTo: .largeTitle))
                    .tracking(AppFont.displayTracking(for: 34))
                    .foregroundStyle(Color.ink)
                    .accessibilityAddTraits(.isHeader)
            }
            .padding(.top, 18)
            revealLine(2) { figure(total: table.total, digits: figureDigits) }
                .padding(.top, 4)
            revealLine(3) {
                deck(today: today)
                    .overlay(alignment: .topLeading) {
                        if kainHangs { hangingKain(width: width) }
                    }
            }
            .padding(.top, 22)
        }
        .padding(.horizontal, 24)
        .padding(.top, 8)
    }

    /// 머리 줄 = 날짜 범위(월~일) + 오른쪽 ◀ ▶(2026-10-27 대표님 "화살표도 넣어"). 주↔월 토글은 내비게이션 막대 오른쪽 위.
    /// 첫 기록 주 앞, 이번 주 뒤로는 못 간다.
    private func masthead(table: TrendTable, today: DayKey) -> some View {
        let start = shownWeekStart(today: today)
        let canGoBack = start > earliestDay(today: today).weekStart()
        return HStack(spacing: 8) {
            Text("\(table.first.month).\(table.first.day) – \(table.last.month).\(table.last.day)")
                .font(AppFont.pretendard(15, .bold, relativeTo: .subheadline))
                .monospacedDigit()
                .foregroundStyle(Color.ink)
                .lineLimit(1)
                .frame(minHeight: 44)
            Spacer(minLength: 8)
            weekStep(pointsLeft: true, enabled: canGoBack, label: "이전 주", id: "week-prev") {
                weekStart = start.shifted(by: -7)
            }
            weekStep(pointsLeft: false, enabled: weekStart != nil, label: "다음 주", id: "week-next") {
                let next = start.shifted(by: 7)
                weekStart = next >= today.weekStart() ? nil : next
            }
        }
        .overlay(alignment: .bottom) {
            Rectangle().fill(Color.ink).frame(height: 1)
        }
    }

    private func weekStep(
        pointsLeft: Bool, enabled: Bool, label: LocalizedStringKey, id: String, action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            StepTriangle(pointsLeft: pointsLeft)
                .fill(Color.ink)
                .frame(width: 12, height: 14)
                .frame(width: 36, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
        .opacity(enabled ? 1 : 0.3)
        .accessibilityLabel(label)
        .accessibilityIdentifier(id)
    }

    /// 월 통계까지 내려왔을 때만 막대 가운데 "10월 당 통계".
    @ViewBuilder
    private var digestTitle: some View {
        if isMonth, monthDigestShown {
            let month = (monthShown ?? DayKey(at: AppClock.now, boundaryHour: boundaryHour)).month
            Group {
                if MonthTrendsView.namesMonths {
                    // 영어는 달 이름(달력 머리 "October · Sugar eaten"과 같은 꼴, 대표님 2026-10-29).
                    Text(verbatim: "\(MonthTrendsView.englishMonth(month)) · \(side.label) stats")
                } else {
                    Text("\(month)월 \(side.label) 통계")
                }
            }
            .font(AppFont.pretendard(15, .bold, relativeTo: .headline))
            .lineLimit(1)
            // 막대 안은 접근성 크기까지 키우지 않는다. 주↔월 토글 글자는 UIKit 외형 설정(최대 24pt)이라
            // 여기서 못 줄이니, 큰 글자에서 "October · Caffeine stats"가 잘리지 않게 제목을 더 줄인다(2026-10-29).
            .minimumScaleFactor(0.5)
            .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
            .accessibilityAddTraits(.isHeader)
        }
    }

    /// 주↔월 토글(내비게이션 막대 오른쪽 위). 월은 Pro라 무료가 누르면 페이월을 열고 주에 머문다
    /// (2026-10-13 대표님). 사고 돌아오면 월 보기로 바뀐다(`pendingMonth`).
    private var rangeToggle: some View {
        let selection = Binding<TrendRange>(
            get: { isMonth ? .month : .week },
            set: { picked in
                if picked == .month, !pro.isPro {
                    pendingMonth = true
                    paywall = .monthlyTrends
                } else {
                    range = picked
                }
            }
        )
        return Picker("기간", selection: selection) {
            Text("주").tag(TrendRange.week)
            Text("월").tag(TrendRange.month)
        }
        .pickerStyle(.segmented)
        .fixedSize()
        .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { coachFrames[.range] = $0 }
        .accessibilityHint(pro.isPro ? "" : String(localized: "슈가캡 Pro에서 월 추이를 볼 수 있어요"))
        .accessibilityIdentifier("trend-range")
    }

    /// 단위는 숫자 어깨 위. 자리 수가 늘면 글자를 줄여 한 줄에 둔다.
    /// `digits`는 켜진 면 중 가장 긴 숫자의 글자 수. 당·카페인을 넘겨도 큰 숫자 크기가 같다(2026-10-07 대표님 "양쪽 숫자 크기 맞춰줘").
    private func figure(total: Double, digits: Int) -> some View {
        let text = Amount.number(total.rounded())
        let size = Self.figureSize(digits: max(digits, text.count))
        return HStack(alignment: .top, spacing: 6) {
            Text(text)
                .font(AppFont.pretendardFixed(size, .extraBold))
                .tracking(-0.045 * size)
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.5)
                // 음수 자간은 마지막 글자 뒤에도 붙어 끝자리가 단위에 덮인다. 줄인 만큼 돌려준다.
                .padding(.trailing, 0.045 * size)
                // 글꼴 위아래 여백(숫자 높이의 약 1/4씩)을 프로토 줄 높이 0.9만큼 걷어 낸다. CI 스크린샷 실측(2026-10-06).
                .padding(.top, -0.18 * size)
                .padding(.bottom, -0.15 * size)
                .contentTransition(.numericText())
            Text(side.unit)
                .font(AppFont.pretendard(22, .bold, relativeTo: .title2))
                .padding(.top, size * 0.03)
        }
        .foregroundStyle(Color.ink)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("남긴 \(side.label) \(text) \(side.unit)")
        .accessibilityIdentifier("trend-total")
    }

    private static func figureDigits(_ tables: [CupSide: TrendTable]) -> Int {
        tables.values.map { Amount.number($0.total.rounded()).count }.max() ?? 1
    }

    static func figureSize(digits: Int) -> CGFloat {
        switch digits {
        case ...2: return 150
        case 3: return 124
        case 4...5: return 100
        default: return 80
        }
    }

    /// 지면 끝줄: 왼쪽 지난주 비교(Pro), 오른쪽 하루 기준. 비교가 없으면 기준만 오른쪽에 남는다.
    private func deck(today: DayKey) -> some View {
        HStack(spacing: 12) {
            if let note = compareNote(today: today) {
                note
                    .lineLimit(2)
                    .minimumScaleFactor(0.8)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .accessibilityIdentifier("trend-compare")
            } else {
                Spacer(minLength: 0)
            }
            limitLink
        }
        .font(AppFont.pretendard(15, .regular, relativeTo: .subheadline))
        .foregroundStyle(.secondary)
        .frame(minHeight: 44)
        .overlay(alignment: .top) {
            Rectangle().fill(Self.hairline).frame(height: 1)
        }
    }

    /// 지난주 같은 요일까지 대비 남긴 양의 차이(이번 주를 볼 때만, 2026-10-27 무료로 풂). 지난주 그 기간 기록이 없으면 nil.
    private func weekChange(_ cupSide: CupSide, today: DayKey) -> Double? {
        guard !isMonth, weekStart == nil else { return nil }
        return TrendTable.calendarWeekChange(
            entries: entries, closedDays: closedDays, boundaryHour: boundaryHour, today: today, side: cupSide,
            limit: cupSide.limit(limits)
        )
    }

    /// 큰 숫자가 "남긴 양"이라 비교도 남긴 양으로 한다.
    private func compareNote(today: DayKey) -> Text? {
        guard let diff = weekChange(side, today: today) else { return nil }
        let rounded = diff.rounded()
        guard rounded != 0 else { return Text("지난주만큼 남겼어요") }
        let number = Amount.number(abs(rounded))
        let amount = (rounded > 0 ? Text("\(number)\(side.unit) 더") : Text("\(number)\(side.unit) 덜"))
            .font(AppFont.pretendard(15, .bold, relativeTo: .subheadline))
            .foregroundStyle(Color.ink)
        return Text("지난주보다 \(amount) 남겼어요")
    }

    /// 하루 기준(2026-10-05 설정에서 옮겨 옴). 큰 숫자가 이 기준에서 남긴 양이라 바로 아래 끝줄에 둔다.
    private var limitLink: some View {
        let isReducing = goals.contains { $0.side == side.rawValue }
        return Button {
            if !justSlid { limitSide = side }
        } label: {
            HStack(spacing: 6) {
                Text(isReducing ? String(localized: "줄이는 중") : String(localized: "하루 기준"))
                Text("\(Amount.number(limit)) \(side.unit)")
                    .font(AppFont.pretendard(15, .bold, relativeTo: .subheadline))
                    .monospacedDigit()
                    .foregroundStyle(Color.ink)
                Image(systemName: "chevron.right")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(.tertiary)
            }
            .lineLimit(1)
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(PressScaleStyle())
        .fixedSize()
        .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { coachFrames[.limit] = $0 }
        .accessibilityElement(children: .combine)
        .accessibilityLabel(
            isReducing
                ? Text("\(side.label) 하루 기준 \(Amount.number(limit)) \(side.unit), 줄이는 중")
                : Text("\(side.label) 하루 기준 \(Amount.number(limit)) \(side.unit)")
        )
        .accessibilityIdentifier("trend-limit")
    }

    // MARK: - 장면

    /// 벽(캐릭터) 위로 잔 끝이 올라오고, 잔 몸통부터 식탁이다. 점은 식탁 위.
    /// 당↔카페인을 넘길 때 글자는 제자리에서 바뀌고 그림만 옆으로 밀린다(2026-10-06 대표님 "페이드 말고 슬라이드").
    /// 캐릭터 층은 잔 층보다 빨리, 더 탱탱한 스프링으로 움직여 앞서 달려 나가고 멈출 때 통 튄다.
    private func scene(tables: [CupSide: TrendTable], width: CGFloat, kainHangs: Bool) -> some View {
        VStack(spacing: 0) {
            Color.clear.frame(height: Self.wallHeight - Self.cupRise)
            pager(width: width, page: cupPage, drag: dragX) { pageSide in
                cupRow(table: tables[pageSide], side: pageSide, width: width)
            }
            sideDots
                .frame(maxWidth: .infinity)
                .overlay(alignment: .trailing) { capCount }
                .padding(.top, 10)
                .padding(.bottom, 20)
        }
        .background(alignment: .top) {
            VStack(spacing: 0) {
                pager(width: width, page: castPage, drag: dragX * castLead) { pageSide in
                    if !(pageSide == .caffeine && kainHangs) {
                        characterWall(table: tables[pageSide], side: pageSide, width: width)
                    }
                }
                .frame(height: Self.wallHeight)
                // 식탁 모서리 아래(식탁 뒤)와 화면 옆만 자른다. 위는 열어 두어 누르면 뛰는 반응이 벽 위로 넘어가도 안 잘린다.
                .mask(alignment: .bottom) {
                    Rectangle().frame(height: Self.wallHeight + 160)
                }
                Self.tableTop
                    .overlay(alignment: .top) { Self.tableEdge.frame(height: 1) }
            }
        }
    }

    /// 캐릭터가 손가락보다 앞서 가는 비율. 동작 줄이기면 잔과 같이 움직인다.
    private var castLead: CGFloat { reduceMotion ? 1 : 1.3 }

    /// 두 쪽을 옆으로 나란히 놓고 지금 쪽만 화면에 둔다. 안 보이는 쪽은 보이스오버에서 뺀다.
    private func pager<Content: View>(
        width: CGFloat, page: CGFloat, drag: CGFloat, @ViewBuilder content: @escaping (CupSide) -> Content
    ) -> some View {
        HStack(spacing: 0) {
            ForEach(trackedSides) { pageSide in
                content(pageSide)
                    .frame(width: width)
                    .accessibilityHidden(pageSide != side)
            }
        }
        .frame(width: width, alignment: .leading)
        .offset(x: -page * width + drag)
    }

    @ViewBuilder
    private func cupRow(table: TrendTable?, side pageSide: CupSide, width: CGFloat) -> some View {
        if let table {
            HStack(alignment: .bottom, spacing: 0) {
                ForEach(Array(table.cups.enumerated()), id: \.element.id) { index, cup in
                    // 보이는 면만 민다. 옆 면까지 밀면 화면 밖 오른쪽 줄이 끌려 들어온다.
                    TrendRevealClock(start: pageSide == side ? revealStart : nil, frozenAt: revealFrozenAt) { r in
                        cupColumn(cup, index: index, side: pageSide)
                            .offset(x: TrendReveal.cupShift(r, index: index, width: Double(width)))
                    }
                    .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { frame in
                        if cup.isNow, pageSide == side { coachFrames[.todayCup] = frame }
                    }
                }
            }
            .padding(.horizontal, 8)
            .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { frame in
                if pageSide == side { coachFrames[.cups] = frame }
            }
        }
    }

    /// 캐릭터는 지금 잔 뒤에 선다. 몸 가장자리를 그 잔 가운데에 맞추고, 왼쪽 절반이면 반대쪽으로 비켜 선다.
    /// 식탁 모서리 아래는 잘린다(식탁 뒤에 서 있다).
    @ViewBuilder
    private func characterWall(table: TrendTable?, side pageSide: CupSide, width: CGFloat) -> some View {
        if let table {
            let count = CGFloat(max(table.cups.count, 1))
            let at = CGFloat(table.nowIndex)
            let cupX: CGFloat = 8 + (width - 16) * (at + 0.5) / count
            let height: CGFloat = pageSide == .sugar ? 190 : 168
            let sink: CGFloat = pageSide == .sugar ? 64 : 40
            let fromLeft = at < count / 2
            let boxWidth: CGFloat = fromLeft ? max(0, width - cupX + 4) : cupX + 4
            // 첫 등장에서 카인은 위에서 떨어진다. 로슈는 아래 걷기로 들어오니 시계를 돌리지 않는다.
            TrendRevealClock(start: pageSide == .caffeine ? revealStart : nil, frozenAt: revealFrozenAt) { r in
                let drop = TrendReveal.drop(r)
                Group {
                    if pageSide == .sugar, let start = roshuWalkAt {
                        // 서는 자리에서 가까운 화면 옆 밖까지(그림이 다 가려지는 거리). 지금 잔 오른쪽에 서면 오른쪽에서 들어온다.
                        let distance: CGFloat = fromLeft ? width - cupX + 16 : -(cupX + 16)
                        TrendWalkIn(
                            asset: pageSide.characterAsset, height: height,
                            distance: distance, start: start, frozenAt: walkFrozenAt
                        )
                    } else {
                        CastMember(
                            asset: pageSide.characterAsset, side: pageSide, level: affinityLevel(pageSide), height: height,
                            away: fromLeft ? 1 : -1, dragLean: dragLean(width: width),
                            direction: leanDirection, trigger: leanTrigger, animates: !reduceMotion
                        )
                    }
                }
                .opacity(drop.opacity)
                .offset(y: drop.y)
            }
            .frame(width: boxWidth, alignment: fromLeft ? .leading : .trailing)
            .frame(maxWidth: .infinity, alignment: fromLeft ? .trailing : .leading)
            .frame(height: Self.wallHeight, alignment: .top)
            .offset(y: Self.wallHeight - height + sink)
            .accessibilityHidden(true)
        }
    }

    /// 끄는 동안 캐릭터는 끌려가듯 뒤로 젖혀진다(도). 왼쪽으로 끌면 머리가 오른쪽에 남는다.
    private func dragLean(width: CGFloat) -> Double {
        guard !reduceMotion, width > 0 else { return 0 }
        return min(8, max(-8, Double(-dragX / width) * 14))
    }

    /// 누르면 나오는 반응이 사이 단계를 따른다(로슈). 호감도 화면은 빠졌어도 점수는 쌓인다(§4.8).
    private func affinityLevel(_ cupSide: CupSide) -> Int {
        AffinityMath.level(points: affinities.first { $0.character == cupSide.characterID }?.points ?? 0)
    }

    // MARK: - 가끔 나오는 등장

    /// 카인은 지면 끝줄 왼쪽이 비어 있을 때만 매달린다. 지난주 비교 글이 있으면 글을 가려서 평소처럼 선다.
    /// 카페인을 껐으면 매달리지 않는다.
    private func kainHangs(today: DayKey) -> Bool {
        kainHanging && trackedSides.contains(.caffeine) && weekChange(.caffeine, today: today) == nil
    }

    /// 끝줄 선에 발을 건 카인. 글자는 제자리지만 카인은 카페인 쪽 캐릭터라 캐릭터 층과 같이 밀린다.
    private func hangingKain(width: CGFloat) -> some View {
        let box = TrendHangingKain.box
        // 지면 안쪽 좌표(가로 여백 24 안). 화면 너비의 34% 자리 = 오른쪽 하루 기준 글자와 겹치지 않는 곳.
        let hookX: CGFloat = width * 0.34 - 24
        let slide: CGFloat = (pageIndex(.caffeine) - castPage) * width + dragX * castLead
        return TrendHangingKain(
            isActive: side == .caffeine && dragX == 0,
            frozenAt: entranceFrozenAt ?? (reduceMotion ? 0 : nil)
        )
        .offset(x: hookX - box / 2 + slide, y: -box / 2)
    }

    /// Debug 스크린샷에서 멈출 시각(`-trendEntranceAt 1.6`).
    private var entranceFrozenAt: Double? {
        #if DEBUG
        if UserDefaults.standard.object(forKey: "trendEntranceAt") != nil {
            return UserDefaults.standard.double(forKey: "trendEntranceAt")
        }
        #endif
        return nil
    }

    // MARK: - 첫 등장(§4.9)

    /// Debug 스크린샷에서 첫 등장을 멈출 시각(`-trendRevealAt 2`).
    private var revealFrozenAt: Double? {
        #if DEBUG
        if UserDefaults.standard.object(forKey: "trendRevealAt") != nil {
            return UserDefaults.standard.double(forKey: "trendRevealAt")
        }
        #endif
        return nil
    }

    /// 로슈 걷기를 멈출 시각. 첫 등장이면 그 시계에서 걷기 시작 시각만큼 뺀다.
    private var walkFrozenAt: Double? {
        entranceFrozenAt ?? revealFrozenAt.map { $0 - TrendReveal.walkStart }
    }

    /// 첫 등장을 띄울 면. Debug는 `-trendReveal sugar|caffeine`.
    private var revealSide: CupSide? {
        #if DEBUG
        if let raw = UserDefaults.standard.string(forKey: "trendReveal"), let forced = CupSide(rawValue: raw) { return forced }
        #endif
        return reveal
    }

    /// 화면을 처음 열 때 한 번. 가끔 나오는 등장(`pickEntrance`)은 건너뛴다.
    private func startReveal() {
        guard !entrancePicked, let revealSide else { return }
        entrancePicked = true
        let shown = CupSide.visible(revealSide, in: trackedSides)
        pickedSide = shown
        cupPage = pageIndex(shown)
        castPage = pageIndex(shown)
        guard !reduceMotion else {
            coachStep = 0
            return
        }
        let start = Date()
        revealStart = start
        if shown == .sugar { roshuWalkAt = start.addingTimeInterval(TrendReveal.walkStart) }
    }

    /// 글자가 다 내려오면 안내를 띄우고 시계를 멈춘다. 스크린샷(`-trendRevealAt`)은 그 장면에 멈춰 둔다.
    private func runReveal() async {
        guard let start = revealStart else { return }
        if let frozen = revealFrozenAt {
            if frozen >= TrendReveal.coachAt { coachStep = Self.screenshotCoachStep(count: coachSteps.count) }
            return
        }
        let left = TrendReveal.coachAt - Date().timeIntervalSince(start)
        if left > 0 { try? await Task.sleep(for: .seconds(left)) }
        guard !Task.isCancelled else { return }
        revealStart = nil
        withAnimation(.easeOut(duration: 0.3)) { coachStep = 0 }
    }

    /// Debug `-trendCoachStep 3`(1부터). 없으면 첫 단계.
    private static func screenshotCoachStep(count: Int) -> Int {
        #if DEBUG
        let raw = UserDefaults.standard.integer(forKey: "trendCoachStep")
        if raw > 0 { return min(raw, count) - 1 }
        #endif
        return 0
    }

    /// 1 잔 → 2 넘기기(두 면을 켰을 때만) → 3 하루 기준 → 4 기간(월 통계).
    /// 하루 기준·월 통계 안내는 대표님 2026-11-21 "튜토리얼에서 하루기준 변경 가능하다고", "월 탭으로 넘어가서 이 달 통계 볼 수 있다는 안내도".
    private var coachSteps: [TrendCoachStep] {
        let limitStep = TrendCoachStep(spot: .limit, message: String(localized: "하루 기준은 여기서 바꿀 수 있어요. 설정에서도 돼요"))
        if coachOnlyLimit { return [limitStep] }
        var steps = [TrendCoachStep(spot: .todayCup, message: String(localized: "잔을 누르면 그날 마신 기록이 열려요"))]
        if trackedSides.count > 1 {
            let message = side == .sugar ? String(localized: "옆으로 넘기면 카페인 잔이에요") : String(localized: "옆으로 넘기면 당 잔이에요")
            steps.append(TrendCoachStep(spot: .cups, message: message))
        }
        steps.append(limitStep)
        let range = pro.isPro
            ? String(localized: "월 보기로 바꾸면 이 달 통계를 볼 수 있어요")
            : String(localized: "월 보기로 바꾸면 이 달 통계를 볼 수 있어요 (Pro)")
        steps.append(TrendCoachStep(spot: .range, message: range))
        return steps
    }

    private func advanceCoach() {
        guard let coachStep else { return }
        if coachSteps[min(coachStep, coachSteps.count - 1)].spot == .limit { limitCoachSeen = true }
        if coachStep + 1 >= coachSteps.count && !coachOnlyLimit { revealPending = "" }
        withAnimation(.easeOut(duration: 0.25)) {
            self.coachStep = coachStep + 1 < coachSteps.count ? coachStep + 1 : nil
        }
    }

    /// 첫 등장이 아닌 진입에서, 하루 기준 단계를 못 본 사람에게 그 단계만 한 번(`TrendLimitCoach`).
    /// Debug는 스크린샷·UI 테스트가 추이를 바로 여는 일이 많아 `-trendLimitCoach on`일 때만 띄운다.
    /// `-trendLimitCoach reset`은 본 기록을 지우고 띄운다(앞 테스트가 남긴 기록과 상관없이 스크린샷을 찍는다).
    private func startLimitCoach() {
        #if DEBUG
        let mode = UserDefaults.standard.string(forKey: "trendLimitCoach")
        guard mode == "on" || mode == "reset" else { return }
        if mode == "reset" { limitCoachSeen = false }
        #endif
        guard revealSide == nil, !limitCoachSeen, !isMonth, coachStep == nil else { return }
        coachOnlyLimit = true
    }

    private func runLimitCoach() async {
        guard coachOnlyLimit else { return }
        if !reduceMotion { try? await Task.sleep(for: .seconds(TrendLimitCoach.delay)) }
        guard !Task.isCancelled, coachStep == nil, !isMonth else { return }
        withAnimation(.easeOut(duration: 0.3)) { coachStep = 0 }
    }

    /// 지면 글자 한 줄. 첫 등장이면 위에서 차례로 내려온다.
    private func revealLine<Content: View>(_ index: Int, @ViewBuilder _ content: () -> Content) -> some View {
        let view = content()
        return TrendRevealClock(start: revealStart, frozenAt: revealFrozenAt) { r in
            let line = TrendReveal.line(r, index: index)
            view
                .opacity(line.opacity)
                .offset(y: line.y)
        }
    }

    /// 화면을 열 때 한 번 뽑는다. 하루 기준 화면에서 돌아올 때는 다시 뽑지 않는다.
    private func pickEntrance() {
        guard !entrancePicked else { return }
        entrancePicked = true
        #if DEBUG
        // CI 스크린샷·UI 테스트는 같은 화면이 나와야 한다: `-trendEntrance walk|hang`으로만 띄운다.
        let defaults = UserDefaults.standard
        if let forced = defaults.string(forKey: "trendEntrance") {
            if forced == "walk" { roshuWalkAt = Date() }
            if forced == "hang" { kainHanging = true }
            return
        }
        if defaults.object(forKey: "idleAt") != nil || defaults.object(forKey: "initialTab") != nil { return }
        #endif
        if !reduceMotion, side == .sugar, Double.random(in: 0 ..< 1) < TrendEntrance.chance { roshuWalkAt = Date() }
        kainHanging = Double.random(in: 0 ..< 1) < TrendEntrance.chance
    }

    /// 넘기기 시작하면 걸어오던 로슈는 바로 제자리에 선다. 넘기는 동안 매 프레임 그리면 층보다 늦게 따라온다.
    private func standRoshu() {
        if roshuWalkAt != nil, walkFrozenAt == nil { roshuWalkAt = nil }
    }

    @ViewBuilder
    private func cupColumn(_ cup: TableCup, index: Int, side pageSide: CupSide) -> some View {
        let weekday = Self.weekdays[cup.day.weekday() - 1]
        Button {
            if !justSlid { dayLog = cup.day }
        } label: {
            cupFace(cup, label: cup.isNow ? String(localized: "오늘") : weekday, width: 50, dimmed: !cup.recorded, side: pageSide)
        }
        .buttonStyle(PressScaleStyle())
        // 오늘 이후 날은 아직 열 기록이 없다.
        .disabled(cup.isFuture)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: "\(Self.weekdayNames[cup.day.weekday() - 1]) \(cupDescription(cup, side: pageSide))"))
        .accessibilityAddTraits(.isButton)
        .accessibilityIdentifier("shelf-\(cup.day.rawValue)")
    }

    private func cupDescription(_ cup: TableCup, side pageSide: CupSide) -> String {
        guard cup.recorded else { return String(localized: "기록 없음") }
        let limit = pageSide.limit(limits)
        let over = cup.used - limit
        if over > 0 { return String(localized: "기준보다 \(Amount.number(over.rounded())) \(pageSide.unit) 더 마심") }
        let left = Amount.number(max(0, limit - cup.used).rounded())
        return String(localized: "남은 \(pageSide.label) \(left) \(pageSide.unit)")
    }

    private func cupFace(_ cup: TableCup, label: String, width: CGFloat, dimmed: Bool, side pageSide: CupSide) -> some View {
        let limit = pageSide.limit(limits)
        let left = max(0, limit - cup.used)
        let step = cup.recorded ? CupLevel.step(remaining: left, limit: limit) : 0
        return VStack(spacing: 2) {
            CupCrop(asset: CupLevel.cutoutName(setID: pageSide.cupSetID, step: step))
                .frame(width: width, height: width * Self.glassAspect)
                .opacity(dimmed ? 0.4 : 1)
            amountText(cup, left: left, over: cup.used - limit, side: pageSide)
                .padding(.top, 8)
            Text(label)
                .font(AppFont.pretendard(12, cup.isNow ? .semibold : .regular, relativeTo: .caption))
                .foregroundStyle(cup.isNow ? Color.ink : Color.secondary)
                .lineLimit(1)
                .frame(minHeight: 18)
        }
        .frame(maxWidth: .infinity)
        .contentShape(Rectangle())
    }

    /// 잔 아래 숫자: 남긴 양, 넘겼으면 +넘긴 양(색), 기록 없으면 -. 단위는 큰 숫자에만 붙인다.
    private func amountText(_ cup: TableCup, left: Double, over: Double, side pageSide: CupSide) -> some View {
        Group {
            if !cup.recorded {
                Text("-")
                    .font(AppFont.pretendard(17, .medium, relativeTo: .body))
                    .foregroundStyle(Self.noRecord)
            } else if over > 0 {
                Text("+\(Amount.number(over.rounded()))")
                    .font(AppFont.pretendard(17, .bold, relativeTo: .body))
                    .foregroundStyle(Self.overColor(pageSide))
            } else {
                Text(Amount.number(left.rounded()))
                    .font(AppFont.pretendard(17, .bold, relativeTo: .body))
                    .foregroundStyle(Color.ink)
            }
        }
        .monospacedDigit()
        .tracking(-0.3)
        .lineLimit(1)
        .minimumScaleFactor(0.6)
    }

    // MARK: - 당↔카페인

    /// 병뚜껑 잔액(§4.9 2026-10-11, §4.10). 어디에 쓰는지는 말하지 않는다. 하나도 없으면 안 보인다.
    private var capTotal: Int {
        CapBalance.current(gifts: gifts, trades: trades)
    }

    @ViewBuilder
    private var capCount: some View {
        if capTotal > 0 {
            Text("병뚜껑 \(capTotal)개")
                .font(AppFont.pretendard(12, .medium, relativeTo: .caption))
                .monospacedDigit()
                .foregroundStyle(.secondary)
                .padding(.trailing, 20)
                .accessibilityIdentifier("trend-caps")
        }
    }

    private var sideDots: some View {
        HStack(spacing: 0) {
            ForEach(trackedSides.count > 1 ? trackedSides : []) { cupSide in
                Button {
                    settle(on: cupSide)
                } label: {
                    Circle()
                        .fill(cupSide == side ? Color.ink : Self.dotOff)
                        .frame(width: 7, height: 7)
                        .frame(width: 30, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(cupSide.label)
                .accessibilityAddTraits(cupSide == side ? .isSelected : [])
                .accessibilityIdentifier("trend-side-\(cupSide.rawValue)")
            }
        }
    }

    /// 오늘 탭처럼 손가락을 따라 밀린다. 왼쪽으로 밀면 카페인, 오른쪽으로 밀면 당. 끝에서는 고무줄처럼 덜 밀린다.
    /// 한 면만 켰으면 양쪽 다 끝이라 고무줄만 남는다.
    private func sideDrag(width: CGFloat) -> some Gesture {
        DragGesture(minimumDistance: 12)
            .onChanged { value in
                guard abs(value.translation.width) > abs(value.translation.height) else { return }
                sideDraggedAt = Date()
                standRoshu()
                let pullingPastEdge = (side == trackedSides.first && value.translation.width > 0)
                    || (side == trackedSides.last && value.translation.width < 0)
                dragX = pullingPastEdge ? value.translation.width * 0.25 : value.translation.width
            }
            .onEnded { value in
                guard abs(value.translation.width) > abs(value.translation.height) else {
                    settle(on: side)
                    return
                }
                let travel = value.predictedEndTranslation.width
                let step = travel < -width / 3 ? 1 : (travel > width / 3 ? -1 : 0)
                settle(on: neighbor(step: step))
            }
    }

    /// 방금(0.4초 안) 옆으로 끌었다. 손을 뗄 때 버튼 동작과 끌기 끝 중 어느 쪽이 먼저 오는지 정해져 있지 않아 시각으로 본다.
    private var justSlid: Bool {
        guard let sideDraggedAt else { return false }
        return Date().timeIntervalSince(sideDraggedAt) < 0.4
    }

    /// 켜진 면 순서에서 step만큼 옆 면. 끝을 넘으면 끝 면.
    private func neighbor(step: Int) -> CupSide {
        guard let index = trackedSides.firstIndex(of: side) else { return side }
        return trackedSides[min(max(index + step, 0), trackedSides.count - 1)]
    }

    /// 잔 층은 오늘 탭과 같은 스프링, 캐릭터 층은 더 빠르고 덜 감쇠된 스프링이라 먼저 도착해 살짝 지나쳤다 선다.
    private func settle(on next: CupSide) {
        let target = pageIndex(next)
        if next != side {
            standRoshu()
            leanDirection = next == .caffeine ? -1 : 1
            leanTrigger += 1
        }
        withAnimation(reduceMotion ? .easeInOut(duration: 0.25) : .spring(response: 0.45, dampingFraction: 0.86)) {
            pickedSide = next
            cupPage = target
            dragX = 0
        }
        withAnimation(reduceMotion ? .easeInOut(duration: 0.25) : .spring(response: 0.36, dampingFraction: 0.7)) {
            castPage = target
        }
    }

    // MARK: - 동작

    private func delete(_ targets: [Entry]) {
        for entry in targets { context.delete(entry) }
        do {
            try context.save()
            WidgetCenter.shared.reloadAllTimelines()
        } catch {
            Self.logger.error("기록 삭제 실패: \(String(describing: error), privacy: .public)")
            context.rollback()
            failureMessage = String(localized: "기록 삭제에 실패했어요. 다시 시도해 주세요.")
        }
    }

    /// 하루 기록 시트 편집에서 바꾼 잔 수.
    private func changeCount(_ entry: Entry, _ count: CupCount) {
        entry.setCount(count)
        do {
            try context.save()
            WidgetCenter.shared.reloadAllTimelines()
        } catch {
            Self.logger.error("기록 잔 수 저장 실패(\(entry.id.uuidString, privacy: .public)): \(String(describing: error), privacy: .public)")
            context.rollback()
            failureMessage = String(localized: "기록 수정에 실패했어요. 다시 시도해 주세요.")
        }
    }

    /// 지난날 하루 기록 시트에서 더한 음료.
    private func add(_ entry: Entry) {
        context.insert(entry)
        do {
            try context.save()
            WidgetCenter.shared.reloadAllTimelines()
        } catch {
            Self.logger.error("지난날 기록 저장 실패: \(String(describing: error), privacy: .public)")
            context.rollback()
            failureMessage = String(localized: "기록을 저장하지 못했어요. 다시 시도해 주세요.")
        }
    }

    /// CI 스크린샷 전용(Debug). `-trendSide caffeine`, `-trendRange month`, `-trendLimit sugar`(하루 기준 화면을 바로 연다),
    /// `-screenshotTrendDayLog <며칠 전>`.
    /// 등장은 `pickEntrance`: `-trendEntrance walk|hang` + `-trendEntranceAt 1.7`.
    private func applyScreenshotArguments(today: DayKey) {
        #if DEBUG
        let defaults = UserDefaults.standard
        if defaults.string(forKey: "trendSide") == "caffeine" {
            pickedSide = .caffeine
            let shown = CupSide.visible(.caffeine, in: trackedSides)
            cupPage = pageIndex(shown)
            castPage = pageIndex(shown)
        }
        if defaults.string(forKey: "trendRange") == "month" { range = .month }
        // `-trendWeeksAgo 1` = 지난주(월~일), `-trendMonthsAgo 1` = 지난달 달력.
        if defaults.integer(forKey: "trendWeeksAgo") > 0 {
            weekStart = today.weekStart().shifted(by: -7 * defaults.integer(forKey: "trendWeeksAgo"))
        }
        if defaults.integer(forKey: "trendMonthsAgo") > 0 {
            let thisMonth = DayKey(year: today.year, month: today.month, day: 1)
            monthShown = MonthTrendsView.shift(thisMonth, by: -defaults.integer(forKey: "trendMonthsAgo"))
        }
        if let raw = defaults.string(forKey: "trendLimit"), let limitSide = CupSide(rawValue: raw) { self.limitSide = limitSide }
        // `-screenshotTrendDayLog 2` = 이틀 전 하루 기록 시트(지난날 "음료 추가").
        if defaults.object(forKey: "screenshotTrendDayLog") != nil {
            let back = defaults.integer(forKey: "screenshotTrendDayLog")
            dayLog = DayKey(at: AppClock.now, boundaryHour: boundaryHour).shifted(by: -back)
        }
        #endif
    }
}

enum TrendRange: String, CaseIterable, Identifiable {
    case week
    case month

    var id: String { rawValue }
}

extension DayKey: Identifiable {
    var id: String { rawValue }
}

/// 넘길 때의 캐릭터. 출발하면 끌려가듯 뒤로 젖혀지고 몸이 늘어나며, 도착하면 앞으로 쏠리고 납작해졌다 통 튀며 선다.
/// 그림 한 장을 바닥 기준으로 기울이고 늘리기만 한다(에어브러시·잔상 없음).
/// 누르면 호감도 화면에 있던 몸짓으로 반응한다(`PokeMath`·`ReactionMotion`, 2026-10-06 대표님 "추이에서도 터치").
private struct CastMember: View {
    let asset: String
    let side: CupSide
    let level: Int
    let height: CGFloat
    /// 잔에서 멀어지는 쪽(+1 오른쪽). 경계하며 비켜설 때 잔 뒤로 숨지 않게 이쪽으로 간다.
    let away: Double
    /// 손가락으로 끄는 동안의 젖힘(도).
    let dragLean: Double
    /// 화면에서 움직인 방향. 왼쪽 -1, 오른쪽 +1.
    let direction: Double
    let trigger: Int
    let animates: Bool

    @State private var reaction: PokeReaction?
    @State private var reactionStart: Date?
    @State private var lastTap: Date?
    @State private var combo = 0
    @State private var taps = 0

    /// 가장 긴 반응(squish·flip 1.3초, wary 1.4초)이 끝난 뒤 그리기를 멈춘다.
    private static let reactionLength = 1.5

    var body: some View {
        TimelineView(.animation(minimumInterval: nil, paused: reactionStart == nil || !animates)) { timeline in
            let elapsed: Double = reactionStart.map { timeline.date.timeIntervalSince($0) } ?? .infinity
            let pose = ReactionMotion.pose(reaction, at: animates ? elapsed : .infinity)
            Image(asset)
                .resizable()
                .scaledToFit()
                .frame(height: height)
                .scaleEffect(x: pose.scaleX, y: pose.scaleY, anchor: .bottom)
                .rotationEffect(.degrees(pose.rotation), anchor: side == .sugar ? .bottom : UnitPoint(x: 0.5, y: 0.55))
                .offset(x: pose.x * away, y: pose.y)
        }
        .contentShape(Rectangle())
        .onTapGesture(perform: poke)
        .sensoryFeedback(trigger: taps) { _, _ in
            reaction == .squish || reaction == .bounce ? .impact(weight: .heavy) : .impact(weight: .light)
        }
        .task(id: taps) {
            guard reactionStart != nil else { return }
            try? await Task.sleep(for: .seconds(Self.reactionLength))
            guard !Task.isCancelled else { return }
            reactionStart = nil
            reaction = nil
        }
        .keyframeAnimator(initialValue: CastPose(), trigger: trigger) { view, pose in
                view
                    .scaleEffect(x: animates ? pose.stretch : 1, y: animates ? 1 / pose.stretch : 1, anchor: .bottom)
                    .rotationEffect(.degrees(dragLean + (animates ? pose.lean * direction : 0)), anchor: .bottom)
            } keyframes: { _ in
                // lean은 움직이는 쪽 기준: 음수 = 뒤로 젖힘, 양수 = 앞으로 쏠림.
                KeyframeTrack(\.lean) {
                    CubicKeyframe(-9, duration: 0.12)
                    CubicKeyframe(7, duration: 0.2)
                    SpringKeyframe(0, duration: 0.45, spring: .bouncy)
                }
                KeyframeTrack(\.stretch) {
                    CubicKeyframe(1.07, duration: 0.12)
                    CubicKeyframe(0.94, duration: 0.2)
                    SpringKeyframe(1, duration: 0.45, spring: .bouncy)
                }
            }
    }

    private func poke() {
        let now = Date()
        combo = PokeMath.combo(previous: combo, lastTap: lastTap, now: now)
        reaction = PokeMath.reaction(side: side, level: level, combo: combo, tap: taps)
        reactionStart = now
        lastTap = now
        taps += 1
    }
}

private struct CastPose {
    var lean: Double = 0
    var stretch: Double = 1
}

/// 주↔월 토글을 막대 오른쪽 위에 둔다. iOS 26+는 막대 항목에 유리 배경을 씌워, 세그먼트 컨트롤 자체 바탕과 겹쳐
/// 테두리가 두 겹이 되고 선택 알약이 바깥 캡슐과 어긋났다(빌드 407 대표님 "주 월 스위치 이거 대체 언제 고쳐줄거임").
/// 그 공유 배경을 끈다. 배포 대상이 17이라 툴바 빌더 안에서 `#available`을 못 써 뷰 단계에서 나눈다.
private struct RangeToggleItem<Toggle: View>: ViewModifier {
    let toggle: Toggle

    func body(content: Content) -> some View {
        if #available(iOS 26.0, *) {
            content.toolbar {
                ToolbarItem(placement: .topBarTrailing) { toggle }
                    .sharedBackgroundVisibility(.hidden)
            }
        } else {
            content.toolbar {
                ToolbarItem(placement: .topBarTrailing) { toggle }
            }
        }
    }
}
