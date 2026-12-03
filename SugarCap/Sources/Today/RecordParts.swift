import OSLog
import SwiftData
import SwiftUI

// 기록 시트·브랜드 메뉴·하루 기록 시트가 같이 쓰는 조각(2026-09-26 HTML 프로토타입 확정 모양).
// 글자 위계: 이름 16 semibold → 12 보조 메타 / 오른쪽에 당 22 bold 숫자 + 카페인 12. 액센트는 주 동작 하나.

extension EnvironmentValues {
    /// 기록을 연 컵. 기록 시트·브랜드 메뉴·메뉴 패널이 어느 면을 크게 보일지 고른다(`CupSide.shown`).
    @Entry var recordCup: CupSide?
    /// 설정 "기록할 것"에서 켠 면(`AppSettings.trackedSides`). 루트가 넣는다.
    @Entry var trackedSides: [CupSide] = CupSide.allCases
    /// 지금 읽은 카탈로그의 나라(SPEC §9.9). 루트가 넣는다. 기준 칩의 근거 기관이 따라 바뀐다.
    @Entry var menuCountry: MenuCountry = .kr
}

extension CupSide {
    /// 기록 화면에서 크게 보일 면. 한 면만 켰으면 늘 그 면.
    /// 연 컵의 면(카페인 컵은 대표님 2026-10-06 빌드 105, 당 컵은 빌드 272 "당음료 위주로").
    /// 컵 밖(하루 기록·지난날 추가)에서는 음료의 대표 면.
    static func shown(in cup: CupSide?, primary: CupSide, tracked: [CupSide]) -> CupSide {
        if tracked.count == 1, let only = tracked.first { return only }
        return cup ?? primary
    }

    /// 연 컵 쪽 대표 면 음료를 앞으로, 나머지는 원래 순서대로 뒤로(빌드 272 대표님). 컵 밖이거나 한 면만 켰으면 그대로.
    static func leading(_ drinks: [Drink], in cup: CupSide?, tracked: [CupSide]) -> [Drink] {
        guard let cup, tracked.count > 1 else { return drinks }
        let isCup = { (drink: Drink) in Self.primary(of: drink) == cup }
        return drinks.filter(isCup) + drinks.filter { !isCup($0) }
    }

    /// 목록 줄 수치와 같은 첫 잔으로 고른 음료의 대표 면.
    static func primary(of drink: Drink) -> CupSide {
        let serving = drink.servings.first
        let caffeine = serving.flatMap { $0.caffeineVariants.first?.caffeineMg ?? $0.caffeineMg }
        return primary(name: drink.name, sugarG: serving?.sugarG, caffeineMg: caffeine)
    }
}

/// 음료 한 줄. 왼쪽 장식(별표·지우기) → 이름·메타 → 수치 → 오른쪽 장식(+).
struct DrinkLine<Leading: View, Trailing: View>: View {
    let title: String
    let meta: String
    /// 오른쪽 수치. 즐겨찾기 줄처럼 수치를 메타에 넣는 곳은 nil.
    let figure: DrinkFigure?
    /// 왼쪽 동그란 액체 썸네일(SPEC §9.7). 직접 입력 기록처럼 카탈로그 음료가 아니면 기본색.
    var liquid: Color?
    @ViewBuilder var leading: Leading
    @ViewBuilder var trailing: Trailing

    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        HStack(spacing: 12) {
            leading
            if let liquid {
                LiquidBadge(color: liquid, size: typeSize.isAccessibilitySize ? 56 : 44)
            }
            // 큰 글자에서는 수치를 이름 옆에 두면 둘 다 부서진다. 이름 아래로 내린다.
            let layout = typeSize.isAccessibilitySize
                ? AnyLayout(VStackLayout(alignment: .leading, spacing: 6))
                : AnyLayout(HStackLayout(alignment: .center, spacing: 12))
            layout {
                VStack(alignment: .leading, spacing: 3) {
                    Text(title)
                        .font(AppFont.pretendard(16, .semibold, relativeTo: .callout))
                        .lineLimit(typeSize.isAccessibilitySize ? 3 : 1)
                    Text(meta)
                        .font(AppFont.pretendard(12, .regular, relativeTo: .caption))
                        .foregroundStyle(.secondary)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                if let figure {
                    figure.aligned(typeSize.isAccessibilitySize ? .leading : .trailing)
                }
            }
            trailing
        }
        .padding(.horizontal, 24)
        .padding(.vertical, 12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .contentShape(Rectangle())
        .overlay(alignment: .bottom) { Divider().padding(.leading, 24) }
    }
}

extension DrinkLine where Leading == EmptyView, Trailing == EmptyView {
    init(title: String, meta: String, figure: DrinkFigure?, liquid: Color? = nil) {
        self.init(title: title, meta: meta, figure: figure, liquid: liquid, leading: { EmptyView() }, trailing: { EmptyView() })
    }
}

/// 음료의 대표 면(`CupSide.primary`)은 크게, 다른 면은 작게. 카페라떼는 카페인이, 딸기라떼는 당이 크다.
/// 카페인 컵에서 연 기록이거나 한 면만 켰으면 그 면이 크다(`CupSide.shown`). nil은 "미공개"(0으로 적지 않는다, SPEC §9.2).
struct DrinkFigure: View {
    let name: String
    let sugarG: Double?
    let caffeineMg: Double?
    /// 카탈로그가 카페인을 구간으로 준 메뉴(대만). 값 대신 구간을 적는다. 기록(`Entry`)에는 없다.
    var caffeineRange: CaffeineRange? = nil
    /// 추정치. 추정한 면의 숫자 앞에 "추정"을 붙인다.
    var estimated = false
    /// 한 면만 추정(게시 브랜드의 빈 칸, `Serving.estimatedOnly`). nil이면 `estimated`가 두 면 다다.
    var estimatedOnly: CupSide? = nil
    var alignment: HorizontalAlignment = .trailing

    @Environment(\.recordCup) private var recordCup
    @Environment(\.trackedSides) private var trackedSides

    func aligned(_ value: HorizontalAlignment) -> DrinkFigure {
        DrinkFigure(
            name: name, sugarG: sugarG, caffeineMg: caffeineMg, caffeineRange: caffeineRange, estimated: estimated,
            estimatedOnly: estimatedOnly, alignment: value
        )
    }

    private func isEstimated(_ side: CupSide) -> Bool {
        estimated && (estimatedOnly ?? side) == side
    }

    private func amount(_ side: CupSide) -> Double? {
        switch side {
        case .sugar: return sugarG
        case .caffeine: return caffeineMg
        }
    }

    private func number(_ side: CupSide, _ value: Double) -> String {
        if side == .caffeine, let caffeineRange { return caffeineRange.numbers }
        return Amount.number(value)
    }

    private func smallText(_ side: CupSide) -> String {
        guard let value = amount(side) else { return Amount.text(nil, unit: side.unit) }
        return "\(number(side, value)) \(side.unit)"
    }

    var body: some View {
        let primary = CupSide.shown(
            in: recordCup, primary: CupSide.primary(name: name, sugarG: sugarG, caffeineMg: caffeineMg), tracked: trackedSides
        )
        VStack(alignment: alignment, spacing: 2) {
            if let value = amount(primary) {
                HStack(alignment: .firstTextBaseline, spacing: 1) {
                    if isEstimated(primary) {
                        Text("추정")
                            .font(AppFont.pretendard(12, .medium, relativeTo: .caption))
                            .foregroundStyle(.secondary)
                            .padding(.trailing, 3)
                    }
                    Text(number(primary, value))
                        .font(AppFont.pretendard(22, .bold, relativeTo: .title2))
                        .tracking(-0.6)
                    Text(primary.unit)
                        .font(AppFont.pretendard(13, .medium, relativeTo: .footnote))
                }
                .monospacedDigit()
            } else {
                Text("미공개")
                    .font(AppFont.pretendard(13, .regular, relativeTo: .footnote))
                    .foregroundStyle(.secondary)
            }
            // 끈 면(설정 "기록할 것")은 작은 줄도 숨긴다.
            // 작은 면만 추정인 잔(게시 브랜드의 빈 칸)은 그 줄에 "추정"을 적는다. 통째 추정은 큰 숫자 앞 하나로 충분하다.
            if trackedSides.contains(primary.other) {
                Group {
                    if estimatedOnly == primary.other && amount(primary.other) != nil {
                        Text("\(primary.other.label) 추정 \(smallText(primary.other))")
                    } else {
                        Text("\(primary.other.label) \(smallText(primary.other))")
                    }
                }
                    .font(AppFont.pretendard(12, .regular, relativeTo: .caption))
                    .monospacedDigit()
                    .foregroundStyle(.secondary)
            }
        }
        .fixedSize()
    }
}

/// 즐겨찾기 별표. 켜지면 액센트.
struct StarButton: View {
    let isOn: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: isOn ? "star.fill" : "star")
                .font(.system(size: 17, weight: .medium))
                .foregroundStyle(isOn ? AnyShapeStyle(.tint) : AnyShapeStyle(Color.secondary.opacity(0.6)))
                .tapTarget()
        }
        .buttonStyle(.plain)
        .accessibilityLabel(isOn ? String(localized: "즐겨찾기 해제") : String(localized: "즐겨찾기"))
        .accessibilityAddTraits(isOn ? .isSelected : [])
        .sensoryFeedback(.selection, trigger: isOn)
    }
}

/// 시트 머리글: 왼쪽 소제목, 오른쪽 글자 버튼들(편집·닫기).
struct SheetHeader<Actions: View>: View {
    let title: String
    @ViewBuilder var actions: Actions
    /// 있으면 제목이 버튼이 된다(꺾쇠가 붙는다).
    var onTitle: (() -> Void)?

    var body: some View {
        HStack {
            if let onTitle {
                Button(action: onTitle) {
                    HStack(spacing: 4) {
                        Text(title).kicker()
                        Image(systemName: "chevron.right")
                            .font(.system(size: 9, weight: .bold))
                            .foregroundStyle(.secondary)
                    }
                }
                .buttonStyle(.plain)
                .tapTarget()
                .padding(.leading, 4)
            } else {
                Text(title)
                    .kicker()
                    .padding(.leading, 4)
            }
            Spacer()
            // 제목(kicker)과 같은 글자. 15pt Regular였을 때 "닫기"만 다른 글꼴처럼 보였다(빌드 272 대표님).
            HStack(spacing: 14) { actions }
                .font(AppFont.pretendard(11, .semibold, relativeTo: .caption2))
                .tracking(1.3)
        }
        .padding(.horizontal, 20)
        .padding(.top, 22)
        .padding(.bottom, 4)
    }
}

/// 소제목 줄(섹션 사이 간격 포함).
struct SectionKicker: View {
    let title: String
    var topPadding: CGFloat = 30

    var body: some View {
        Text(title)
            .kicker()
            .padding(.horizontal, 24)
            .padding(.top, topPadding)
            .padding(.bottom, 10)
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// 안내 캡션(빈 상태·주의). 13pt 보조색.
struct CaptionNote: View {
    let text: String

    var body: some View {
        Text(text)
            .font(AppFont.pretendard(13, .regular, relativeTo: .footnote))
            .lineSpacing(3)
            .foregroundStyle(.secondary)
            .padding(.horizontal, 24)
            .padding(.vertical, 8)
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// 즐겨찾기 저장. 실패하면 되돌리고 알린다(조용히 삼키지 않는다).
enum Favorites {
    private static let logger = Logger(subsystem: "com.sugarcap.app", category: "favorites")

    static func toggle(_ selection: ServingSelection, favorites: [FavoriteDrink], in context: ModelContext) throws {
        let key = selection.drinkKey
        if let existing = favorites.first(where: { $0.key == key }) {
            context.delete(existing)
        } else {
            context.insert(FavoriteDrink(servingID: selection.serving.id, variantLabel: selection.variant?.label, addedAt: AppClock.now))
        }
        do {
            try context.save()
        } catch {
            logger.error("즐겨찾기 저장 실패(\(key, privacy: .public)): \(String(describing: error), privacy: .public)")
            context.rollback()
            throw error
        }
    }

    static func toggleBrand(_ brandID: String, favorites: [FavoriteBrand], in context: ModelContext) throws {
        if let existing = favorites.first(where: { $0.brandID == brandID }) {
            context.delete(existing)
        } else {
            context.insert(FavoriteBrand(brandID: brandID, addedAt: AppClock.now))
        }
        do {
            try context.save()
        } catch {
            logger.error("브랜드 즐겨찾기 저장 실패(\(brandID, privacy: .public)): \(String(describing: error), privacy: .public)")
            context.rollback()
            throw error
        }
    }

    /// 별표한 브랜드를 별표한 순서로 앞에, 나머지는 들어온 순서 그대로 뒤에.
    static func starredFirst<T>(_ items: [T], brandID: (T) -> String, favorites: [FavoriteBrand]) -> [T] {
        let rank = Dictionary(
            favorites.sorted { $0.addedAt < $1.addedAt }.enumerated().map { ($1.brandID, $0) },
            uniquingKeysWith: { first, _ in first }
        )
        return items.enumerated()
            .sorted { lhs, rhs in
                let l = rank[brandID(lhs.element)] ?? Int.max
                let r = rank[brandID(rhs.element)] ?? Int.max
                return l != r ? l < r : lhs.offset < rhs.offset
            }
            .map(\.element)
    }
}
