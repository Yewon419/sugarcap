import OSLog
import SwiftUI
import WidgetKit

/// 위젯 다는 법 안내(대표님 2026-11-28 "위젯 안내도 만들어주고", "세 번째 마감 뒤로", 2026-12-01 "첫 마감 이후로",
/// 2026-12-05 "업데이트 이후 첫 마감시에"). 이 버전을 깐 뒤 처음 실제로 마감한 날, 그 연출(첫 만남 무대·선물 상자·알림 질문·스탬프판)이
/// 다 끝나 오늘 화면이 비었을 때, 홈 화면에 슈가캡 위젯이 하나도 없으면 한 번 시트로 띄운다. 업데이트 전 마감은 세지 않는다.
/// 이미 위젯을 단 사람은 띄우지 않고 본 것으로 둔다. 사용설명서 「위젯 다는 법」으로 다시 본다.
enum WidgetGuide {
    static let seenKey = "widgetGuideSeen"
    /// 이 버전에서 실제 마감을 한 번 했다(저장 없는 마감 안내는 마감을 저장하지 않아 안 켜진다).
    static let armedKey = "widgetGuideArmed"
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

/// 위젯 다는 법 시트(시안 `design/proto/widget-guide.html` C, 대표님 2026-11-29 "C로 가되 다양한 위젯 종류 좀 다 보여줘").
/// 넘기는 카드 여섯 장: 첫 장은 지금 잔으로 그린 위젯 종류(작게·중간·크게), 다음 다섯 장은 한 장에 한 단계.
/// 홈 화면 그림에서 누를 곳을 주황 테두리로 짚는다. 마지막 장 버튼이 확인.
struct WidgetGuideSheet: View {
    let cups: [WidgetCupModel]
    let shelf: [ShelfDrink]

    @Environment(\.dismiss) private var dismiss
    @State private var page = Self.initialPage
    /// 카드 아래 제목 자리. 큰 글자면 카드가 줄어든다.
    @ScaledMetric(relativeTo: .title2) private var titleSpace = 100.0

    static let pageCount = 6
    /// 카드 높이 ÷ 폭(시안 345×391).
    static let cardAspect = 391.0 / 345.0
    private static let titles: [LocalizedStringKey] = [
        "홈 화면에 잔을 두세요",
        "홈 화면 빈 곳을 길게 눌러요",
        "왼쪽 위 편집을 눌러요",
        "위젯 추가를 눌러요",
        "슈가캡을 찾아 눌러요",
        "크기를 고르고 위젯 추가를 눌러요",
    ]

    /// CI 스크린샷 전용(Debug `-widgetGuidePage 1...6`): 그 장부터 연다.
    private static var initialPage: Int {
        #if DEBUG
        let requested = UserDefaults.standard.integer(forKey: "widgetGuidePage")
        return (1...pageCount).contains(requested) ? requested - 1 : 0
        #else
        return 0
        #endif
    }

    var body: some View {
        VStack(spacing: 0) {
            header
            TabView(selection: $page) {
                ForEach(0..<Self.pageCount, id: \.self) { index in
                    card(index).tag(index)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            dots
                .padding(.vertical, 16)
            nextButton
                .padding(.horizontal, 24)
                .padding(.bottom, 12)
        }
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
    }

    private var header: some View {
        ZStack {
            Text("위젯 다는 법")
                .font(AppFont.pretendard(17, .semibold, relativeTo: .headline))
                .foregroundStyle(Color.ink)
            Text(verbatim: "\(page + 1) / \(Self.pageCount)")
                .font(AppFont.pretendard(15, .medium, relativeTo: .subheadline))
                .monospacedDigit()
                .foregroundStyle(.secondary)
                .frame(maxWidth: .infinity, alignment: .trailing)
                .accessibilityIdentifier("widget-guide-page")
        }
        .dynamicTypeSize(...DynamicTypeSize.xxLarge)
        .frame(height: 56)
        .padding(.horizontal, 24)
        .padding(.top, 8)
    }

    private func card(_ index: Int) -> some View {
        GeometryReader { proxy in
            let width: Double = min(proxy.size.width - 48, (proxy.size.height - titleSpace) / Self.cardAspect)
            VStack(alignment: .leading, spacing: 20) {
                Group {
                    if index == 0 {
                        WidgetGuideKinds(cups: cups, shelf: shelf, width: width)
                    } else {
                        WidgetGuideScene(step: index, cups: cups, width: width)
                    }
                }
                .frame(width: width, height: width * Self.cardAspect)
                .accessibilityHidden(true)
                Text(Self.titles[index])
                    .font(AppFont.pretendard(22, .bold, relativeTo: .title2))
                    .foregroundStyle(Color.ink)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(width: width, alignment: .leading)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        }
    }

    private var dots: some View {
        HStack(spacing: 6) {
            ForEach(0..<Self.pageCount, id: \.self) { index in
                Circle()
                    .fill(index == page ? Color.ink : Color.ink.opacity(0.2))
                    .frame(width: 6, height: 6)
            }
        }
        .accessibilityHidden(true)
    }

    private var nextButton: some View {
        let isLast = page >= Self.pageCount - 1
        return Button {
            if isLast {
                dismiss()
            } else {
                withAnimation(.easeOut(duration: 0.3)) { page += 1 }
            }
        } label: {
            Text(isLast ? LocalizedStringKey("확인") : LocalizedStringKey("다음"))
                .font(AppFont.pretendard(17, .semibold, relativeTo: .body))
                .foregroundStyle(.white)
                .frame(maxWidth: .infinity, minHeight: 52)
                .background(Color.ink, in: Capsule())
        }
        .buttonStyle(PressScaleStyle())
        .accessibilityIdentifier("widget-guide-next")
    }
}

/// 홈 화면 그림 공용 색·모양. 시안 C 값(345pt 폭 기준).
private enum GuideArt {
    static let home = Color(red: 0xD9 / 255, green: 0xDE / 255, blue: 0xE5 / 255)
    static let apps = [
        Color(red: 0xF7 / 255, green: 0xF7 / 255, blue: 0xF8 / 255),
        Color(red: 0xC9 / 255, green: 0xD1 / 255, blue: 0xDB / 255),
        Color(red: 0xEE / 255, green: 0xF0 / 255, blue: 0xF3 / 255),
        Color(red: 0xB9 / 255, green: 0xC3 / 255, blue: 0xCF / 255),
    ]
    static let ring = Color(red: 0xFF / 255, green: 0x9F / 255, blue: 0x0A / 255)
    static let highlight = Color(red: 0xFF / 255, green: 0xF3 / 255, blue: 0xE0 / 255)
    static let gallery = Color(red: 0xF2 / 255, green: 0xF2 / 255, blue: 0xF7 / 255)
    static let line = Color(red: 60 / 255, green: 60 / 255, blue: 67 / 255).opacity(0.14)
    static let systemBlue = Color(red: 0, green: 0x7A / 255, blue: 1)
    static let icon = "widget-guide-icon"
    static let referenceWidth = 345.0
    /// 6.1인치 Small 위젯 폭과 모서리.
    static let smallWidget = 158.0
    static let widgetRadius = 22.0
}

/// 첫 장: 위젯 종류. 작게(잔 하나) · 중간 · 작게(다른 잔) · 크게(선반), 전부 지금 잔 스킨·남은 양.
private struct WidgetGuideKinds: View {
    let cups: [WidgetCupModel]
    let shelf: [ShelfDrink]
    let width: Double

    var body: some View {
        let k: Double = width / GuideArt.referenceWidth
        let pad: Double = 10 * k
        let gap: Double = 12 * k
        let small: Double = 100 * k
        let wide: Double = width - pad * 2 - gap - small
        let largeHeight: Double = wide * 354 / 338
        let radius: Double = GuideArt.widgetRadius * small / GuideArt.smallWidget
        VStack(alignment: .leading, spacing: 10 * k) {
            HStack(alignment: .top, spacing: gap) {
                if let first = cups.first {
                    kind(LocalizedStringKey("작게"), LocalizedStringKey("잔 하나"), width: small, k: k) {
                        WidgetSmallFace(cup: first).frame(width: small, height: small)
                            .clipShape(RoundedRectangle(cornerRadius: radius, style: .continuous))
                    }
                }
                kind(LocalizedStringKey("중간"), cups.count >= 2 ? LocalizedStringKey("두 잔") : LocalizedStringKey("잔 하나"), width: wide, k: k) {
                    WidgetMediumFace(cups: cups).frame(width: wide, height: small)
                        .clipShape(RoundedRectangle(cornerRadius: radius, style: .continuous))
                }
            }
            HStack(alignment: .top, spacing: gap) {
                if cups.count >= 2 {
                    kind(LocalizedStringKey("작게"), LocalizedStringKey("잔 하나"), width: small, k: k) {
                        WidgetSmallFace(cup: cups[1]).frame(width: small, height: small)
                            .clipShape(RoundedRectangle(cornerRadius: radius, style: .continuous))
                    }
                } else {
                    Color.clear.frame(width: small, height: 1)
                }
                kind(LocalizedStringKey("크게"), LocalizedStringKey("음료 눌러 바로 기록"), width: wide, k: k) {
                    WidgetLargeFace(cups: cups, shelf: shelf)
                        .frame(width: wide, height: largeHeight)
                        .background(WidgetLargeFace.floor)
                        .clipShape(RoundedRectangle(cornerRadius: radius, style: .continuous))
                }
            }
        }
        .padding(pad)
        .frame(width: width, height: width * WidgetGuideSheet.cardAspect, alignment: .topLeading)
        .background(GuideArt.home, in: RoundedRectangle(cornerRadius: 24 * k, style: .continuous))
    }

    private func kind<Widget: View>(
        _ size: LocalizedStringKey, _ detail: LocalizedStringKey, width: Double, k: Double,
        @ViewBuilder widget: () -> Widget
    ) -> some View {
        VStack(alignment: .leading, spacing: 5 * k) {
            widget()
            HStack(spacing: 3 * k) {
                Text(size).font(AppFont.pretendardFixed(11 * k, .bold)).foregroundStyle(Color.ink)
                Text(detail).font(AppFont.pretendardFixed(11 * k, .semibold)).foregroundStyle(Color.ink.opacity(0.55))
            }
            .lineLimit(1)
            .minimumScaleFactor(0.6)
            .frame(width: width, height: 14 * k, alignment: .leading)
        }
    }
}

/// 2~6장: 홈 화면 그림 위에 단계별 표시. `step` 1 = 길게 누르기 … 5 = 크기 고르고 추가.
private struct WidgetGuideScene: View {
    let step: Int
    let cups: [WidgetCupModel]
    let width: Double

    private var height: Double { width * WidgetGuideSheet.cardAspect }
    private var k: Double { width / GuideArt.referenceWidth }
    private var pad: Double { width * 0.08 }
    private var gap: Double { width * 0.07 }
    private var iconSize: Double { (width - pad * 2 - gap * 3) / 4 }
    private var chipTop: Double { height * 0.04 }

    var body: some View {
        ZStack(alignment: .topLeading) {
            GuideArt.home
            switch step {
            case 1:
                grid(wiggle: false)
                touch.offset(x: width * 0.55, y: height * 0.8)
            case 2:
                grid(wiggle: true)
                chip(LocalizedStringKey("편집")).overlay { ring(radius: 19 * k).padding(-5 * k) }
                    .offset(x: pad, y: chipTop)
                chip(LocalizedStringKey("완료"))
                    .frame(width: width - pad, alignment: .trailing)
                    .offset(y: chipTop)
            case 3:
                grid(wiggle: true)
                menu.offset(x: pad, y: chipTop + 34 * k)
                chip(LocalizedStringKey("편집")).offset(x: pad, y: chipTop)
            case 4:
                grid(wiggle: true)
                gallery
            default:
                sizePicker
            }
        }
        .frame(width: width, height: height, alignment: .topLeading)
        .clipShape(RoundedRectangle(cornerRadius: 24 * k, style: .continuous))
    }

    private func grid(wiggle: Bool) -> some View {
        VStack(alignment: .leading, spacing: gap) {
            ForEach(0..<3, id: \.self) { row in
                HStack(spacing: gap) {
                    ForEach(0..<4, id: \.self) { column in
                        app(row * 4 + column, wiggle: wiggle)
                    }
                }
            }
        }
        .offset(x: pad, y: height * 0.16)
    }

    private func app(_ index: Int, wiggle: Bool) -> some View {
        let shape = RoundedRectangle(cornerRadius: iconSize * 0.22, style: .continuous)
        return Group {
            if index == 5 {
                Image(GuideArt.icon).resizable().scaledToFill()
            } else {
                GuideArt.apps[index % GuideArt.apps.count]
            }
        }
        .frame(width: iconSize, height: iconSize)
        .clipShape(shape)
        .overlay(alignment: .topLeading) {
            if wiggle {
                Image(systemName: "minus")
                    .font(.system(size: 8 * k, weight: .bold))
                    .foregroundStyle(.white)
                    .frame(width: 15 * k, height: 15 * k)
                    .background(Color(red: 0x8E / 255, green: 0x8E / 255, blue: 0x93 / 255), in: Circle())
                    .offset(x: -5 * k, y: -5 * k)
            }
        }
        .rotationEffect(.degrees(wiggle ? (index.isMultiple(of: 2) ? -2 : 2) : 0))
    }

    private var touch: some View {
        Circle()
            .fill(Color.ink.opacity(0.32))
            .frame(width: 44 * k, height: 44 * k)
            .background(Circle().fill(Color.ink.opacity(0.14)).padding(-8 * k))
            .background(Circle().fill(Color.ink.opacity(0.07)).padding(-16 * k))
    }

    private func ring(radius: Double) -> some View {
        RoundedRectangle(cornerRadius: radius, style: .continuous)
            .stroke(GuideArt.ring, lineWidth: 3)
    }

    private func label(_ text: LocalizedStringKey, color: Color = .ink) -> some View {
        Text(text)
            .font(AppFont.pretendardFixed(12 * k, .semibold))
            .foregroundStyle(color)
            .lineLimit(1)
            .minimumScaleFactor(0.7)
    }

    private func chip(_ text: LocalizedStringKey) -> some View {
        label(text)
            .padding(.horizontal, 12 * k)
            .frame(height: 28 * k)
            .background(.white.opacity(0.85), in: Capsule())
    }

    private var menu: some View {
        VStack(alignment: .leading, spacing: 0) {
            label(LocalizedStringKey("위젯 추가"))
                .padding(.horizontal, 12 * k)
                .frame(maxWidth: .infinity, minHeight: 34 * k, alignment: .leading)
                .background(GuideArt.highlight)
            GuideArt.line.frame(height: 1)
            label(LocalizedStringKey("홈 화면 사용자화"))
                .padding(.horizontal, 12 * k)
                .frame(maxWidth: .infinity, minHeight: 34 * k, alignment: .leading)
        }
        .frame(width: 160 * k)
        .background(.white.opacity(0.95))
        .clipShape(RoundedRectangle(cornerRadius: 14 * k, style: .continuous))
        .overlay { ring(radius: 17 * k).padding(-4 * k) }
        // 메뉴 밑 아이콘의 빼기 표시가 양옆으로 삐져나오지 않게 둘레를 바탕색으로 덮는다.
        .background(GuideArt.home.padding(.horizontal, -10 * k))
    }

    private var gallery: some View {
        VStack(alignment: .leading, spacing: 0) {
            label(LocalizedStringKey("위젯 검색"), color: Color.ink.opacity(0.45))
                .padding(.horizontal, 10 * k)
                .frame(maxWidth: .infinity, minHeight: 28 * k, alignment: .leading)
                .background(Color(red: 118 / 255, green: 118 / 255, blue: 128 / 255).opacity(0.12), in: RoundedRectangle(cornerRadius: 9 * k, style: .continuous))
                .padding(.bottom, 10 * k)
            galleryRow(LocalizedStringKey("날씨"), mine: false)
            galleryRow(LocalizedStringKey("슈가캡"), mine: true)
            galleryRow(LocalizedStringKey("캘린더"), mine: false)
            galleryRow(LocalizedStringKey("사진"), mine: false)
        }
        .padding(12 * k)
        .frame(width: width, height: height * 0.86, alignment: .top)
        .background(GuideArt.gallery, in: UnevenRoundedRectangle(topLeadingRadius: 18 * k, topTrailingRadius: 18 * k, style: .continuous))
        .offset(y: height * 0.14)
    }

    private func galleryRow(_ name: LocalizedStringKey, mine: Bool) -> some View {
        HStack(spacing: 10 * k) {
            appIcon(mine: mine)
            label(name)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 6 * k)
        .frame(height: 42 * k)
        .background {
            if mine {
                RoundedRectangle(cornerRadius: 10 * k, style: .continuous).fill(GuideArt.highlight)
            }
        }
        .overlay {
            if mine { ring(radius: 12 * k).padding(-2 * k) }
        }
        .overlay(alignment: .bottom) {
            if !mine { GuideArt.line.frame(height: 1) }
        }
    }

    private func appIcon(mine: Bool) -> some View {
        Group {
            if mine {
                Image(GuideArt.icon).resizable().scaledToFill()
            } else {
                GuideArt.apps[1]
            }
        }
        .frame(width: 26 * k, height: 26 * k)
        .clipShape(RoundedRectangle(cornerRadius: 7 * k, style: .continuous))
    }

    private var sizePicker: some View {
        let widgetWidth: Double = width * 0.86
        let widgetHeight: Double = widgetWidth * 158 / 338
        return VStack(spacing: 14 * k) {
            HStack(spacing: 8 * k) {
                appIcon(mine: true)
                label(LocalizedStringKey("슈가캡"))
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Group {
                if cups.isEmpty {
                    GuideArt.apps[2]
                } else {
                    WidgetMediumFace(cups: cups)
                }
            }
            .frame(width: widgetWidth, height: widgetHeight)
            .clipShape(RoundedRectangle(cornerRadius: GuideArt.widgetRadius * widgetWidth / 338, style: .continuous))
            .padding(.top, 10 * k)
            HStack(spacing: 6 * k) {
                ForEach(0..<3, id: \.self) { index in
                    Circle()
                        .fill(index == 1 ? Color.ink : Color.ink.opacity(0.2))
                        .frame(width: 6 * k, height: 6 * k)
                }
            }
            HStack(spacing: 4 * k) {
                Image(systemName: "plus").font(.system(size: 12 * k, weight: .bold))
                Text("위젯 추가").font(AppFont.pretendardFixed(13 * k, .semibold))
            }
            .foregroundStyle(.white)
            .padding(.horizontal, 18 * k)
            .frame(height: 34 * k)
            .background(GuideArt.systemBlue, in: Capsule())
            .overlay { Capsule().stroke(GuideArt.ring, lineWidth: 3).padding(-5 * k) }
            .padding(.top, 6 * k)
        }
        .padding(12 * k)
        .frame(width: width, height: height * 0.92, alignment: .top)
        .background(GuideArt.gallery, in: UnevenRoundedRectangle(topLeadingRadius: 18 * k, topTrailingRadius: 18 * k, style: .continuous))
        .offset(y: height * 0.08)
    }
}
