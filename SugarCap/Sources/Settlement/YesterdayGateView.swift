import OSLog
import SwiftUI

/// 어젯밤 마감을 못 한 날, 앱을 열면 가장 먼저 뜨는 전체 화면(2026-09-27 대표님: "아예 전체 화면에 띄우고 그거부터 처리하게").
/// 닫기 버튼은 없다. 먹여야("먹이러 가기"·"안 마셨어요") 오늘 화면으로 간다.
/// "마셨어요"는 어제 몫으로 음료를 기록하는 시트를 열고, 기록하면 그 양을 뺀 먹이기로 넘어간다(대표님 2026-11-29).
/// 먹이기는 이 화면 안에서 먹이기 화면으로 바뀐다. 먹이기를 도중에 닫으면 다시 이 화면이 뜬다.
struct YesterdayGate: Identifiable, Equatable {
    enum Kind: Equatable {
        /// 어제 앱은 열었지만 마감하지 않았다.
        case feed
        /// 어제 앱을 열지 않았다.
        case askNoDrink
    }

    let kind: Kind
    let day: DayKey
    let sugarLeftG: Double
    let caffeineLeftMg: Double
    let limits: DailyLimits
    var sugarOverG: Double = 0
    var caffeineOverMg: Double = 0

    var id: String { "\(day.rawValue)-\(kind == .feed ? "feed" : "ask")" }
}

struct YesterdayGateView: View {
    let gate: YesterdayGate
    let opening: FeedingOpening
    let catalog: CatalogIndex
    let onFeed: (FeedingRequest) throws -> [FeedResult]
    let onAddDrink: (Entry, FeedingRequest) throws -> FeedingRequest
    let weekSlots: (FeedingRequest) throws -> [GiftMath.WeekSlot]

    @State private var feeding: FeedingRequest?
    @State private var isRecordPresented = false
    /// 기록 시트가 다 닫힌 뒤에 먹이기로 넘긴다. 닫히는 중에 이 화면을 바꾸면 시트가 엉킨다.
    @State private var pendingFeeding: FeedingRequest?
    @State private var errorText: String?
    @State private var isSkipped = false
    @Environment(\.trackedSides) private var sides

    private static let logger = Logger(subsystem: "com.sugarcap.app", category: "feeding")

    var body: some View {
        if let feeding {
            FeedingView(
                request: feeding, opening: isSkipped ? .skipped : opening, catalog: catalog,
                onFeed: { try onFeed(feeding) },
                onAddDrink: { entry in try onAddDrink(entry, feeding) },
                weekSlots: { try weekSlots(feeding) }
            )
        } else {
            gateScreen
        }
    }

    private var dateText: String {
        let components = DateComponents(year: gate.day.year, month: gate.day.month, day: gate.day.day, hour: 12)
        let date = Calendar.current.date(from: components) ?? AppClock.now
        return date.formatted(.dateTime.month().day().weekday(.wide))
    }

    private var gateScreen: some View {
        ZStack(alignment: .topLeading) {
            CupView(
                step: CupLevel.step(remaining: left(firstSide), limit: firstSide.limit(gate.limits)),
                setID: firstSide.cupSetID
            )
            .ignoresSafeArea()
            // 글자 자리는 벽 색으로 받쳐 읽히게 한다(번짐 없이 위에서 아래로 한 번).
            LinearGradient(
                stops: [.init(color: CupView.wallColor, location: 0), .init(color: CupView.wallColor.opacity(0.9), location: 0.34), .init(color: CupView.wallColor.opacity(0), location: 0.52)],
                startPoint: .top, endPoint: .bottom
            )
            .ignoresSafeArea()
            .allowsHitTesting(false)

            VStack(alignment: .leading, spacing: 0) {
                Text("어제 · \(dateText)")
                    .dateLabel()
                    .padding(.top, 8)
                // 머리말·제목을 맞바꿨다(빌드 264 대표님 "남은 음료를 아직 못 먹였어요 -> 어젯밤 마감").
                Text(gate.kind == .feed ? String(localized: "남은 음료를 아직 못 먹였어요") : String(localized: "어제는 기록이 없어요"))
                    .kicker()
                    .padding(.top, 28)
                Text(gate.kind == .feed ? String(localized: "어젯밤 마감") : String(localized: "어제 음료를\n안 마셨나요?"))
                    .font(AppFont.pretendard(34, .bold, relativeTo: .largeTitle))
                    .tracking(AppFont.displayTracking(for: 34))
                    .lineSpacing(2)
                    .padding(.top, 12)
                    .accessibilityAddTraits(.isHeader)
                Text(
                    gate.kind == .feed
                        ? waitingLine
                        : String(localized: "안 마셨다면 하루 기준만큼 가득 먹일 수 있어요.")
                )
                .font(AppFont.pretendard(13, .regular, relativeTo: .footnote))
                .foregroundStyle(.secondary)
                .lineSpacing(3)
                .padding(.top, 10)
                if gate.kind == .feed {
                    HStack(spacing: 24) {
                        ForEach(sides) { side in amount(left(side), side: side) }
                    }
                    .padding(.top, 18)
                }
            }
            .padding(.horizontal, 24)
        }
        // 먹이기 화면과 같은 자리의 건너뛰기(빌드 264 대표님). 먹이는 모션 없이 저장하고 요약으로 간다.
        // 첫 먹이기(소개부터 여는 때)에는 없다(대표님 2026-11-06).
        .overlay(alignment: .topTrailing) {
            if gate.kind == .feed, opening != .companionIntro || FirstRunSkip.isAllowed {
                Button {
                    isSkipped = true
                    start(sugarLeft: gate.sugarLeftG, caffeineLeft: gate.caffeineLeftMg, sugarOver: gate.sugarOverG, caffeineOver: gate.caffeineOverMg)
                } label: {
                    Text("건너뛰기")
                        .font(AppFont.pretendard(15, .regular, relativeTo: .subheadline))
                        .foregroundStyle(Color.ink.opacity(0.72))
                        .tapTarget()
                }
                .padding(.trailing, 16)
                .accessibilityIdentifier("gate-skip")
            }
        }
        .overlay(alignment: .bottom) {
            // 캐릭터·"기다렸어요" 말풍선은 뺐다(빌드 264 대표님).
            VStack(spacing: 8) {
                if let errorText {
                    Text(errorText)
                        .font(AppFont.pretendard(13, .regular, relativeTo: .footnote))
                        .foregroundStyle(.red)
                }
                actions
            }
                .padding(.horizontal, 24)
            .padding(.bottom, 8)
        }
        .sheet(isPresented: $isRecordPresented, onDismiss: startPendingFeeding) {
            FeedingRecordSheet(catalog: catalog, request: drankRequest, place: .feeding, onRecord: recordDrank)
                .environment(\.recordCup, firstSide)
                .preferredColorScheme(.light)
        }
    }

    /// "마셨어요"로 여는 기록 시트의 바탕. 어제 기록이 없으니 가득 찬 컵에서 시작한다.
    private var drankRequest: FeedingRequest {
        FeedingRequest(
            kind: .pastDay(gate.day), sugarLeftG: gate.limits.sugarG, caffeineLeftMg: gate.limits.caffeineMg,
            limits: gate.limits, sugarOverG: 0, caffeineOverMg: 0
        )
    }

    private func recordDrank(_ entry: Entry) {
        do {
            pendingFeeding = try onAddDrink(entry, drankRequest)
            errorText = nil
        } catch {
            Self.logger.error("어제 음료 추가 실패(\(gate.day.rawValue, privacy: .public)): \(String(describing: error), privacy: .public)")
            errorText = String(localized: "음료를 저장하지 못했어요. 다시 시도해 주세요.")
        }
    }

    private func startPendingFeeding() {
        guard let request = pendingFeeding else { return }
        pendingFeeding = nil
        var transaction = Transaction()
        transaction.disablesAnimations = true
        withTransaction(transaction) { feeding = request }
    }

    /// 설정 "기록할 것"에서 켠 면만 보인다. 배경 컵도 그 면.
    private var firstSide: CupSide { sides.first ?? .sugar }

    /// 빌드 264 대표님: 캐릭터를 빼며 "기다리고 있어요" 대신.
    private var waitingLine: String {
        String(localized: "어제 남긴 만큼 먹이고 오늘을 시작해요.")
    }

    private func left(_ side: CupSide) -> Double {
        switch side {
        case .sugar: return gate.sugarLeftG
        case .caffeine: return gate.caffeineLeftMg
        }
    }

    private func amount(_ value: Double, side: CupSide) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(alignment: .firstTextBaseline, spacing: 2) {
                Text(Amount.number(value))
                    .font(AppFont.pretendard(28, .bold, relativeTo: .title))
                    .tracking(-1)
                    .monospacedDigit()
                Text(side.unit)
                    .font(AppFont.pretendard(13, .medium, relativeTo: .footnote))
            }
            Text("남은 \(side.label)")
                .font(AppFont.pretendard(12, .regular, relativeTo: .caption))
                .foregroundStyle(.secondary)
        }
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder
    private var actions: some View {
        switch gate.kind {
        case .feed:
            Button {
                start(sugarLeft: gate.sugarLeftG, caffeineLeft: gate.caffeineLeftMg, sugarOver: gate.sugarOverG, caffeineOver: gate.caffeineOverMg)
            } label: {
                Text("먹이러 가기")
                    .ctaLabel()
                    .foregroundStyle(.white)
                    .background(Color.accentColor, in: Capsule())
            }
            .buttonStyle(PressScaleStyle())
            .accessibilityIdentifier("gate-feed")
        case .askNoDrink:
            VStack(spacing: 6) {
                Button {
                    start(sugarLeft: gate.limits.sugarG, caffeineLeft: gate.limits.caffeineMg, sugarOver: 0, caffeineOver: 0)
                } label: {
                    Text("안 마셨어요")
                        .ctaLabel()
                        .foregroundStyle(.white)
                        .background(Color.accentColor, in: Capsule())
                }
                .buttonStyle(PressScaleStyle())
                .accessibilityIdentifier("gate-no-drink")
                Button("마셨어요") { isRecordPresented = true }
                    .font(AppFont.pretendard(15, .semibold, relativeTo: .subheadline))
                    .tapTarget()
                    .accessibilityIdentifier("gate-drank")
            }
        }
    }

    private func start(sugarLeft: Double, caffeineLeft: Double, sugarOver: Double, caffeineOver: Double) {
        let request = FeedingRequest(
            kind: .pastDay(gate.day), sugarLeftG: sugarLeft, caffeineLeftMg: caffeineLeft, limits: gate.limits,
            sugarOverG: sugarOver, caffeineOverMg: caffeineOver
        )
        var transaction = Transaction()
        transaction.disablesAnimations = true
        withTransaction(transaction) { feeding = request }
    }
}
