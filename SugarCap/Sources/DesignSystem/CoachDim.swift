import SwiftUI

/// 튜토리얼 덮개(2026-10-27 첫 먹이기에서 시작, 2026-11-05 첫 기록 안내와 같이 쓴다). 화면을 낮추고 `holes`만 밝게 남긴다.
/// 구멍 가장자리는 부드럽게 번진다(베타 피드백 빌드 342 대표님 "누끼 따지 말고 가장자리만 부드럽게 어둡게",
/// "주변을 더 어둡게 해서 컵이랑 로슈만 밝게, 테두리 따지 마"). 에어브러시 금지 규칙보다 이 지시가 우선이다.
/// 누르기는 그대로 아래로 간다. 구멍 좌표는 이 뷰가 놓인 칸 기준이다.
struct CoachDim: View {
    struct Hole: Equatable {
        let rect: CGRect
        let radius: CGFloat
    }

    let holes: [Hole]
    /// 단계 하나 = 키 하나. 바뀔 때마다 덮개 없이 화면을 잠깐 보여 준 뒤 어두워진다(`CoachReveal`).
    let revealKey: String

    private static let dim = 0.74
    /// 번지는 폭(pt). 번진 만큼 안쪽이 덜 밝아지지 않게 구멍을 그만큼 넓혀 뚫는다.
    /// 26이었을 때는 번진 빛이 넓어 대상이 흐린 흰 카드처럼 보였다(대표님 2026-12-04 "흰 카드"). 번짐은 두고 좁혀 대상에 붙인다.
    private static let feather: CGFloat = 12

    var body: some View {
        Canvas { context, size in
            context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(.black.opacity(Self.dim)))
            context.blendMode = .destinationOut
            context.drawLayer { layer in
                layer.addFilter(.blur(radius: Self.feather))
                for hole in holes {
                    let rect = hole.rect.insetBy(dx: -Self.feather * 0.5, dy: -Self.feather * 0.5)
                    let shape = RoundedRectangle(cornerRadius: hole.radius + Self.feather * 0.5, style: .continuous).path(in: rect)
                    layer.fill(shape, with: .color(.black))
                }
            }
        }
        .compositingGroup()
        .modifier(CoachReveal(key: revealKey))
        .ignoresSafeArea()
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    /// 컵 사진 속 잔 자리(화면 좌표). `CupView`와 같은 사진 틀(화면 높이 84%, 바닥에서 4% 띄움)에 잔 치수(`CupSetGeometry`)를 얹어 잰다.
    static func cupRect(screen: CGSize, side: CupSide, step: Int) -> CGRect {
        let slotHeight = screen.height * CupView.heightRatio
        let slotTop = screen.height * (1 - CupView.heightRatio - CupView.liftRatio)
        let photo = IdlePhoto(slot: CGSize(width: screen.width, height: slotHeight))
        let cast = side.idleCast
        let axis = cast.glassAxis(step: step)
        let top = photo.point(axis - 0.31, cast.rimLine(step: step).back - 0.03)
        let bottom = photo.point(axis + 0.31, cast.bottom + 0.025)
        return CGRect(x: top.x, y: slotTop + top.y, width: bottom.x - top.x, height: bottom.y - top.y)
    }
}

/// 튜토리얼 단계가 바뀔 때마다(키) 덮개·안내 글을 0.6초 뒤에 띄운다. 밝은 화면을 먼저 보여 주고 어두워지며 누를 곳으로 시선을 끈다
/// (베타 피드백 빌드 409·420 대표님 "어두움 안 준 기본 화면 잠깐 보여 주고 눌러야 될 거 강조").
struct CoachReveal: ViewModifier {
    let key: String
    @State private var isShown = false

    private static let pause: Duration = .milliseconds(600)

    func body(content: Content) -> some View {
        content
            .opacity(isShown ? 1 : 0)
            .task(id: key) {
                var transaction = Transaction()
                transaction.disablesAnimations = true
                withTransaction(transaction) { isShown = false }
                try? await Task.sleep(for: Self.pause)
                guard !Task.isCancelled else { return }
                withAnimation(.easeInOut(duration: 0.35)) { isShown = true }
            }
    }
}
