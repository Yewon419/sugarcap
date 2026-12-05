import SwiftUI

/// 컵 스킨 바꾸는 법 안내(대표님 2026-11-28 "설정탭에서 컵 테마 바꾸는 법을 못 찾음").
/// 오늘 화면 설정 버튼 → 설정 보관함 줄 → 보관함 컵 스킨 칸 순서로 실제 화면을 따라가며 짚는다.
/// 컵 스킨을 처음 가졌을 때(첫 교환·스탬프 룰렛·얼리버드, 업데이트 전부터 가진 사람 포함) 한 번. 첫 교환 직후면
/// 맨 앞에 "앞으로도 병뚜껑을 모아 친구들과 교환해요!"를 붙인다. 사용설명서 「컵 스킨 바꾸는 법」으로 다시 본다.
enum CupSkinGuide {
    /// 한 번 본 뒤 참. 오늘 화면 단계에서 "다음"을 누르면 본 것으로 둔다(설정을 닫아 중간에 그만둬도 다시 안 띄운다).
    static let seenKey = "cupSkinGuideSeen"
    /// 지금 어느 화면 차례인지. 0 = 없음, 2 = 설정(보관함 줄), 3 = 보관함(컵 스킨 칸). 설정 시트가 닫히면 0.
    static let stageKey = "cupSkinGuideStage"
    static let settingsStage = 2
    static let inventoryStage = 3

    /// 이번 안내의 전체 단계 수(첫 교환 직후 4, 아니면 3). 설정·보관함 단계는 끝에서 둘째·마지막이라 번호를 여기서 센다.
    static let countKey = "cupSkinGuideCount"

    static let title: LocalizedStringKey = "컵 스킨 바꾸는 법"
}

/// 가리키는 자리만 또렷한 둥근 구멍으로 남기고 어둡게 한 뒤 말풍선을 띄운다. 추이 안내(`TrendCoachOverlay`)와 같은 모양이다.
/// 구멍 밖 누르기는 막고, 말풍선 버튼으로만 넘어간다. `hole`은 화면(global) 좌표.
struct CoachSpotlight: View {
    let title: LocalizedStringKey
    let index: Int
    let count: Int
    let message: LocalizedStringKey
    let hole: CGRect?
    let onNext: () -> Void

    var body: some View {
        GeometryReader { proxy in
            let origin = proxy.frame(in: .global).origin
            let local = hole.map { $0.offsetBy(dx: -origin.x, dy: -origin.y).insetBy(dx: -6, dy: -6) }
            ZStack {
                Canvas { context, size in
                    var shade = Path(CGRect(origin: .zero, size: size))
                    if let local { shade.addRoundedRect(in: local, cornerSize: CGSize(width: 14, height: 14), style: .continuous) }
                    context.fill(shade, with: .color(.black.opacity(GiftOpeningTimeline.dim)), style: FillStyle(eoFill: true))
                }
                .contentShape(Rectangle())
                .onTapGesture {}
                .accessibilityHidden(true)
                bubble
                    .padding(.horizontal, 24)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: Self.alignment(local, in: proxy.size))
                    .padding(Self.edge(local, in: proxy.size), Self.gap(local, in: proxy.size))
            }
        }
        .ignoresSafeArea()
        .accessibilityAddTraits(.isModal)
    }

    /// 구멍이 화면 아래쪽이면 말풍선을 구멍 위에, 위쪽이면 아래에 둔다. 구멍이 없으면 가운데.
    private static func isLow(_ hole: CGRect?, in size: CGSize) -> Bool {
        guard let hole else { return false }
        return hole.midY > size.height / 2
    }

    private static func alignment(_ hole: CGRect?, in size: CGSize) -> Alignment {
        hole == nil ? .center : (isLow(hole, in: size) ? .bottom : .top)
    }

    private static func edge(_ hole: CGRect?, in size: CGSize) -> Edge.Set {
        isLow(hole, in: size) ? .bottom : .top
    }

    private static func gap(_ hole: CGRect?, in size: CGSize) -> CGFloat {
        guard let hole else { return 0 }
        return isLow(hole, in: size) ? size.height - hole.minY + 16 : hole.maxY + 16
    }

    private var bubble: some View {
        let isLast = index >= count - 1
        return VStack(alignment: .leading, spacing: 0) {
            HStack {
                Text(title)
                    .font(AppFont.pretendard(12, .semibold, relativeTo: .caption))
                Spacer(minLength: 8)
                Text(verbatim: "\(index + 1) / \(count)")
                    .font(AppFont.pretendard(12, .medium, relativeTo: .caption))
                    .monospacedDigit()
            }
            .foregroundStyle(.secondary)
            Text(message)
                .font(AppFont.pretendard(17, .semibold, relativeTo: .body))
                .foregroundStyle(Color.ink)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 6)
                .accessibilityIdentifier("cup-skin-coach-message")
            Button(action: onNext) {
                Text(isLast ? LocalizedStringKey("확인") : LocalizedStringKey("다음"))
                    .font(AppFont.pretendard(15, .semibold, relativeTo: .subheadline))
                    .foregroundStyle(.white)
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .background(Color.ink, in: Capsule())
            }
            .buttonStyle(PressScaleStyle())
            .padding(.top, 12)
            .accessibilityIdentifier("cup-skin-coach-next")
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 16)
        .background(.white, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .accessibilityElement(children: .contain)
    }
}
