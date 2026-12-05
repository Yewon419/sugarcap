import SwiftUI

/// 즐겨찾기 `+`로 바로 기록한 뒤 4초 동안 뜨는 되돌리기 안내(2026-09-26 HTML 프로토타입 확정).
/// 한 번에 기록되는 만큼 잘못 누른 잔을 곧바로 지울 수 있어야 한다.
/// 잔 수 스테퍼로 방금 기록한 잔을 ½·2잔으로 바로 고친다(대표님 2026-11-29). 고칠 때마다 4초가 다시 시작된다.
struct UndoToast: Equatable, Identifiable {
    let id = UUID()
    let entryID: UUID
    let text: String
    var count = CupCount()
}

struct UndoToastView: View {
    let toast: UndoToast
    let onChangeCount: (CupCount) -> Void
    let onUndo: () -> Void

    var body: some View {
        // 이름이 길어 한 줄에 안 들어가면 스테퍼·되돌리기를 아랫줄로 내린다(이름을 몇 글자로 자르지 않게).
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 12) {
                label
                controls
            }
            VStack(alignment: .leading, spacing: 6) {
                label
                controls
            }
            .padding(.vertical, 8)
        }
        .foregroundStyle(.white)
        .padding(.leading, 18)
        .padding(.trailing, 8)
        .frame(minHeight: 44)
        .background(Color(white: 0.11, opacity: 0.88), in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .padding(.horizontal, 20)
        .accessibilityElement(children: .contain)
    }

    private var label: some View {
        Text(toast.text)
            .font(AppFont.pretendard(14, .medium, relativeTo: .subheadline))
            .lineLimit(1)
    }

    private var controls: some View {
        HStack(spacing: 10) {
            // 어두운 바탕이라 스테퍼 동그라미를 밝게 채운다.
            QuantityStepper(count: Binding(get: { toast.count }, set: onChangeCount))
                .environment(\.colorScheme, .dark)
            Button(action: onUndo) {
                Text("되돌리기")
                    .font(AppFont.pretendard(13, .semibold, relativeTo: .footnote))
                    .padding(.horizontal, 12)
                    .frame(minHeight: 32)
                    .background(.white.opacity(0.16), in: Capsule())
                    .tapTarget()
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("toast-undo")
        }
    }
}
