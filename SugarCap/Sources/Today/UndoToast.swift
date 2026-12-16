import SwiftUI

/// 즐겨찾기 `+`로 바로 기록한 뒤 4초 동안 뜨는 되돌리기 안내(2026-09-26 HTML 프로토타입 확정).
/// 한 번에 기록되는 만큼 잘못 누른 잔을 곧바로 지울 수 있어야 한다.
/// 큰 숫자 라벨 위(`CupHero.notice` 자리)에 카드 없이 글자 한 줄 + 유턴 화살표로 뜬다. 잔 수는 하루 기록 시트에서 고친다
/// (대표님 베타 피드백 2026-12-16 빌드 654 "수량 조절은 없애고 되돌리기는 유턴 화살표로 ... 총 한줄로 간결히. 검은 카드는 없이").
struct UndoToast: Equatable, Identifiable {
    let id = UUID()
    let entryID: UUID
    let text: String
}

struct UndoToastView: View {
    let toast: UndoToast
    let side: CupSide
    let onUndo: () -> Void

    var body: some View {
        HStack(spacing: 2) {
            Text(toast.text)
                .font(AppFont.pretendard(13, .medium, relativeTo: .footnote))
                .foregroundStyle(Color.ink.opacity(0.7))
                .lineLimit(1)
                .truncationMode(.middle)
                .allowsHitTesting(false)
            Button(action: onUndo) {
                Image(systemName: "arrow.uturn.backward")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(CupHero.color(side))
                    .tapTarget()
            }
            .buttonStyle(.plain)
            .accessibilityLabel("되돌리기")
            .accessibilityIdentifier("toast-undo")
        }
        // 큰 숫자 위 좁은 자리라 접근성 크기까지 키우면 머리기사·라벨과 겹친다(CI undo-toast-type-ax-xl).
        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
        .accessibilityElement(children: .contain)
    }
}
