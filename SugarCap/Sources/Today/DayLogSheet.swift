import SwiftUI

/// 하루 기록 시트(2026-09-26 HTML 프로토타입 확정). 오늘 화면 큰 숫자를 누르면 열리고, 추이에서 날짜를 눌러도 같은 시트다.
/// 합계 둘(당·카페인, 하루 기준 대비) → 기록 줄. "편집"을 누르면 줄 앞에 지우기 버튼, 줄 오른쪽에 잔 수 스테퍼가 나온다.
/// 기록 시트에서 오늘 기록 목록을 뺀 대신 여기서 보고 지운다.
struct DayLogSheet: View {
    let day: DayKey
    let isToday: Bool
    /// 그날 기록, 최신순.
    let entries: [Entry]
    let limits: DailyLimits
    /// 기록 줄 썸네일 색을 찾는 데만 쓴다.
    let catalog: CatalogIndex
    let onDelete: ([Entry]) -> Void
    /// 편집 중 줄 오른쪽 스테퍼로 잔 수를 바꾼다(대표님 2026-11-29). 당·카페인은 잔 수에 맞춰 다시 곱한다(`Entry.setCount`).
    let onChangeCount: (Entry, CupCount) -> Void
    /// 지난날에 음료를 더한다(빌드 215 대표님 "여기서 기록 수정 가능하게"). nil이면 추가 버튼이 없다(오늘은 컵을 누른다).
    var onAdd: ((Entry) -> Void)?

    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.trackedSides) private var trackedSides
    @Environment(\.drinkTutorial) private var tutorial
    @State private var isEditing = false
    /// 첫 기록 안내에서 밝힐 자리(화면 좌표): 편집 버튼 → 맨 위 줄 지우기 → 닫기.
    @State private var editFrame: CGRect = .zero
    @State private var deleteFrame: CGRect = .zero
    @State private var closeFrame: CGRect = .zero
    /// 기록 줄(과 음료 추가) 끝. 안내 글을 합계 숫자 대신 그 아래 빈 자리에 둔다.
    @State private var listEndY: CGFloat = 0
    @State private var isRecordPresented = false

    private var title: String {
        let base = isToday ? String(localized: "오늘 기록") : String(localized: "\(day.month)월 \(day.day)일 기록")
        return entries.isEmpty ? base : String(localized: "\(base) · \(entries.count)잔")
    }

    var body: some View {
        let totals = DayMath.totals(entries.map(\.consumption), limits: limits)
        VStack(spacing: 0) {
            SheetHeader(title: title) {
                if !entries.isEmpty {
                    Button(isEditing ? String(localized: "완료") : String(localized: "편집")) { isEditing.toggle() }
                        .tapTarget()
                        .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { editFrame = $0 }
                        .accessibilityIdentifier("daylog-edit")
                }
                Button("닫기") { dismiss() }
                    .tapTarget()
                    .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { closeFrame = $0 }
                    .accessibilityIdentifier("daylog-close")
            }

            ScrollView {
                LazyVStack(alignment: .leading, spacing: 0) {
                    ViewThatFits(in: .horizontal) {
                        HStack(alignment: .top, spacing: 32) { figures(totals) }
                        VStack(alignment: .leading, spacing: 14) { figures(totals) }
                    }
                    .padding(.horizontal, 24)
                    .padding(.top, 14)
                    .padding(.bottom, 18)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .overlay(alignment: .bottom) { Divider() }

                    if entries.isEmpty {
                        CaptionNote(text: isToday ? String(localized: "아직 기록이 없어요. 컵은 가득 찬 채로 기다리고 있어요.") : String(localized: "이날은 기록이 없어요."))
                            .padding(.top, 8)
                    } else {
                        ForEach(entries) { entry in
                            row(entry)
                                .transition(reduceMotion ? .opacity : .move(edge: .leading).combined(with: .opacity))
                        }
                        if isEditing {
                            CaptionNote(text: String(localized: "지운 음료만큼 컵이 다시 차요."))
                                .padding(.top, 6)
                        }
                    }
                    if onAdd != nil, !isEditing {
                        addButton
                    }
                    Color.clear.frame(height: 40)
                        .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).minY } action: { listEndY = $0 }
                }
                .animation(.easeOut(duration: 0.22), value: entries.map(\.id))
                .animation(.easeOut(duration: 0.18), value: isEditing)
            }
        }
        .overlay { coach }
        .interactiveDismissDisabled(tutorial != nil)
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .presentationCornerRadius(38)
        .presentationBackground(.regularMaterial)
        .onChange(of: entries.isEmpty) { _, isEmpty in
            if isEmpty { isEditing = false }
        }
        .sheet(isPresented: $isRecordPresented) {
            // 먹이기의 "음료 추가"와 같은 시트. 지난날이면 그날 23:59로 기록된다.
            FeedingRecordSheet(catalog: catalog, request: request(totals), place: .dayLog) { entry in onAdd?(entry) }
        }
    }

    /// 첫 기록 안내(`DrinkTutorial`): 편집 → 맨 위 줄(방금 넣은 연습 음료) 지우기 → 닫기.
    @ViewBuilder
    private var coach: some View {
        switch tutorial {
        case .log where !isEditing:
            CoachMark(
                hole: editFrame, text: String(localized: "편집을 탭하세요"),
                meaning: String(localized: "잘못 넣은 기록은 여기서 고치거나 지워요"), textTop: listEndY + 16
            ) { isEditing = true }
        case .log:
            if let first = entries.first {
                CoachMark(
                    hole: deleteFrame, radius: 22, text: String(localized: "빨간 동그라미를 탭하면 지워져요"),
                    meaning: String(localized: "연습 기록이라 지워도 괜찮아요")
                ) { onDelete([first]) }
            }
        case .close:
            CoachMark(
                hole: closeFrame, text: String(localized: "닫기를 탭하세요"),
                meaning: String(localized: "음료 기록 연습은 여기까지예요"), textTop: listEndY + 16
            ) { dismiss() }
        default:
            EmptyView()
        }
    }

    /// 이미 먹이기로 받은 호감도·선물은 되돌리지 않는다. 그날 남긴 양과 추이 잔만 바뀐다.
    private var addButton: some View {
        Button {
            isRecordPresented = true
        } label: {
            Label("음료 추가", systemImage: "plus")
                .font(AppFont.pretendard(16, .semibold, relativeTo: .body))
                .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                .contentShape(Rectangle())
        }
        .buttonStyle(PressScaleStyle())
        .padding(.horizontal, 24)
        .padding(.top, 10)
        .accessibilityIdentifier("daylog-add")
    }

    private func request(_ totals: DayTotals) -> FeedingRequest {
        FeedingRequest(
            kind: .pastDay(day), sugarLeftG: totals.leftSugarG, caffeineLeftMg: totals.leftCaffeineMg,
            limits: limits, sugarOverG: totals.overSugarG, caffeineOverMg: totals.overCaffeineMg
        )
    }

    @ViewBuilder
    private func figures(_ totals: DayTotals) -> some View {
        // 끈 면(설정 "기록할 것")은 합계도 숨긴다.
        if trackedSides.contains(.sugar) { figure(totals.sugarG, side: .sugar) }
        if trackedSides.contains(.caffeine) { figure(totals.caffeineMg, side: .caffeine) }
    }

    private func figure(_ value: Double, side: CupSide) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(alignment: .firstTextBaseline, spacing: 3) {
                Text(Amount.number(value))
                    .font(AppFont.pretendard(40, .bold, relativeTo: .largeTitle))
                    .tracking(-1.6)
                    .monospacedDigit()
                Text(side.unit)
                    .font(AppFont.pretendard(17, .medium, relativeTo: .body))
                    .opacity(0.85)
            }
            Text("\(side.label) · 기준 \(Amount.number(side.limit(limits))) \(side.unit)")
                .font(AppFont.pretendard(12, .regular, relativeTo: .caption))
                .foregroundStyle(.secondary)
        }
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("daylog-\(side.rawValue)")
    }

    private func row(_ entry: Entry) -> some View {
        let name =
            entry.halfCup
            ? "\(entry.drinkName) ×½" : entry.quantity > 1 ? "\(entry.drinkName) ×\(entry.quantity)" : entry.drinkName
        let size = [Serving.displaySize(entry.sizeLabel), entry.variantLabel].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " ")
        let meta = [entry.loggedAt.formatted(date: .omitted, time: .shortened), entry.brandName, size]
            .filter { !$0.isEmpty }
            .joined(separator: " · ")
        // 직접 입력 기록(servingID 없음)이나 카탈로그에서 빠진 메뉴는 기본색 원.
        let liquid = entry.servingID.flatMap(catalog.drink(servingID:))?.liquid ?? LiquidBadge.fallback
        // 편집 중엔 수치 자리에 스테퍼가 선다. 둘 다 두면 작은 화면에서 이름이 몇 글자만 남는다. 바뀐 양은 위 합계로 본다.
        let figure: DrinkFigure? = isEditing
            ? nil
            : DrinkFigure(
                name: entry.drinkName, sugarG: entry.sugarG, caffeineMg: entry.caffeineMg,
                estimated: entry.estimated, estimatedOnly: entry.estimatedOnlySide
            )
        return DrinkLine(title: name, meta: meta, figure: figure, liquid: liquid) {
            if isEditing {
                Button {
                    onDelete([entry])
                } label: {
                    Image(systemName: "minus")
                        .font(.system(size: 13, weight: .bold))
                        .foregroundStyle(.white)
                        .frame(width: 24, height: 24)
                        .background(Color.red, in: Circle())
                        .tapTarget()
                }
                .buttonStyle(.plain)
                .padding(.leading, -8)
                .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { frame in
                    if entry.id == entries.first?.id { deleteFrame = frame }
                }
                .transition(.scale(scale: 0.6).combined(with: .opacity))
                .accessibilityLabel("\(name) 삭제")
                .accessibilityIdentifier("delete-entry")
            }
        } trailing: {
            if isEditing {
                QuantityStepper(count: Binding(get: { entry.count }, set: { onChangeCount(entry, $0) }))
                    .transition(.opacity)
            }
        }
        // 묶음 요소로 만들어야 식별자가 줄 하나에만 붙는다(안 묶으면 줄 안 글자마다 붙어 UI 테스트가 5배로 셌다).
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("entry-row")
    }
}
