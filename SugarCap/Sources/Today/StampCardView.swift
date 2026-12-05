import SwiftUI

/// 2주 스탬프판(대표님 2026-11-05 확정 시안 `design/proto/stamp-card.html`). 카페 쿠폰처럼 14칸, 찍히기 전에는 칸 번호만 보인다.
/// 열릴 때 아직 연출을 안 본 칸(`seen` 다음부터)을 하나씩 찍는다. 14칸은 잔 세트 룰렛(다 가졌으면 병뚜껑 3개).
/// 바깥이나 X를 누르면 닫힌다. 에어브러시 없이 단색 면·선만.
struct StampCardView: View {
    /// `GiftKind.stamp` 행. 칸 번호 = `level`.
    let stamps: [GiftEvent]
    /// 찍는 연출까지 본 칸 수(`StampProgress.seenKey`).
    let seen: Int
    /// 룰렛에 돌릴 잔(기록하는 면의 상품). 멈추는 잔은 14칸 행에 이미 정해져 있다.
    let reel: [TradeItem]
    /// 얼리버드 대상(`EarlyBird.known() == true`). 7칸을 찍기 전에도 유리 방울을 옅게 보여 준다.
    let isEarlyBird: Bool
    /// 얼리버드 무대를 본 적 있는지(`EarlyBird.seenKey`). 7칸을 지나 소급해 받았으면 판을 열 때 한 번 보여 준다.
    let earlyBirdSeen: Bool
    let onSeen: (Int) -> Void
    let onEarlyBirdSeen: () -> Void
    let onClose: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var shown = 0
    @State private var pressing: Int?
    /// 찍는 칸의 단계. 0 = 도장이 위에 떠 있음, 1 = 눌림, 2 = 상품이 튀어나옴.
    @State private var phase = 0
    @State private var finale: Finale?
    /// 룰렛 판이 뜬 시각("돌리기" 두근거림 기준)과 "돌리기"를 누른 시각.
    @State private var armedAt: Date?
    @State private var rollStart: Date?
    /// 칸이 넘어간 횟수와 마지막으로 넘어간 시각(걸쇠 튕김·틱 햅틱).
    @State private var ticks = 0
    @State private var lastTick: Date?
    /// 당첨 칸에 앉을 때 창에서 터지는 폭죽.
    @State private var landBurst = 0
    /// 이름·받기가 다 떠오른 뒤 매 프레임 그리기를 멈춘다.
    @State private var isRevealDone = false
    @State private var isSettled = false
    @State private var notchY: CGFloat = 76
    /// 얼리버드 무대 단계. 0 = 없음, 1 = 판이 흐려짐, 2 = 방울이 튀어나옴, 3 = 빛줄기가 지나감, 4 = 이름과 받기,
    /// 5 = 방울이 7칸으로 돌아감.
    @State private var earlyStage = 0
    /// 7칸 화면 좌표. 무대의 방울이 이 칸에서 나오고 이 칸으로 돌아간다.
    @State private var earlyCellFrame: CGRect = .zero
    /// 무대 동안 판을 숨긴다(방울·이름이 판에 겹치지 않게).
    @State private var isCardHidden = false
    /// 무대 위 큰 폭죽(방울 착지·이름표 등장). 판 위 `bigBurst`는 무대에 가려서 따로 둔다.
    @State private var dropBurst = 0
    @State private var titleBurst = 0
    /// 빛줄기 위치(0 = 방울 왼쪽 밖, 1 = 오른쪽 밖).
    @State private var streak: CGFloat = 0
    /// 이 판에서 무대를 받았다(스크린샷처럼 바깥 기록이 안 바뀌어도 다시 틀지 않는다).
    @State private var earlyBirdDone = false
    /// 무대를 받은 뒤 남은 칸을 이어 찍으려고 `play`를 다시 돌린다.
    @State private var playRun = 0
    /// 찍는 연출·룰렛·얼리버드 무대가 도는 중. 끝날 때까지 X·바깥 탭으로 닫지 못한다.
    @State private var isPlaying = false
    /// 작은 폭죽이 터지는 칸과 다시 터뜨리는 열쇠.
    @State private var burstCell: Int?
    @State private var burstID = 0
    /// 잔·병뚜껑을 받을 때 판 전체에 터지는 큰 폭죽(0 = 아직 없음).
    @State private var bigBurst = 0
    /// 앞에서부터 판 번호(대표님 2026-11-27 확정 시안 `design/proto/stamp-boards.html`). 첫 값이 앞 판, 나머지는 다 찬 판.
    /// 비어 있으면 열 때 판(`startBoard`)부터 1판까지.
    @State private var order: [Int] = []
    /// 뒤 판 가장자리를 끌어낸 거리.
    @State private var pull: CGFloat = 0
    /// 앞으로 올라서는 중인 판(맨 위에 그린다).
    @State private var raised: Int?
    /// 판 바뀜: 들렸다 뒤로 내려앉는 판, 위에서 내려오는 새 판과 그 단계.
    @State private var lifted: Int?
    @State private var entering: Int?
    @State private var enterShown = false
    @State private var enterLanded = false
    @State private var cardHeight: CGFloat = 290

    private enum Finale: Equatable {
        /// 받은 잔 세트 id.
        case cup(String)
        case caps
    }

    /// 룰렛 창 안쪽 크기. 바깥은 먹색 선 2pt를 더해 152×192(대표님 2026-11-21 "선만 버전을 연한 틀 크기까지").
    private static let windowSize = CGSize(width: 148, height: 188)
    private static let reelDrop: CGFloat = 116

    private var stamped: Int {
        StampMath.stamped(cellNumbers: stamps.compactMap(\.level))
    }

    /// 열 때 앞에 둘 판. 판이 다 찼으면 다음 칸을 찍기 전까지 그 판을 보여 준다.
    private var startBoard: Int {
        StampMath.board(of: max(min(seen, stamped), 1))
    }

    private var deck: [Int] {
        order.isEmpty ? Array((1 ... startBoard).reversed()) : order
    }

    /// 앞 판 번호.
    private var board: Int { deck[0] }

    /// 판의 첫 칸 앞 번호(1판 0, 2판 14).
    private static func base(_ board: Int) -> Int { (board - 1) * StampMath.cells }

    var body: some View {
        ZStack {
            Color.black.opacity(0.5)
                .ignoresSafeArea()
                .contentShape(Rectangle())
                .onTapGesture { if !blocksClose { onClose() } }
                .accessibilityHidden(true)
            deckView
                .padding(.horizontal, 24)
                .opacity(isCardHidden ? 0 : 1)
            earlyBirdStage
        }
        .task(id: playRun) { await play() }
        .task(id: rollStart) { await runRoll() }
        .sensoryFeedback(.selection, trigger: ticks)
        .sensoryFeedback(.impact(weight: .medium), trigger: shown) { old, new in new > old && old >= seen }
        .sensoryFeedback(.success, trigger: isSettled) { _, new in new }
    }

    // MARK: - 판 묶음

    /// 다 찬 판은 앞 판 아래로 10pt씩 엇갈려 가장자리만 보인다(최대 2장). 가장자리를 끌거나 누르면 뒤 판이 앞으로 오고
    /// 앞에 있던 판은 맨 뒤로 간다(대표님 2026-11-27 "카드 모으는 것마냥").
    private var deckView: some View {
        let cards = Array(deck.enumerated())
        return ZStack(alignment: .top) {
            ForEach(cards, id: \.element) { depth, number in
                let pose = cardPose(number, depth: depth)
                card(number, depth: depth)
                    .scaleEffect(pose.scale, anchor: .bottom)
                    .rotationEffect(.degrees(pose.angle), anchor: .bottom)
                    .offset(y: pose.y)
                    .opacity(pose.opacity)
                    .zIndex(raised == number ? 1000 : Double(100 - depth))
                    .allowsHitTesting(depth == 0)
                    .accessibilityHidden(depth != 0)
                    .transition(.identity)
            }
        }
        .overlay(alignment: .top) {
            if deck.count > 1, !isPlaying, finale == nil, earlyStage == 0, entering == nil {
                Color.clear
                    .frame(height: 44)
                    .contentShape(Rectangle())
                    .offset(y: cardHeight - 8)
                    .gesture(deckDrag)
                    .accessibilityElement()
                    .accessibilityLabel(Text("다른 판 보기"))
                    .accessibilityAddTraits(.isButton)
                    .accessibilityAction { bringForward() }
                    .accessibilityIdentifier("stamp-deck-edge")
            }
        }
    }

    private struct CardPose {
        var y: CGFloat
        var scale: CGFloat
        var angle: Double
        var opacity: Double
    }

    private func cardPose(_ number: Int, depth: Int) -> CardPose {
        if number == entering {
            return CardPose(y: enterLanded ? 0 : -28, scale: enterLanded ? 1 : 0.96, angle: 0, opacity: enterShown ? 1 : 0)
        }
        if depth == 0 {
            let isLifted = lifted == number
            return CardPose(y: isLifted ? -6 : 0, scale: isLifted ? 1.015 : 1, angle: 0, opacity: 1)
        }
        let step = min(depth, 2)
        let angle: Double = step == 1 ? -1.4 : 1.1
        let y: CGFloat = 10 * CGFloat(step)
        let scale: CGFloat = 1 - 0.035 * CGFloat(step)
        guard depth == 1 else { return CardPose(y: y, scale: scale, angle: angle, opacity: depth > 2 ? 0 : 1) }
        // 끌어낸 만큼 따라 나오고, 120pt를 넘으면 덜 따라온다. 나올수록 똑바로 선다.
        let eased: CGFloat = pull < 120 ? pull : 120 + (pull - 120) * 0.35
        let straighten: Double = 1 - min(Double(eased) / 120, 1)
        return CardPose(y: y + eased, scale: scale, angle: angle * straighten, opacity: 1)
    }

    /// 뒤 판 색: 한 장 뒤로 갈수록 한 단계 진한 회색(#E4E4E7, #D4D4D8).
    private static func cardFill(depth: Int) -> Color {
        switch depth {
        case 0: return .white
        case 1: return Color(red: 0xE4 / 255, green: 0xE4 / 255, blue: 0xE7 / 255)
        default: return Color(red: 0xD4 / 255, green: 0xD4 / 255, blue: 0xD8 / 255)
        }
    }

    private var deckDrag: some Gesture {
        DragGesture(minimumDistance: 0)
            .onChanged { value in pull = max(0, value.translation.height) }
            .onEnded { value in
                let distance = max(0, value.translation.height)
                if distance < 4 || value.predictedEndTranslation.height > 90 {
                    bringForward()
                } else {
                    withAnimation(.spring(response: 0.45, dampingFraction: 0.7)) { pull = 0 }
                }
            }
    }

    /// 뒤 판을 앞으로: 아래로 마저 빠져나온 뒤 앞 판 위로 올라선다. 앞에 있던 판은 맨 뒤로 간다.
    private func bringForward() {
        let current = deck
        guard current.count > 1 else { return }
        let pulled = current[1]
        let next: [Int] = [pulled] + Array(current.dropFirst(2)) + [current[0]]
        guard !reduceMotion else {
            pull = 0
            withAnimation(.easeOut(duration: 0.2)) { order = next }
            return
        }
        withAnimation(.easeOut(duration: 0.18)) { pull = max(pull, cardHeight * 0.62) }
        Task {
            try? await Task.sleep(for: .seconds(0.18))
            raised = pulled
            withAnimation(.spring(response: 0.4, dampingFraction: 1)) {
                order = next
                pull = 0
            }
            try? await Task.sleep(for: .seconds(0.4))
            raised = nil
        }
    }

    // MARK: - 판

    private func card(_ number: Int, depth: Int) -> some View {
        let isFront = depth == 0
        let count = min(max(shown - Self.base(number), 0), StampMath.cells)
        return VStack(spacing: 0) {
            HStack(alignment: .firstTextBaseline) {
                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    Text("2주 스탬프")
                        .font(AppFont.pretendard(22, .bold, relativeTo: .title2))
                    // 몇 번째 판인지(대표님 2026-11-27 "표시 있게").
                    Text("\(number)판")
                        .font(AppFont.pretendard(17, .semibold, relativeTo: .headline))
                        .foregroundStyle(Color(white: 0.63))
                        .monospacedDigit()
                        .accessibilityIdentifier("stamp-board")
                }
                Spacer(minLength: 12)
                HStack(alignment: .firstTextBaseline, spacing: 4) {
                    Text(verbatim: "\(count)")
                        .font(AppFont.pretendard(17, .bold, relativeTo: .headline))
                        .contentTransition(.numericText())
                    Text(verbatim: "/ \(StampMath.cells)")
                        .font(AppFont.pretendard(15, .medium, relativeTo: .subheadline))
                        .foregroundStyle(Color(white: 0.63))
                }
                .monospacedDigit()
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(Text(verbatim: "\(count) / \(StampMath.cells)"))
                .accessibilityIdentifier("stamp-count")
                .padding(.trailing, 34)
            }
            .foregroundStyle(Color.ink)
            .padding(.horizontal, 22)
            .padding(.top, 22)
            .padding(.bottom, 18)
            .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { if isFront { notchY = $0 + 9 } }

            Line()
                .stroke(Color(white: 0.83), style: StrokeStyle(lineWidth: 1.5, dash: [4, 3]))
                .frame(height: 1.5)
                .padding(.horizontal, 16)
                .padding(.vertical, 8.25)

            // 폭죽이 옆·아래 칸에 가리지 않게 터지는 칸의 줄을 위로 올린다.
            VStack(spacing: 14) {
                row(1 ... 7, board: number, isFront: isFront)
                    .zIndex(burstCell.map { $0 - Self.base(number) <= 7 } == true ? 1 : 0)
                row(8 ... 14, board: number, isFront: isFront)
            }
            .padding(.horizontal, 18)
            .padding(.top, 14)
            .padding(.bottom, 6)

            Text("밤에 돌아와서 마감 시 스탬프를 적립!")
                .font(AppFont.pretendard(14, .medium, relativeTo: .footnote))
                .foregroundStyle(Color(white: 0.44))
                .multilineTextAlignment(.center)
                .padding(.horizontal, 22)
                .padding(.top, 14)
                .padding(.bottom, 22)
        }
        .background(CouponShape(notchY: notchY).fill(Self.cardFill(depth: depth)))
        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { if isFront { cardHeight = $0 } }
        .overlay(alignment: .topTrailing) {
            // 찍는 연출이 끝나야 닫을 수 있다(대표님 2026-11-06 "애니메이션 종료 후 엑스버튼 활성화").
            if isFront { closeButton }
        }
        .overlay { if isFront { finaleView } }
        .overlay {
            if isFront, bigBurst > 0 {
                ConfettiBurst(size: .big)
                    .id(bigBurst)
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier(isFront ? "stamp-card" : "stamp-card-back")
    }

    /// 찍는 연출·무대가 돌거나 14칸 결과(룰렛·병뚜껑 3개)를 아직 안 받았다. 그동안 X·바깥 탭으로 닫지 못한다.
    private var blocksClose: Bool { isPlaying || finale != nil }

    /// 14칸 결과가 떠 있는 동안은 X를 아예 없앤다. 받기를 눌러야 닫을 수 있다(대표님 2026-12-04, 룰렛을 안 돌리고 닫으면 잔만 받던 구멍).
    private var closeButton: some View {
        Button(action: onClose) {
            Image(systemName: "xmark")
                .font(.system(size: 12, weight: .bold))
                .foregroundStyle(Color.ink)
                .frame(width: 30, height: 30)
                .background(Color.wall, in: Circle())
                .tapTarget()
        }
        .disabled(blocksClose)
        .opacity(finale != nil ? 0 : isPlaying ? 0.3 : 1)
        .accessibilityHidden(finale != nil)
        .animation(.easeOut(duration: 0.2), value: blocksClose)
        .accessibilityLabel("닫기")
        .accessibilityIdentifier("stamp-close")
        .padding(.top, 9)
        .padding(.trailing, 7)
    }

    /// 판 안 칸(1~14) 한 줄. 폭죽·누르기 상태는 누적 칸 번호로 맞춘다.
    private func row(_ numbers: ClosedRange<Int>, board: Int, isFront: Bool) -> some View {
        HStack(spacing: 0) {
            ForEach(Array(numbers), id: \.self) { local in
                let number = Self.base(board) + local
                cell(local, board: board, isFront: isFront)
                    .frame(maxWidth: .infinity)
                    .overlay {
                        if isFront, burstCell == number {
                            ConfettiBurst(size: .small)
                                .id(burstID)
                        }
                    }
                    .zIndex(burstCell == number ? 1 : 0)
            }
        }
    }

    // MARK: - 칸

    @ViewBuilder
    private func cell(_ local: Int, board: Int, isFront: Bool) -> some View {
        let number = Self.base(board) + local
        let isLast = local == StampMath.cells
        // 얼리버드 칸은 1판 7칸뿐이다. 2판부터 7칸은 일반 칸(대표님 2026-11-27).
        let isEarlyBirdCell = board == 1 && local == StampMath.earlyBirdCell
        let isDone = number <= shown
        let isPressing = pressing == number
        let gift = stampGift(at: number)
        ZStack {
            if isLast {
                lastCell(isDone: isDone, gift: gift, isNext: shown == number - 1)
            } else if isEarlyBirdCell, isDone ? !perkItems.isEmpty : (isEarlyBird && !isPressing) {
                earlyBirdCell(isDone: isDone)
            } else {
                Circle()
                    .strokeBorder(
                        isDone || number == shown + 1 ? Color.ink : Color(white: 0.83),
                        lineWidth: number == shown + 1 && !isDone && !isPressing ? 2 : 1.5
                    )
                    .background(Circle().fill(isDone ? Color.ink : .clear))
                if isPressing {
                    Circle()
                        .fill(Color.ink)
                        .padding(-1.5)
                        .scaleEffect(reduceMotion ? 1 : (phase >= 1 ? 1 : 1.7))
                        .rotationEffect(.degrees(reduceMotion || phase >= 1 ? 0 : -10))
                        .opacity(phase >= 1 ? 1 : 0)
                }
                if isDone || (isPressing && phase >= 2), let gift {
                    PrizeGlyph(gift: gift, size: 20)
                        .transition(.scale(scale: 0.3).combined(with: .opacity))
                } else if !isPressing {
                    Text(verbatim: "\(local)")
                        .font(AppFont.pretendardFixed(12, .semibold))
                        .foregroundStyle(number == shown + 1 ? Color.ink : Color(white: 0.63))
                        .monospacedDigit()
                }
            }
        }
        .frame(width: 38, height: 38)
        .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { frame in
            if isFront, isEarlyBirdCell { earlyCellFrame = frame }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(cellLabel(local, isEarlyBirdCell: isEarlyBirdCell, isDone: isDone, gift: gift))
    }

    @ViewBuilder
    private func lastCell(isDone: Bool, gift: GiftEvent?, isNext: Bool) -> some View {
        if isDone, let gift {
            Circle().fill(.white)
            Circle().strokeBorder(Color.ink, lineWidth: 2)
            if let set = StampCardView.setID(of: gift), let item = TradeCatalog.item(set) {
                Image(item.dropAsset)
                    .resizable()
                    .scaledToFit()
                    .frame(width: 26, height: 26)
                    .accessibilityHidden(true)
            } else {
                PrizeGlyph(gift: gift, size: 20)
            }
        } else {
            Circle().strokeBorder(Self.gold, style: StrokeStyle(lineWidth: isNext ? 2 : 1.5, dash: isNext ? [] : [3, 2.5]))
            GoldFoilGlyph(systemName: "cup.and.saucer.fill", size: 15)
        }
    }

    static let gold = Color(red: 0.80, green: 0.60, blue: 0.18)

    /// 7칸 얼리버드 자리. 받았으면 유리 방울 두 개, 대상인데 아직이면 무지개 물음표(빌드 407 대표님, 무엇인지 숨긴다).
    @ViewBuilder
    private func earlyBirdCell(isDone: Bool) -> some View {
        let isNext = shown == StampMath.earlyBirdCell - 1
        if isDone, needsEarlyBirdStage || earlyStage > 0 {
            // 무대를 받기 전에는 보통 도장 칸이다. 방울은 받기를 누르면 이 칸으로 날아와 앉는다.
            Circle().fill(Color.ink)
            if let gift = stampGift(at: StampMath.earlyBirdCell) {
                PrizeGlyph(gift: gift, size: 20)
            }
        } else if isDone {
            Circle().fill(.white)
            Circle().strokeBorder(Color.ink, lineWidth: 2)
            HStack(spacing: -7) {
                ForEach(perkItems) { item in
                    Image(item.dropAsset)
                        .resizable()
                        .scaledToFit()
                        .frame(width: 19, height: 19)
                }
            }
            .accessibilityHidden(true)
        } else {
            Circle().strokeBorder(Color.ink, style: StrokeStyle(lineWidth: isNext ? 2 : 1.5, dash: isNext ? [] : [3, 2.5]))
            RainbowQuestionMark(size: 20)
        }
    }

    private func cellLabel(_ number: Int, isEarlyBirdCell: Bool, isDone: Bool, gift: GiftEvent?) -> String {
        if isEarlyBirdCell, isDone ? !perkItems.isEmpty : isEarlyBird {
            let title = String(localized: "얼리버드 선물")
            let place = String(localized: "\(number)번째 칸")
            guard isDone else { return "\(place), \(title)" }
            return "\(title): \(perkItems.map(\.name).joined(separator: ", "))"
        }
        guard isDone, let gift else { return String(localized: "\(number)번째 칸") }
        if let set = StampCardView.setID(of: gift), let item = TradeCatalog.item(set) { return item.name }
        return gift.isCap ? String(localized: "병뚜껑") : String(localized: "마음")
    }

    private static func setID(of gift: GiftEvent) -> String? {
        guard let payload = gift.payload, payload.hasPrefix(GiftContent.setPrefix) else { return nil }
        return String(payload.dropFirst(GiftContent.setPrefix.count))
    }

    private static func isPerk(_ gift: GiftEvent) -> Bool {
        guard let id = setID(of: gift) else { return false }
        return TradeCatalog.perks.contains { $0.id == id }
    }

    /// 칸에 찍힌 상품. 7칸은 얼리버드 잔 행이 더 있어도 마음 행이 도장이다.
    private func stampGift(at number: Int) -> GiftEvent? {
        let rows = stamps.filter { $0.level == number }
        return rows.first { !Self.isPerk($0) } ?? rows.first
    }

    /// 7칸에서 받은 유리 공예 잔(`TradeCatalog.perks` 순서).
    private var perkItems: [TradeItem] {
        let won = Set(stamps.filter { $0.level == StampMath.earlyBirdCell && Self.isPerk($0) }.compactMap(Self.setID(of:)))
        return TradeCatalog.perks.filter { won.contains($0.id) }
    }

    private var needsEarlyBirdStage: Bool {
        !perkItems.isEmpty && !earlyBirdSeen && !earlyBirdDone
    }

    // MARK: - 얼리버드 무대

    /// 판 밖 전체 무대(대표님 2026-11-19 확정 시안 `design/proto/earlybird-stage.html`). 7칸 도장이 찍히면 판이 흐려지며
    /// 물러나고, 유리 방울 두 개가 칸에서 튀어나와 커지며 자리 잡는다. 폭죽이 터지고 방울 모양 안으로 흰 띠가 두 번 지나간 뒤
    /// 제목·잔 이름·받기가 뜬다. 받기를 누르면 판이 돌아오고 방울이 7칸으로 날아가 앉는다. 먹색 면·빛살은 쓰지 않고
    /// 판 바깥 딤 위에 그대로 띄운다(대표님 2026-11-19 "배경 없음", 빛살 "촌스러움"). 단색 면·또렷한 선만(에어브러시 금지).
    @ViewBuilder
    private var earlyBirdStage: some View {
        if earlyStage > 0 {
            ZStack {
                GeometryReader { proxy in
                    let origin = proxy.frame(in: .global).origin
                    let cell = CGPoint(x: earlyCellFrame.midX - origin.x, y: earlyCellFrame.midY - origin.y)
                    let size = proxy.size
                    let dropY: CGFloat = size.height * 0.426
                    let titleY: CGFloat = size.height * 0.252
                    ZStack {
                        // 무대가 떠 있는 동안 아래 판·바깥 누르기를 막는다.
                        Color.clear
                            .contentShape(Rectangle())
                        if dropBurst > 0, (2 ... 4).contains(earlyStage) {
                            ConfettiBurst(size: .big)
                                .id(dropBurst)
                                .position(x: size.width / 2, y: dropY)
                        }
                        if titleBurst > 0, earlyStage == 4 {
                            ConfettiBurst(size: .big)
                                .id(titleBurst)
                                .position(x: size.width / 2, y: titleY)
                        }
                        Text("얼리버드 선물")
                            .font(AppFont.pretendard(34, .extraBold, relativeTo: .largeTitle))
                            .tracking(-0.68)
                            .foregroundStyle(.white)
                            .multilineTextAlignment(.center)
                            .frame(width: size.width - 48)
                            .offset(y: earlyStage == 4 ? 0 : 16)
                            .opacity(earlyStage == 4 ? 1 : 0)
                            .animation(textAnimation(delay: 0), value: earlyStage)
                            .position(x: size.width / 2, y: titleY)
                        ForEach(Array(perkItems.enumerated()), id: \.element.id) { index, item in
                            let spot = CGPoint(x: size.width / 2 + (index == 0 ? -78 : 78), y: dropY)
                            stageDrop(item, index: index, cell: cell, spot: spot)
                            Text(verbatim: item.name)
                                .font(AppFont.pretendard(16, .semibold, relativeTo: .headline))
                                .foregroundStyle(.white)
                                .multilineTextAlignment(.center)
                                .frame(width: 150, height: 220, alignment: .top)
                                .offset(y: earlyStage == 4 ? 0 : 10)
                                .opacity(earlyStage == 4 ? 1 : 0)
                                .animation(textAnimation(delay: 0.08 + Double(index) * 0.06), value: earlyStage)
                                .position(x: spot.x, y: dropY + 80 + 110)
                                .accessibilityIdentifier("stamp-early-name-\(index)")
                        }
                    }
                }
                .ignoresSafeArea()

                VStack {
                    Spacer()
                    Button(action: takeEarlyBird) {
                        Text("받기")
                            .font(AppFont.pretendard(17, .semibold, relativeTo: .body))
                            .foregroundStyle(Color.ink)
                            .frame(maxWidth: .infinity, minHeight: 56)
                            .background(.white, in: Capsule())
                    }
                    .offset(y: earlyStage == 4 ? 0 : 12)
                    .opacity(earlyStage == 4 ? 1 : 0)
                    .animation(textAnimation(delay: 0.14), value: earlyStage)
                    .disabled(earlyStage != 4)
                    .padding(.horizontal, 24)
                    .padding(.bottom, 12)
                    .accessibilityIdentifier("stamp-early-take")
                }
            }
            .accessibilityElement(children: .contain)
            .accessibilityIdentifier("stamp-early")
        }
    }

    /// 칸에서 튀어나와 자리 잡고(조금 넘쳤다 앉는다), 받기를 누르면 칸 안 두 자리(좌우 6pt, 19pt)로 돌아간다.
    private func stageDrop(_ item: TradeItem, index: Int, cell: CGPoint, spot: CGPoint) -> some View {
        let isOut = (2 ... 4).contains(earlyStage)
        let isBack = earlyStage >= 5
        let home = CGPoint(x: cell.x + (index == 0 ? -6 : 6), y: cell.y)
        let scale: CGFloat = isOut ? 1 : (isBack ? 19.0 / 140.0 : 0.16)
        let place: CGPoint = isOut ? spot : (isBack ? home : cell)
        let flight: Animation = isBack
            ? .timingCurve(0.65, 0, 0.35, 1, duration: 0.55).delay(0.05 + Double(index) * 0.06)
            : .spring(response: 0.6, dampingFraction: 0.62).delay(Double(index) * 0.1)
        return Image(item.dropAsset)
            .resizable()
            .scaledToFit()
            .frame(width: 140, height: 140)
            .overlay { streakBand(item) }
            .scaleEffect(scale)
            .rotationEffect(.degrees(earlyStage >= 2 ? 0 : (index == 0 ? -25 : 25)))
            .opacity(earlyStage >= 2 ? 1 : 0)
            .position(place)
            .animation(reduceMotion ? nil : flight, value: earlyStage)
            .accessibilityHidden(true)
    }

    /// 제목·이름·받기는 들어올 때 아래에서 떠오르고, 받기를 누르면 바로 흐려진다.
    private func textAnimation(delay: Double) -> Animation? {
        guard !reduceMotion else { return nil }
        return earlyStage == 4 ? .timingCurve(0.23, 1, 0.32, 1, duration: 0.35).delay(delay) : .easeOut(duration: 0.15)
    }

    /// 방울 모양 안에서만 보이는 비스듬한 흰 띠.
    private func streakBand(_ item: TradeItem) -> some View {
        GeometryReader { proxy in
            let width = proxy.size.width
            let travel: CGFloat = width * 2
            let x: CGFloat = -width * 0.5 + travel * streak
            Rectangle()
                .fill(Color.white.opacity(0.8))
                .frame(width: 16, height: proxy.size.height * 1.6)
                .rotationEffect(.degrees(20))
                .position(x: x, y: proxy.size.height / 2)
        }
        .opacity(earlyStage == 3 ? 1 : 0)
        .mask {
            Image(item.dropAsset)
                .resizable()
                .scaledToFit()
        }
        .allowsHitTesting(false)
    }

    private func playEarlyBird() async {
        streak = 0
        earlyStage = 1
        guard !reduceMotion, !Self.isScreenshotInstant else {
            isCardHidden = true
            earlyStage = 4
            return
        }
        try? await Task.sleep(for: .seconds(0.15))
        withAnimation(.easeOut(duration: 0.3)) { isCardHidden = true }
        try? await Task.sleep(for: .seconds(0.05))
        earlyStage = 2
        try? await Task.sleep(for: .seconds(0.5))
        dropBurst += 1
        try? await Task.sleep(for: .seconds(0.25))
        guard !Task.isCancelled else { return }
        earlyStage = 3
        for _ in 0 ..< 2 {
            var reset = Transaction()
            reset.disablesAnimations = true
            withTransaction(reset) { streak = 0 }
            try? await Task.sleep(for: .milliseconds(30))
            withAnimation(.easeInOut(duration: 0.55)) { streak = 1 }
            try? await Task.sleep(for: .seconds(0.6))
            guard !Task.isCancelled else { return }
        }
        earlyStage = 4
        titleBurst += 1
    }

    private func takeEarlyBird() {
        guard earlyStage == 4 else { return }
        guard !reduceMotion else {
            isCardHidden = false
            finishEarlyBird()
            return
        }
        isPlaying = true
        earlyStage = 5
        withAnimation(.easeOut(duration: 0.25)) { isCardHidden = false }
        Task {
            try? await Task.sleep(for: .seconds(0.68))
            finishEarlyBird()
        }
    }

    /// 방울이 7칸에 앉은 순간. 칸에 작은 폭죽을 터뜨리고, 칸을 잠깐 보여 준 뒤 다음으로 넘어간다.
    private func finishEarlyBird() {
        earlyStage = 0
        earlyBirdDone = true
        burstCell = StampMath.earlyBirdCell
        burstID += 1
        onEarlyBirdSeen()
        Task {
            try? await Task.sleep(for: .seconds(reduceMotion ? 0.2 : 0.7))
            isPlaying = false
            // 더 찍을 칸이 없으면 판을 닫는다. 오늘 화면이 닫힌 뒤 받은 잔을 교환처럼 잔에 적용한다(대표님 2026-11-18).
            if shown >= stamped {
                onClose()
            } else {
                playRun += 1
            }
        }
    }

    // MARK: - 14칸

    /// 14칸 판(대표님 2026-11-21 확정 시안 `design/proto/stamp-flow.html`). 잔 세트면 멈춘 룰렛이 뜨고 "돌리기"가 두근거린다.
    /// 누르면 돌고(`RouletteMotion`), 도는 동안 멘트는 "뭐가 나올까" → "과연?", 받기는 흐린 채 자리를 지킨다.
    /// 다 가졌으면 룰렛 없이 병뚜껑 3개와 받기.
    @ViewBuilder
    private var finaleView: some View {
        if let finale {
            TimelineView(.animation(minimumInterval: nil, paused: !isRouletteMoving)) { timeline in
                finaleRow(finale, now: timeline.date)
            }
            .padding(.horizontal, 26)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(.white, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .transition(.opacity)
        }
    }

    private func finaleRow(_ finale: Finale, now: Date) -> some View {
        let t = rollTime(now: now)
        let sinceLand = t.map { $0 - RouletteMotion.landAt }
        let position = t.map { RouletteMotion.reel(at: min($0, RouletteMotion.landAt), stop: reelStop) } ?? 0
        let revealScale = sinceLand.map { RouletteMotion.reveal(at: $0 - RouletteMotion.revealAt) } ?? 1
        let isRolling = rollStart != nil && !isSettled
        let isArmed = finale != .caps && rollStart == nil && !isSettled && !reduceMotion
        let pulse: Double = isArmed ? RouletteMotion.pulse(at: now.timeIntervalSince(armedAt ?? now)) : 1
        return HStack(spacing: 22) {
            rouletteWindow(finale, now: now, position: position, sinceLand: sinceLand)

            VStack(alignment: .leading, spacing: 0) {
                Text(finale == .caps ? "14일 선물" : "14일 룰렛")
                    .font(AppFont.pretendard(22, .bold, relativeTo: .title2))
                    .foregroundStyle(Color.ink)
                pick(finale, t: t)
                    .scaleEffect(isSettled ? revealScale : 1, anchor: .leading)
                    .padding(.top, 8)
                    .accessibilityIdentifier("stamp-pick")
                finaleButton(finale, isRolling: isRolling)
                    .scaleEffect(isSettled ? revealScale : pulse)
                    .padding(.top, 18)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    /// 누르기 전 "돌리기", 도는 동안 흐린 "받기"(자리만 지킴), 멈추면 "받기".
    private func finaleButton(_ finale: Finale, isRolling: Bool) -> some View {
        let isArmed = rollStart == nil && !isSettled
        let isHidden = finale == .caps && !isSettled
        let fill: Color = isRolling ? Self.offFill : Color.ink
        let ink: Color = isRolling ? Self.offText : Color.white
        return Button(action: pressFinale) {
            Text(isArmed ? "돌리기" : "받기")
                .font(AppFont.pretendard(16, .semibold, relativeTo: .body))
                .foregroundStyle(ink)
                .padding(.horizontal, 24)
                .frame(minHeight: 44)
                .background(fill, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
        .opacity(isHidden ? 0 : 1)
        .disabled(isRolling || isHidden)
        .accessibilityIdentifier(isArmed ? "stamp-roll" : "stamp-take")
    }

    private static let offFill = Color(red: 0xE4 / 255, green: 0xE4 / 255, blue: 0xE7 / 255)
    private static let offText = Color(red: 0xA1 / 255, green: 0xA1 / 255, blue: 0xAA / 255)

    /// 결과가 나오기 전 멘트는 흐린 회색, 멈출 듯할 때 "과연?"으로 바뀌며 4pt 올라온다.
    @ViewBuilder
    private func pick(_ finale: Finale, t: Double?) -> some View {
        if isSettled {
            Text(verbatim: finaleName)
                .font(AppFont.pretendard(17, .semibold, relativeTo: .headline))
                .foregroundStyle(Color(white: 0.25))
        } else if finale == .caps {
            Text(verbatim: " ")
                .font(AppFont.pretendard(17, .semibold, relativeTo: .headline))
        } else {
            let elapsed: Double = t ?? 0
            let isDoubt = elapsed >= RouletteMotion.doubtAt
            let settle: Double = Motion.seg(elapsed, RouletteMotion.doubtAt, RouletteMotion.doubtAt + 0.2, Ease.power2Out)
            let rise: Double = isDoubt ? 4 * (1 - settle) : 0
            Text(isDoubt ? "과연?" : "뭐가 나올까")
                .font(AppFont.pretendard(17, .semibold, relativeTo: .headline))
                .foregroundStyle(Self.offText)
                .offset(y: rise)
        }
    }

    /// 먹색 선 하나로 두른 창. 안에서 방울 릴이 돌고, 양옆 걸쇠가 칸마다 튕긴다. 당첨 방울은 창 밖으로 튀어나왔다 들어간다.
    private func rouletteWindow(_ finale: Finale, now: Date, position: Double, sinceLand: Double?) -> some View {
        let won = reelSequence.indices.contains(reelStop) ? reelSequence[reelStop] : nil
        let isPopping = sinceLand.map { $0 >= 0 && $0 < RouletteMotion.popEnd } ?? false
        let flap = lastTick.map { RouletteMotion.flap(sinceTick: now.timeIntervalSince($0)) } ?? 0
        return ZStack {
            switch finale {
            case .cup:
                VStack(spacing: 0) {
                    ForEach(Array(reelSequence.enumerated()), id: \.offset) { index, item in
                        // 룰렛은 잔이 아니라 그 잔의 먹이기 방울로 돈다(대표님 2026-11-05).
                        Image(item.dropAsset)
                            .resizable()
                            .scaledToFit()
                            .frame(width: Self.reelDrop, height: Self.reelDrop)
                            .frame(width: Self.windowSize.width, height: Self.windowSize.height)
                            .opacity(isPopping && index == reelStop ? 0 : 1)
                    }
                }
                .offset(y: -CGFloat(position) * Self.windowSize.height)
                .frame(width: Self.windowSize.width, height: Self.windowSize.height, alignment: .top)
                .clipped()
                .overlay {
                    if let won, let x = sinceLand.flatMap(RouletteMotion.shine(at:)) {
                        shineBand(won, x: x)
                    }
                }
            case .caps:
                // 세 줄로 쌓으면 창을 넘어 위아래가 잘린다. 둘·하나 삼각형으로 놓는다.
                VStack(spacing: 6) {
                    HStack(spacing: 6) {
                        ForEach(capGifts.prefix(2), id: \.id) { gift in capGlyph(gift) }
                    }
                    HStack(spacing: 6) {
                        ForEach(capGifts.dropFirst(2), id: \.id) { gift in capGlyph(gift) }
                    }
                }
                .frame(width: Self.windowSize.width, height: Self.windowSize.height)
            }
        }
        .overlay {
            if finale != .caps {
                HStack(spacing: 0) {
                    Flap()
                        .fill(Color.ink)
                        .frame(width: 10, height: 14)
                        .rotationEffect(.degrees(flap), anchor: .leading)
                    Spacer(minLength: 0)
                    Flap()
                        .fill(Color.ink)
                        .frame(width: 10, height: 14)
                        .scaleEffect(x: -1, y: 1)
                        .rotationEffect(.degrees(-flap), anchor: .trailing)
                }
            }
        }
        .padding(2)
        .background(.white)
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay {
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(Color.ink, lineWidth: 2)
        }
        .overlay {
            if let won, isPopping, let sinceLand {
                let pop = RouletteMotion.pop(at: sinceLand)
                Image(won.dropAsset)
                    .resizable()
                    .scaledToFit()
                    .frame(width: Self.reelDrop, height: Self.reelDrop)
                    .scaleEffect(pop.scale)
                    .offset(y: -pop.rise)
            }
        }
        .overlay {
            if landBurst > 0 {
                ConfettiBurst(size: .big)
                    .id(landBurst)
            }
        }
        .accessibilityHidden(true)
    }

    /// 당첨 방울 모양 안에서만 보이는 비스듬한 흰 띠.
    private func shineBand(_ item: TradeItem, x: Double) -> some View {
        let width = Self.reelDrop
        return Rectangle()
            .fill(Color.white.opacity(0.8))
            .frame(width: 14, height: width * 1.6)
            .rotationEffect(.degrees(20))
            .position(x: -width * 0.4 + width * 1.7 * x, y: width / 2)
            .frame(width: width, height: width)
            .mask {
                Image(item.dropAsset)
                    .resizable()
                    .scaledToFit()
            }
            .allowsHitTesting(false)
    }

    private func capGlyph(_ gift: GiftEvent) -> some View {
        PrizeGlyph(gift: gift, size: 34)
            .scaleEffect(isSettled || reduceMotion ? 1 : 0.3)
            .opacity(isSettled || reduceMotion ? 1 : 0)
    }

    /// 앞 판 14칸 행.
    private var capGifts: [GiftEvent] {
        let finalCell = Self.base(board) + StampMath.cells
        return stamps.filter { $0.level == finalCell }
    }

    private var finaleName: String {
        switch finale {
        case .cup(let id): return TradeCatalog.item(id)?.name ?? id
        case .caps: return String(localized: "병뚜껑 \(StampMath.finalCaps)개")
        case nil: return ""
        }
    }

    /// 4바퀴 돈 뒤 받은 잔에서 멈춘다. 당첨 아래에 다음 방울 하나를 더 둬서 끝에 반쯤 올라왔다 되돌아가는 게 보이게 한다.
    private var reelSequence: [TradeItem] {
        guard case .cup(let id) = finale, let won = TradeCatalog.item(id) else { return [] }
        let loop = reel.isEmpty ? [won] : reel
        let next = loop.firstIndex { $0.id == won.id }.map { loop[($0 + 1) % loop.count] } ?? loop[0]
        return Array(repeating: loop, count: 4).flatMap { $0 } + [won, next]
    }

    /// 당첨 방울 칸 번호.
    private var reelStop: Int { max(0, reelSequence.count - 2) }

    /// "돌리기"를 누른 뒤 흐른 시각. 누르기 전이면 nil, 바로 멈춘 자리(동작 줄이기·스크린샷)면 다 끝난 시각.
    private func rollTime(now: Date) -> Double? {
        if let frozen = Self.screenshotRollAt { return frozen }
        if let rollStart { return now.timeIntervalSince(rollStart) }
        return isSettled ? RouletteMotion.landAt + RouletteMotion.revealAt + 1 : nil
    }

    /// 두근거림·회전·팡·이름이 떠오르는 동안만 매 프레임 그린다.
    private var isRouletteMoving: Bool {
        guard case .cup = finale, !reduceMotion, Self.screenshotRollAt == nil else { return false }
        return !isRevealDone
    }

    private func pressFinale() {
        if isSettled {
            takeFinale()
        } else if case .cup = finale, rollStart == nil {
            guard !reduceMotion else {
                isSettled = true
                bigBurst += 1
                return
            }
            isPlaying = true
            rollStart = Date()
        }
    }

    /// 릴이 도는 동안 칸이 넘어갈 때마다 틱(걸쇠·햅틱), 앉으면 폭죽, 띠가 지나간 뒤 이름과 받기.
    private func runRoll() async {
        guard let start = rollStart, Self.screenshotRollAt == nil else { return }
        var last = 0
        while !Task.isCancelled {
            let t = Date().timeIntervalSince(start)
            if t >= RouletteMotion.landAt { break }
            let cell = RouletteMotion.cell(at: RouletteMotion.reel(at: t, stop: reelStop))
            if cell != last {
                last = cell
                ticks += 1
                lastTick = Date()
            }
            try? await Task.sleep(for: .milliseconds(8))
        }
        guard !Task.isCancelled else { return }
        landBurst += 1
        try? await Task.sleep(for: .seconds(RouletteMotion.revealAt))
        guard !Task.isCancelled else { return }
        isSettled = true
        bigBurst += 1
        isPlaying = false
        try? await Task.sleep(for: .seconds(0.45))
        isRevealDone = true
    }

    /// 받으면 판이 다 찬다. 찍을 칸이 더 남았으면(여러 날 밀려 열었을 때) 다음 판으로 이어 간다.
    private func takeFinale() {
        let finalCell = Self.base(board) + StampMath.cells
        withAnimation(.easeOut(duration: 0.2)) {
            finale = nil
            shown = finalCell
        }
        onSeen(finalCell)
        if finalCell < stamped { playRun += 1 }
    }

    // MARK: - 순서

    /// 찍을 칸·무대가 남았으면 그동안 닫기를 막는다. 무대·룰렛은 받기 버튼이 뜨는 순간 풀린다.
    private func play() async {
        shown = max(shown, min(seen, stamped))
        if order.isEmpty { order = deck }
        let isRetroEarlyBird = shown >= StampMath.earlyBirdCell && needsEarlyBirdStage
        guard isRetroEarlyBird || shown < stamped else { return }
        isPlaying = true
        await playSteps(isRetroEarlyBird: isRetroEarlyBird)
        isPlaying = false
    }

    private func playSteps(isRetroEarlyBird: Bool) async {
        // 판정이 늦게 와서 이미 찍은 7칸에 잔이 들어왔다. 판을 열자마자 무대부터.
        if isRetroEarlyBird {
            // 무대 방울은 1판 7칸에서 나오고 그리로 돌아간다. 다른 판이 앞이면 1판을 앞으로.
            if board != 1 { order = [1] + deck.filter { $0 != 1 } }
            try? await Task.sleep(for: .seconds(0.45))
            guard !Task.isCancelled else { return }
            await playEarlyBird()
            return
        }
        try? await Task.sleep(for: .seconds(0.45))
        while shown < stamped, !Task.isCancelled {
            let number = shown + 1
            let next = StampMath.board(of: number)
            if next != board {
                await turnBoard(to: next)
                guard !Task.isCancelled else { return }
            }
            if StampMath.cellInBoard(number) == StampMath.cells {
                await playFinale()
                return
            }
            phase = 0
            pressing = number
            withAnimation(.easeIn(duration: 0.22)) { phase = 1 }
            try? await Task.sleep(for: .seconds(0.27))
            withAnimation(.spring(response: 0.32, dampingFraction: 0.5)) { phase = 2 }
            // 상품이 튀어나오는 순간 그 칸에서 작은 폭죽(대표님 2026-11-06 "매 칸 도장마다").
            burstCell = number
            burstID += 1
            try? await Task.sleep(for: .seconds(0.4))
            guard !Task.isCancelled else { return }
            withAnimation(.easeOut(duration: 0.15)) {
                shown = number
                pressing = nil
            }
            onSeen(number)
            if number == StampMath.earlyBirdCell, needsEarlyBirdStage {
                try? await Task.sleep(for: .seconds(0.35))
                guard !Task.isCancelled else { return }
                await playEarlyBird()
                return
            }
        }
    }

    /// CI 스크린샷(Debug `-screenshotStampInstant YES`): 룰렛을 돌리지 않고 멈춘 자리부터 보인다.
    private static var isScreenshotInstant: Bool {
        #if DEBUG
        return UserDefaults.standard.bool(forKey: "screenshotStampInstant")
        #else
        return false
        #endif
    }

    /// CI 스크린샷(Debug `-screenshotStampRollAt 4.3`): "돌리기"를 누른 뒤 그 시각에 멈춘 룰렛.
    private static var screenshotRollAt: Double? {
        #if DEBUG
        return UserDefaults.standard.object(forKey: "screenshotStampRollAt") != nil
            ? UserDefaults.standard.double(forKey: "screenshotStampRollAt") : nil
        #else
        return nil
        #endif
    }

    /// 판 바뀜(대표님 2026-11-27 확정 시안 `design/proto/stamp-boards.html`): 다 찬 판이 살짝 들렸다가 뒤로 내려앉고,
    /// 새 판이 위에서 내려와 자리 잡는다. 그다음 새 판 1칸을 찍는다. 이미 있는 판이면(1판을 앞으로 꺼내 둔 뒤) 순서만 되돌린다.
    private func turnBoard(to next: Int) async {
        let full: [Int] = Array((1 ... next).reversed())
        guard !deck.contains(next) else {
            withAnimation(reduceMotion ? nil : .spring(response: 0.4, dampingFraction: 1)) { order = full }
            try? await Task.sleep(for: .seconds(0.4))
            return
        }
        var instant = Transaction()
        instant.disablesAnimations = true
        withTransaction(instant) {
            entering = next
            enterShown = false
            enterLanded = reduceMotion
        }
        if reduceMotion {
            withTransaction(instant) { order = full }
            withAnimation(.easeOut(duration: 0.2)) { enterShown = true }
            try? await Task.sleep(for: .seconds(0.3))
        } else {
            let old = board
            withAnimation(.easeOut(duration: 0.16)) { lifted = old }
            try? await Task.sleep(for: .seconds(0.16))
            withAnimation(.timingCurve(0.65, 0, 0.35, 1, duration: 0.42)) {
                order = full
                lifted = nil
            }
            try? await Task.sleep(for: .seconds(0.3))
            withAnimation(.linear(duration: 0.12)) { enterShown = true }
            withAnimation(.timingCurve(0.23, 1, 0.32, 1, duration: 0.4)) { enterLanded = true }
            try? await Task.sleep(for: .seconds(0.7))
        }
        withTransaction(instant) { entering = nil }
    }

    private func playFinale() async {
        guard let first = capGifts.first else { return }
        // 앞 판 룰렛을 처음 상태로(여러 판을 이어 찍을 때 앞 판 결과가 남지 않게).
        isSettled = false
        isRevealDone = false
        rollStart = nil
        armedAt = nil
        if let set = Self.setID(of: first), TradeCatalog.item(set) != nil {
            armedAt = Date()
            withAnimation(.easeOut(duration: 0.25)) { finale = .cup(set) }
            if Self.isScreenshotInstant {
                isSettled = true
                bigBurst += 1
            } else if Self.screenshotRollAt != nil {
                rollStart = Date()
            }
            // 누를 때까지 멈춰 기다린다(대표님 2026-11-20 "테무에서 배워야"). 받기 버튼처럼 닫기는 여기서 풀린다.
            return
        } else {
            withAnimation(.easeOut(duration: 0.25)) { finale = .caps }
            try? await Task.sleep(for: .seconds(0.35))
        }
        guard !Task.isCancelled else { return }
        withAnimation(.spring(response: 0.32, dampingFraction: 0.55)) { isSettled = true }
        bigBurst += 1
    }
}

/// 마음·병뚜껑 기호. 로슈(흰색)는 흰 바탕에서도 보이게 바깥에 옅은 먹색을 한 겹 두른다.
struct PrizeGlyph: View {
    let gift: GiftEvent
    let size: CGFloat

    var body: some View {
        let symbol = gift.isCap ? "seal.fill" : "heart.fill"
        let isRoshu = gift.cupSide != .caffeine
        ZStack {
            if isRoshu {
                Image(systemName: symbol)
                    .font(.system(size: size + 2.5))
                    .foregroundStyle(Color(white: 0.33))
            }
            Image(systemName: symbol)
                .font(.system(size: size))
                .foregroundStyle(isRoshu ? Color.roshuWhite : Color.caffeineAmber)
        }
        .accessibilityHidden(true)
    }
}

/// 둥근 카드에서 양옆 절취선 자리를 반원으로 파낸 쿠폰.
private struct CouponShape: Shape {
    var notchY: CGFloat
    var notchRadius: CGFloat = 9

    func path(in rect: CGRect) -> Path {
        var notches = Path()
        for x in [rect.minX, rect.maxX] {
            notches.addEllipse(in: CGRect(x: x - notchRadius, y: notchY - notchRadius, width: notchRadius * 2, height: notchRadius * 2))
        }
        return Path(roundedRect: rect, cornerRadius: 16, style: .continuous).subtracting(notches)
    }
}

private struct Line: Shape {
    func path(in rect: CGRect) -> Path {
        Path { path in
            path.move(to: CGPoint(x: rect.minX, y: rect.midY))
            path.addLine(to: CGPoint(x: rect.maxX, y: rect.midY))
        }
    }
}

/// 룰렛 걸쇠: 창 안쪽 가장자리에서 가운데를 가리키는 삼각형.
private struct Flap: Shape {
    func path(in rect: CGRect) -> Path {
        Path { path in
            path.move(to: CGPoint(x: rect.minX, y: rect.minY))
            path.addLine(to: CGPoint(x: rect.maxX, y: rect.midY))
            path.addLine(to: CGPoint(x: rect.minX, y: rect.maxY))
            path.closeSubpath()
        }
    }
}

/// 7칸 얼리버드 미리보기(빌드 407 대표님 "무지개빛 일렁이는 물음표"). 경계가 또렷한 무지개 띠가 글자 안을 흘러가고
/// 글자가 살짝 기울었다 돌아온다. 부드러운 그라데이션은 쓰지 않는다. 동작 줄이기면 멈춘다.
private struct RainbowQuestionMark: View {
    let size: CGFloat

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private static let bands: [Color] = [
        Color(red: 0.93, green: 0.27, blue: 0.33),
        Color(red: 0.98, green: 0.58, blue: 0.20),
        Color(red: 0.98, green: 0.82, blue: 0.20),
        Color(red: 0.35, green: 0.78, blue: 0.42),
        Color(red: 0.25, green: 0.58, blue: 0.95),
        Color(red: 0.55, green: 0.38, blue: 0.90),
    ]

    /// 띠 한 바퀴를 두 번 이어 붙인 딱딱한 경계 그라데이션. 한 바퀴만큼 밀면 처음과 같아진다.
    private static let gradient: Gradient = {
        var stops: [Gradient.Stop] = []
        let count = Double(bands.count)
        for cycle in 0 ..< 2 {
            for (index, color) in bands.enumerated() {
                let start: Double = (Double(cycle) + Double(index) / count) / 2
                let end: Double = (Double(cycle) + Double(index + 1) / count) / 2
                stops.append(Gradient.Stop(color: color, location: start))
                stops.append(Gradient.Stop(color: color, location: end))
            }
        }
        return Gradient(stops: stops)
    }()

    var body: some View {
        TimelineView(.animation(paused: reduceMotion)) { context in
            let t: Double = context.date.timeIntervalSinceReferenceDate
            let flow: Double = reduceMotion ? 0 : (t / 2.2).truncatingRemainder(dividingBy: 1)
            let tilt: Double = reduceMotion ? 0 : sin(t * 2.4) * 7
            let swell: Double = reduceMotion ? 1 : 1 + sin(t * 3.1) * 0.05
            // 그라데이션 길이 = 글자 폭 4배(띠 두 바퀴), 한 바퀴(2배)만큼 왼쪽으로 흘린다.
            let startX: Double = -2 * flow
            let shape = LinearGradient(
                gradient: Self.gradient,
                startPoint: UnitPoint(x: startX, y: 0),
                endPoint: UnitPoint(x: startX + 4, y: 1.2)
            )
            Text(verbatim: "?")
                .font(.system(size: size, weight: .black, design: .rounded))
                .foregroundStyle(shape)
                .rotationEffect(.degrees(tilt))
                .scaleEffect(swell)
        }
        .accessibilityHidden(true)
    }
}

/// 14칸 잔(빌드 407 대표님 "금박 반짝이게"). 금색 면 위로 또렷한 흰 사선이 주기마다 한 번 지나간다. 동작 줄이기면 멈춘다.
private struct GoldFoilGlyph: View {
    let systemName: String
    let size: CGFloat

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private static let period: Double = 2.6
    private static let sweep: Double = 0.7

    var body: some View {
        TimelineView(.animation(paused: reduceMotion)) { context in
            let t: Double = context.date.timeIntervalSinceReferenceDate
            let local: Double = t.truncatingRemainder(dividingBy: Self.period)
            let progress: Double = reduceMotion ? 1 : min(local / Self.sweep, 1)
            glyph
                .foregroundStyle(StampCardView.gold)
                .overlay {
                    GeometryReader { proxy in
                        let width: Double = Double(proxy.size.width)
                        let x: Double = -4 + (width + 8) * progress
                        Rectangle()
                            .fill(Color.white.opacity(0.9))
                            .frame(width: 3.5, height: proxy.size.height * 2)
                            .rotationEffect(.degrees(22))
                            .position(x: x, y: proxy.size.height / 2)
                    }
                    .opacity(progress < 1 ? 1 : 0)
                    .mask { glyph }
                }
        }
        .accessibilityHidden(true)
    }

    private var glyph: some View {
        Image(systemName: systemName)
            .font(.system(size: size, weight: .semibold))
    }
}
