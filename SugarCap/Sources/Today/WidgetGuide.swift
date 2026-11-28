import OSLog
import SwiftUI
import WidgetKit

/// 위젯 다는 법 안내(대표님 2026-11-28 "위젯 안내도 만들어주고", "세 번째 마감 뒤로").
/// 세 번째 마감 뒤 오늘 화면이 비었을 때, 홈 화면에 슈가캡 위젯이 하나도 없으면 한 번 시트로 띄운다.
/// 이미 위젯을 단 사람은 띄우지 않고 본 것으로 둔다. 사용설명서 「위젯 다는 법」으로 다시 본다.
enum WidgetGuide {
    static let seenKey = "widgetGuideSeen"
    static let closesNeeded = 3
    private static let logger = Logger(subsystem: "com.sugarcap.app", category: "widget-guide")

    /// 홈 화면·잠금 화면에 놓인 슈가캡 위젯 수.
    static func installedCount() async throws -> Int {
        try await withCheckedThrowingContinuation { continuation in
            WidgetCenter.shared.getCurrentConfigurations { result in
                continuation.resume(with: result.map(\.count))
            }
        }
    }

    static func logFailure(_ error: any Error) {
        logger.error("놓인 위젯 조회 실패: \(String(describing: error), privacy: .public)")
    }
}

/// 위젯 다는 법 시트. 맨 위에 지금 잔으로 그린 위젯(Medium)을 보여 주고, 홈 화면에서 다는 순서를 적는다.
struct WidgetGuideSheet: View {
    let cups: [WidgetCupModel]

    @Environment(\.dismiss) private var dismiss

    private static let previewSize = CGSize(width: 338, height: 158)
    private static let steps: [LocalizedStringKey] = [
        "홈 화면 빈 곳을 길게 눌러요",
        "왼쪽 위 편집을 눌러요",
        "위젯 추가를 눌러요",
        "슈가캡을 찾아 눌러요",
        "크기를 고르고 위젯 추가를 눌러요",
    ]

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 28) {
                    if !cups.isEmpty {
                        WidgetMediumFace(cups: cups)
                            .frame(width: Self.previewSize.width, height: Self.previewSize.height)
                            .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
                            .accessibilityHidden(true)
                    }
                    VStack(alignment: .leading, spacing: 18) {
                        ForEach(Array(Self.steps.enumerated()), id: \.offset) { index, step in
                            row(index + 1, step)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .padding(.horizontal, 24)
                .padding(.top, 8)
                .padding(.bottom, 32)
            }
            .navigationTitle("위젯 다는 법")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("확인") { dismiss() }
                        .accessibilityIdentifier("widget-guide-done")
                }
            }
        }
        .presentationDetents([.large])
    }

    private func row(_ number: Int, _ text: LocalizedStringKey) -> some View {
        HStack(alignment: .top, spacing: 14) {
            Text(verbatim: "\(number)")
                .font(AppFont.pretendard(14, .semibold, relativeTo: .subheadline))
                .monospacedDigit()
                .foregroundStyle(.white)
                .frame(width: 26, height: 26)
                .background(Color.ink, in: Circle())
            Text(text)
                .font(AppFont.pretendard(17, .semibold, relativeTo: .body))
                .foregroundStyle(Color.ink)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 2)
        }
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("widget-guide-step")
    }
}
