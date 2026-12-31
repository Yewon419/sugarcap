import SwiftUI

/// 첫 기록 안내(대표님 2026-11-05, SPEC §4.1). 온보딩을 마친 첫 오늘 화면에서 한 번, 설정 사용설명서 「음료 기록법」에서 다시.
/// 컵 넘겨 보이기 → 컵 누르기 → 브랜드 → 맨 위 음료 → 추가 → 줄어든 컵 → 큰 숫자 → 편집 → 지우기 → 닫기 → 다시 찬 컵.
/// 연습 음료는 저장하지 않는다(통계·이용 기록·위젯에 안 들어간다). 브랜드도 연습용 하나뿐이라 실제 카페가 나오지 않는다.
enum DrinkTutorial {
    enum Step: Equatable {
        /// 당 → 카페인 → 당으로 저절로 넘겨 컵이 둘인 걸 보여 준다. 카페인을 끈 사용자는 건너뛴다.
        case slide
        case cup
        /// 기록 시트(브랜드) → 브랜드 메뉴(맨 위 음료) → 패널(추가). 어느 화면이 떠 있는지로 구멍 자리가 갈린다.
        case record
        /// 추가한 만큼 줄어든 컵을 잠깐 보여 준다.
        case drop
        case number
        /// 하루 기록 시트: 편집 → 지우기.
        case log
        case close
        /// 하루 기록을 닫으면 지운 연습 음료만큼 컵이 다시 차는 걸 보여 준다(대표님 2026-12-04). 저절로 다음으로 간다.
        case refill
        /// 첫날만: 하루 기록을 닫은 뒤 "오늘 마감" 버튼(시간과 상관없이 띄움)만 밝힌다. 누르면 로슈·카인 소개 → 안내 먹이기(저장 없음).
        case closeDay
    }

    /// 온보딩을 마치면 켠다. 안내를 끝까지 보면 끈다(중간에 앱을 닫으면 다음에 처음부터 다시).
    /// 설정 "앱 소개 다시 보기"는 온보딩만 다시 보여 주고 이 값을 건드리지 않는다.
    static let pendingKey = "drinkTutorialPending"

    static let brandID = "sugarcap-tutorial"

    /// 연습 음료를 넣기 전(`full`)·후(`drunk`) 남은 양. 컵이 줄고(`drop`) 다시 차는(`refill`) 연출이 이 사이를 오간다.
    struct Shift: Equatable {
        let side: CupSide
        let full: Double
        let drunk: Double
        let limit: Double
    }

    /// `from` 단계에서 `to` 단계로 갈 때 거치는 컵 사진 단계(`from` 제외, `to` 포함). 한 장씩 넘겨 쑥쑥 줄거나 차 보이게 한다.
    static func stepPath(from: Int, to: Int) -> [Int] {
        let path = CupLevel.steps.filter { from < to ? ($0 > from && $0 <= to) : ($0 < from && $0 >= to) }
        return from < to ? path : path.reversed()
    }

    /// 연습용 카탈로그: 브랜드 하나, 음료 하나(당 20 g, 카페인 0 mg).
    static var catalog: CatalogIndex {
        let brand = Brand(
            id: brandID, name: String(localized: "슈가캡 카페"), servingNote: String(localized: "연습용 메뉴"), hasSizeChoice: false
        )
        let serving = Serving(
            id: "\(brandID):strawberry-latte:iced:regular", sizeLabel: "기본", volumeMl: nil, sugarG: 20, caffeineMg: 0,
            caffeineVariants: [], caffeineRange: nil, estimated: nil, estimatedSides: nil
        )
        let drink = Drink(
            id: "\(brandID):strawberry-latte:iced", brandId: brandID, name: String(localized: "딸기 라떼"), nameEn: nil,
            category: String(localized: "라떼"), temperature: .iced, liquidColor: "#F2A9BB", servings: [serving],
            taxonomy: nil
        )
        return CatalogIndex(catalog: Catalog(schemaVersion: CatalogStore.supportedSchemaVersion, builtAt: "", brands: [brand], drinks: [drink]))
    }
}

extension EnvironmentValues {
    /// 진행 중인 첫 기록 안내 단계. 기록 시트·브랜드 메뉴·패널·하루 기록 시트가 제 화면 위에 덮개를 띄운다.
    @Entry var drinkTutorial: DrinkTutorial.Step?
}

/// 안내 한 단계의 덮개. `hole`(화면 좌표)만 밝게 두고 나머지는 어둡게 막는다. 구멍을 누르면 `onTap`.
/// 구멍 위가 아니라 덮개가 누르기를 받는다(아래 버튼에 맡기면 캐릭터·끌기가 먼저 가로챈다). `onTap`이 없으면 보여 주기만 한다.
/// 글은 기본으로 구멍 위·아래에 붙여 둔다. 그 자리에 숫자·글이 있으면 `textTop`(화면 좌표, 글 윗변)으로 빈 자리를 준다.
/// 글 뒤에 카드를 깔지 않는다. `meaning`은 지금 하는 일이 무슨 뜻인지 한 줄로, 할 일(`text`) 위에 작고 옅게 둔다
/// (대표님 2026-12-04 "뭘 하고 있는지 이 행위가 무슨 의미인지를 모르겟다").
struct CoachMark: View {
    let hole: CGRect
    var radius: CGFloat = 18
    let text: String
    var meaning: String? = nil
    var textTop: CGFloat? = nil
    let onTap: (() -> Void)?

    /// 구멍 가장자리와 글 사이.
    private static let gap: CGFloat = 28

    var body: some View {
        GeometryReader { proxy in
            let origin = proxy.frame(in: .global).origin
            let local = hole.offsetBy(dx: -origin.x, dy: -origin.y)
            // 구멍이 위쪽이면 글은 아래, 아래쪽이면 위.
            let textBelow = local.midY < proxy.size.height * 0.5
            ZStack(alignment: .topLeading) {
                CoachDim(holes: hole == .zero ? [] : [CoachDim.Hole(rect: local, radius: radius)], revealKey: text)
                Color.clear
                    .contentShape(Rectangle())
                    .onTapGesture {}
                    .accessibilityHidden(true)
                if hole != .zero {
                    if let onTap {
                        CoachTapRing(rect: local, radius: radius, key: text)
                        Button(action: onTap) {
                            RoundedRectangle(cornerRadius: radius, style: .continuous)
                                .fill(Color.white.opacity(0.001))
                        }
                        .buttonStyle(.plain)
                        .frame(width: local.width, height: local.height)
                        .position(x: local.midX, y: local.midY)
                        .accessibilityLabel(text)
                        .accessibilityIdentifier("coach-target")
                    }
                    let label = VStack(spacing: 6) {
                        if let meaning {
                            Text(meaning)
                                .font(AppFont.pretendard(15, .medium, relativeTo: .subheadline))
                                .foregroundStyle(.white.opacity(0.72))
                                .accessibilityIdentifier("coach-meaning")
                        }
                        Text(text)
                            .font(AppFont.pretendard(18, .semibold, relativeTo: .headline))
                            .foregroundStyle(.white)
                            .accessibilityIdentifier("coach-text")
                    }
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(width: max(proxy.size.width - 48, 0))
                    .allowsHitTesting(false)
                    .modifier(CoachReveal(key: text))
                    if let textTop {
                        label
                            .padding(.top, max(textTop - origin.y, 0))
                            .frame(width: proxy.size.width, alignment: .top)
                    } else if textBelow {
                        label
                            .padding(.top, local.maxY + Self.gap)
                            .frame(width: proxy.size.width, height: proxy.size.height, alignment: .top)
                    } else {
                        label
                            .padding(.bottom, max(proxy.size.height - local.minY + Self.gap, 0))
                            .frame(width: proxy.size.width, height: proxy.size.height, alignment: .bottom)
                    }
                }
            }
            .frame(width: proxy.size.width, height: proxy.size.height)
        }
        .ignoresSafeArea()
        .transition(.opacity)
    }
}

/// 누를 자리 가장자리에서 또렷한 선 하나가 퍼지며 사라진다(2초마다, 대표님 2026-12-04). 번짐·글로우 없이 선만.
/// 단계(`key`)가 바뀌면 덮개가 내려앉은 뒤(`CoachReveal`) 다시 시작한다. 동작 줄이기면 그리지 않는다.
struct CoachTapRing: View {
    let rect: CGRect
    let radius: CGFloat
    let key: String
    @State private var progress: CGFloat = 0
    @State private var isPulsing = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    /// 덮개 구멍이 번지며 밝은 폭만큼 밖에서 출발한다.
    private static let start: CGFloat = 6
    private static let spread: CGFloat = 16

    var body: some View {
        let grow: CGFloat = Self.start + Self.spread * progress
        RoundedRectangle(cornerRadius: radius + grow, style: .continuous)
            .stroke(Color.white, lineWidth: 1.5)
            .frame(width: rect.width + grow * 2, height: rect.height + grow * 2)
            .position(x: rect.midX, y: rect.midY)
            .opacity(isPulsing ? Double(1 - progress) : 0)
            .allowsHitTesting(false)
            .accessibilityHidden(true)
            .task(id: key) {
                var reset = Transaction()
                reset.disablesAnimations = true
                withTransaction(reset) { isPulsing = false }
                guard !reduceMotion else { return }
                try? await Task.sleep(for: .seconds(1.0))
                while !Task.isCancelled {
                    withTransaction(reset) {
                        progress = 0
                        isPulsing = true
                    }
                    // 0으로 되돌린 값이 한 번 그려진 뒤에 퍼진다.
                    try? await Task.sleep(for: .milliseconds(40))
                    guard !Task.isCancelled else { return }
                    withAnimation(.easeOut(duration: 0.9)) { progress = 1 }
                    try? await Task.sleep(for: .seconds(2))
                }
            }
    }
}

/// 컵이 줄 때 큰 숫자 옆에서 빠진 양("−20 g")이 떠올랐다 사라진다. `anchor`는 글 가운데(이 뷰가 놓인 칸 좌표).
struct CoachDeltaFloat: View {
    let text: String
    let color: Color
    let anchor: CGPoint
    @State private var isRisen = false
    @State private var isFaded = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        Text(verbatim: text)
            .font(AppFont.pretendard(24, .bold, relativeTo: .title2))
            .monospacedDigit()
            .foregroundStyle(color)
            .fixedSize()
            .position(anchor)
            .offset(y: isRisen && !reduceMotion ? -36 : 0)
            .opacity(isFaded ? 0 : 1)
            .allowsHitTesting(false)
            .accessibilityHidden(true)
            .onAppear {
                withAnimation(.easeOut(duration: 1.4)) { isRisen = true }
                withAnimation(.easeIn(duration: 0.6).delay(0.9)) { isFaded = true }
            }
    }
}
