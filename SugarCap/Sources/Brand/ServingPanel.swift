import SwiftData
import SwiftUI

/// 영향 미리보기 패널(2026-09-26 HTML 프로토타입 확정, SPEC §4.2). 브랜드 메뉴와 기록 시트 검색에서 메뉴를 누르면 뜬다.
/// 사이즈·원두 → "마시면 남는 당/카페인"(지금 → 마신 뒤, 컵 전후 사진) → 수량 + 추가.
/// 맨 아래 "더 가벼운 선택"을 누르면 그 음료로 바뀐다(SPEC §9.13, 오늘 기록할 때만).
/// 사이즈는 사이즈 선택 브랜드만, 원두는 더벤티만 나온다.
struct ServingPanel: View {
    let catalog: CatalogIndex
    let todayTotals: DayTotals
    let limits: DailyLimits
    let place: EntryPlace
    let onAdd: (ServingSelection, Brand) -> Void

    @State private var brand: Brand
    @State private var selection: ServingSelection
    @State private var alternative: LighterAlternative?
    @Query private var favorites: [FavoriteDrink]
    @Environment(\.modelContext) private var context
    @Environment(\.dismiss) private var dismiss
    @Environment(\.recordCup) private var recordCup
    @Environment(\.trackedSides) private var trackedSides
    @Environment(\.drinkTutorial) private var tutorial
    @State private var failureMessage: String?
    /// 첫 기록 안내에서 밝힐 추가 버튼(화면 좌표).
    @State private var addFrame: CGRect = .zero
    /// 패널 맨 아래 안내(`servingNote`) 끝. 첫 기록 안내 글을 패널 내용 대신 그 아래 빈 자리에 둔다.
    @State private var noteBottom: CGFloat = 0

    init(
        drink: Drink, brand: Brand, catalog: CatalogIndex, todayTotals: DayTotals, limits: DailyLimits, place: EntryPlace,
        onAdd: @escaping (ServingSelection, Brand) -> Void
    ) {
        _brand = State(initialValue: brand)
        self.catalog = catalog
        self.place = place
        self.todayTotals = todayTotals
        self.limits = limits
        self.onAdd = onAdd
        var initial = ServingSelection(drink: drink)
        #if DEBUG
        // CI 스크린샷이 반 잔 상태를 찍는다(`-screenshotHalfCup YES`).
        if UserDefaults.standard.bool(forKey: "screenshotHalfCup") { initial.stepDown() }
        #endif
        _selection = State(initialValue: initial)
    }

    private var isFavorite: Bool { favorites.contains { $0.key == selection.drinkKey } }

    private var kicker: String {
        let size = selection.serving.sizeLabel == "기본" ? nil : selection.serving.sizeLabel
        return [brand.name, selection.drink.temperatureLabel, size].compactMap { $0 }.joined(separator: " · ")
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                HStack(alignment: .top) {
                    // 고른 메뉴만 천천히 출렁인다(목록 썸네일은 정지, SPEC §9.7).
                    LiquidBadge(color: selection.drink.liquid, size: 56, isFlowing: true)
                        .padding(.trailing, 4)
                    VStack(alignment: .leading, spacing: 6) {
                        Text(kicker).kicker()
                        DrinkTitle(name: selection.drink.name)
                            .font(AppFont.pretendard(24, .bold, relativeTo: .title2))
                            .tracking(-0.5)
                    }
                    Spacer(minLength: 8)
                    StarButton(isOn: isFavorite) { toggleFavorite() }
                    Button("닫기") { dismiss() }
                        .font(AppFont.pretendard(15, .regular, relativeTo: .subheadline))
                        .tapTarget()
                        .accessibilityIdentifier("panel-close")
                }

                if selection.drink.servings.count > 1 {
                    Picker("사이즈", selection: $selection.servingIndex) {
                        ForEach(Array(selection.drink.servings.enumerated()), id: \.offset) { index, serving in
                            Text(serving.sizeLabel).tag(index)
                        }
                    }
                    .pickerStyle(.segmented)
                    .padding(.top, 12)
                }

                if !selection.serving.caffeineVariants.isEmpty {
                    Picker("원두", selection: $selection.variantIndex) {
                        ForEach(Array(selection.serving.caffeineVariants.enumerated()), id: \.offset) { index, variant in
                            Text(variant.label).tag(index)
                        }
                    }
                    .pickerStyle(.segmented)
                    .padding(.top, 12)
                }

                impact
                    .padding(.vertical, 20)

                HStack(spacing: 16) {
                    QuantityStepper(count: $selection.count)
                    Button {
                        onAdd(selection, brand)
                    } label: {
                        Text("추가")
                            .ctaLabel()
                            .foregroundStyle(.white)
                            .background(Color.accentColor, in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { addFrame = $0 }
                    .accessibilityIdentifier("add-entry")
                }

                if let note = brand.shownServingNote {
                    Text(note)
                        .font(AppFont.pretendard(12, .regular, relativeTo: .caption))
                        .foregroundStyle(.secondary)
                        .padding(.top, 12)
                        .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).maxY } action: { noteBottom = $0 }
                }

                if let alternative { lighterRow(alternative) }
            }
            .padding(.horizontal, 20)
            .padding(.top, 18)
            .padding(.bottom, 24)
        }
        .overlay {
            if tutorial == .record {
                CoachMark(
                    hole: addFrame.insetBy(dx: -6, dy: -6), text: String(localized: "추가를 탭하면 기록돼요"),
                    meaning: String(localized: "추가하면 이 음료의 당만큼 컵에서 빠져요"), textTop: noteBottom + 24
                ) {
                    onAdd(selection, brand)
                }
            }
        }
        .onChange(of: selection.drinkKey, initial: true) { refreshAlternative() }
        .interactiveDismissDisabled(tutorial != nil)
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .presentationCornerRadius(28)
        .presentationBackground(.regularMaterial)
        .alert(failureMessage ?? "", isPresented: Binding(get: { failureMessage != nil }, set: { if !$0 { failureMessage = nil } })) {
            Button("확인", role: .cancel) {}
        }
    }

    // MARK: - 더 가벼운 선택

    private func refreshAlternative() {
        guard place == .today, tutorial == nil, let base = QuickDrink(key: selection.drinkKey, catalog: catalog) else {
            alternative = nil
            return
        }
        let side = CupSide.shown(in: recordCup, primary: selection.primarySide, tracked: trackedSides)
        alternative = LighterAlternatives.find(for: base, side: side, catalog: catalog, accepting: { _ in true })
    }

    /// 누르면 패널이 그 음료로 바뀐다. 잔 수는 그대로 둔다.
    private func choose(_ quick: QuickDrink) {
        var next = quick.selection
        next.count = selection.count
        brand = quick.brand
        selection = next
    }

    private func lighterRow(_ item: LighterAlternative) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("더 가벼운 선택").kicker()
            Button {
                choose(item.quick)
            } label: {
                HStack(spacing: 12) {
                    LiquidBadge(color: item.quick.selection.drink.liquid)
                    VStack(alignment: .leading, spacing: 3) {
                        DrinkTitle(name: item.quick.name)
                            .font(AppFont.pretendard(16, .semibold, relativeTo: .callout))
                            .tracking(-0.3)
                        Text(verbatim: "\(item.quick.meta) · \(item.side.label) \(Amount.text(item.quick.selection.amount(item.side), unit: item.side.unit))")
                            .font(AppFont.pretendard(12, .regular, relativeTo: .caption))
                            .foregroundStyle(.secondary)
                    }
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    if let saved = item.saved {
                        HStack(alignment: .firstTextBaseline, spacing: 1) {
                            Text(verbatim: "−\(Amount.number(saved))")
                                .font(AppFont.pretendard(22, .bold, relativeTo: .title2))
                                .tracking(-0.6)
                            Text(verbatim: item.side.unit)
                                .font(AppFont.pretendard(13, .medium, relativeTo: .footnote))
                        }
                        .monospacedDigit()
                        .fixedSize()
                    }
                    Image(systemName: "chevron.right")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(.tertiary)
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 11)
                .background {
                    let shape = RoundedRectangle(cornerRadius: 16, style: .continuous)
                    shape.fill(.white.opacity(0.85)).overlay(shape.strokeBorder(.white))
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(PressScaleStyle())
            .accessibilityIdentifier("panel-lighter")
        }
        .padding(.top, 20)
    }

    // MARK: - 마시면 남는 양

    /// 음료의 대표 면(`ServingSelection.primarySide`)으로 보여 준다. 카페라떼는 카페인 컵, 딸기라떼는 당 컵.
    /// 카페인 컵에서 연 기록이면 늘 카페인 컵(`CupSide.shown`).
    private var impact: some View {
        let side = CupSide.shown(in: recordCup, primary: selection.primarySide, tracked: trackedSides)
        let other = side.other
        let limit = side.limit(limits)
        let amount = selection.amount(side)
        let beforeLeft = side.remaining(todayTotals)
        let afterUsed = side.used(todayTotals) + (amount ?? 0)
        let afterLeft = max(0, limit - afterUsed)
        let afterOver = max(0, afterUsed - limit)
        let otherAfter = max(0, other.limit(limits) - other.used(todayTotals) - (selection.amount(other) ?? 0))
        let note: String = {
            guard let amount else { return String(localized: "\(side.label) 미공개 메뉴라 컵은 그대로예요") }
            return afterOver > 0
                ? String(localized: "하루 기준을 \(Amount.number(afterOver)) \(side.unit) 넘겨요")
                : String(localized: "이 잔은 \(side.label) \(Amount.number(amount)) \(side.unit)")
        }()

        return HStack(spacing: 12) {
            ImpactCup(side: side, step: CupLevel.step(remaining: beforeLeft, limit: limit))
            VStack(spacing: 4) {
                Text("마시면 남는 \(side.label)").kicker()
                HStack(alignment: .firstTextBaseline, spacing: 0) {
                    Text(Amount.number(beforeLeft))
                    Text("→")
                        .font(AppFont.pretendard(22, .medium, relativeTo: .title2))
                        .foregroundStyle(.secondary)
                        .padding(.horizontal, 6)
                    Text(Amount.number(afterLeft))
                    Text(side.unit)
                        .font(AppFont.pretendard(15, .medium, relativeTo: .subheadline))
                        .padding(.leading, 2)
                }
                .font(AppFont.pretendard(36, .bold, relativeTo: .largeTitle))
                .tracking(-1.2)
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.6)
                .contentTransition(.numericText())
                .animation(.snappy, value: afterLeft)
                Text(note)
                if let range = selection.serving.caffeineRange, let bound = selection.serving.caffeineMg,
                   trackedSides.contains(.caffeine) {
                    Text("카페인은 구간(\(range.numbers) mg)으로 게시돼 \(Amount.number(bound)) mg으로 셌어요")
                }
                if trackedSides.contains(other) {
                    Text("\(other.label)은 \(Amount.number(otherAfter)) \(other.unit) 남아요")
                }
            }
            .font(AppFont.pretendard(12, .regular, relativeTo: .caption))
            .foregroundStyle(.secondary)
            .multilineTextAlignment(.center)
            .frame(maxWidth: .infinity)
            ImpactCup(side: side, step: CupLevel.step(remaining: afterLeft, limit: limit))
        }
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("serving-impact")
    }

    private func toggleFavorite() {
        do {
            try Favorites.toggle(selection, favorites: favorites, in: context)
        } catch {
            failureMessage = String(localized: "즐겨찾기를 저장하지 못했어요. 다시 시도해 주세요.")
        }
    }
}

/// 컵 한 장(패널 좌우). 오늘 화면과 같은 사진을 작게, 바닥 기준으로 자른다.
private struct ImpactCup: View {
    let side: CupSide
    let step: Int

    var body: some View {
        CupCrop(asset: CupLevel.cutoutName(setID: side.cupSetID, step: step))
            .padding(.vertical, 6)
            .frame(width: 74, height: 110)
            .background(Color.wall, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .accessibilityHidden(true)
    }
}

/// − 수량 + . 1잔에서 한 칸 더 내리면 반 잔(½)이고, 그 아래로는 내려가지 않는다.
/// 메뉴 패널과 하루 기록 편집이 같이 쓴다.
struct QuantityStepper: View {
    @Binding var count: CupCount

    var body: some View {
        HStack(spacing: 14) {
            stepButton(
                "minus", id: "quantity-minus",
                label: count.quantity == 1 ? String(localized: "반 잔으로") : String(localized: "한 잔 빼기"),
                enabled: count.canStepDown
            ) { count.stepDown() }
            Group {
                if count.isHalf {
                    Text(verbatim: "½").accessibilityLabel(Text("반 잔"))
                } else {
                    Text("\(count.quantity)").accessibilityLabel("\(count.quantity)잔")
                }
            }
            .font(AppFont.pretendard(17, .bold, relativeTo: .headline))
            .monospacedDigit()
            .frame(minWidth: 18)
            .accessibilityIdentifier("quantity-value")
            stepButton(
                "plus", id: "quantity-plus",
                label: count.isHalf ? String(localized: "한 잔으로") : String(localized: "한 잔 더"),
                enabled: count.canStepUp
            ) { count.stepUp() }
        }
        .sensoryFeedback(.selection, trigger: count.cups)
    }

    private func stepButton(
        _ symbol: String, id: String, label: String, enabled: Bool, action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 15, weight: .semibold))
                .frame(width: 34, height: 34)
                .background(Color(.tertiarySystemFill), in: Circle())
                .tapTarget()
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
        .accessibilityLabel(label)
        .accessibilityIdentifier(id)
    }
}
