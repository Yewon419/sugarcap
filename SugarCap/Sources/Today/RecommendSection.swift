import SwiftUI

// 기록 시트 위쪽의 추천 화면(SPEC §9.13, 시안 `design/proto/record-recommend.html`).
// 매거진 편집: 두 줄 괘선 제호, Anton 큰 숫자, 가장자리까지 닿는 사진.

private enum RecommendStyle {
    static let wall = CupView.wallColor
    static let night = Color(red: 0x0B / 255, green: 0x08 / 255, blue: 0x06 / 255)

    static func figure(_ side: CupSide) -> Color {
        switch side {
        case .sugar: return Color(red: 0x69 / 255, green: 0x83 / 255, blue: 0x94 / 255)
        case .caffeine: return Color(red: 0x4A / 255, green: 0x32 / 255, blue: 0x26 / 255)
        }
    }
}

/// "지금 어울리는 음료": 제호 → 1순위 한 칸 → 나머지 두 칸.
struct RecommendPicks: View {
    let picks: [DrinkRecommendation]
    let side: CupSide
    let left: Double
    let onAdd: (QuickDrink) -> Void

    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        if let first = picks.first {
            VStack(alignment: .leading, spacing: 0) {
                masthead
                LeadCard(pick: first, side: side) { onAdd(first.quick) }
                    .padding(.top, 12)
                rest(Array(picks.dropFirst()))
            }
        }
    }

    private var masthead: some View {
        let title = Text("지금 어울리는 음료")
            .font(AppFont.pretendard(26, .black, relativeTo: .title))
            .tracking(AppFont.displayTracking(for: 26))
            .accessibilityAddTraits(.isHeader)
        let leftText = Text("남은 \(side.label) \(Amount.number(left)) \(side.unit)")
            .font(AppFont.pretendard(12, .regular, relativeTo: .caption))
            .foregroundStyle(.secondary)
        return VStack(alignment: .leading, spacing: 9) {
            ViewThatFits(in: .horizontal) {
                HStack(alignment: .firstTextBaseline, spacing: 12) {
                    title.lineLimit(1)
                    Spacer(minLength: 0)
                    leftText.lineLimit(1)
                }
                VStack(alignment: .leading, spacing: 4) {
                    title
                    leftText
                }
            }
            DoubleRule()
        }
        .padding(.horizontal, 20)
        .padding(.top, 14)
    }

    @ViewBuilder
    private func rest(_ others: [DrinkRecommendation]) -> some View {
        if typeSize.isAccessibilitySize || others.count == 1 {
            VStack(alignment: .leading, spacing: 24) {
                ForEach(others) { pick in
                    PickCard(pick: pick, side: side, photoHeight: 176, figureSize: 52) { onAdd(pick.quick) }
                }
            }
            .padding(.horizontal, 20)
            .padding(.top, 14)
        } else if let wide = others.first, let narrow = others.last, others.count == 2 {
            HStack(alignment: .top, spacing: 14) {
                PickCard(pick: wide, side: side, photoHeight: 176, figureSize: 52) { onAdd(wide.quick) }
                    .containerRelativeFrame(.horizontal, alignment: .leading) { width, _ in
                        max(0, width - 40 - 14) * 1.32 / 2.32
                    }
                HStack(alignment: .top, spacing: 14) {
                    Rectangle().fill(Color(.separator)).frame(width: 1)
                    PickCard(pick: narrow, side: side, photoHeight: 132, figureSize: 44) { onAdd(narrow.quick) }
                }
            }
            .fixedSize(horizontal: false, vertical: true)
            .padding(.horizontal, 20)
            .padding(.top, 14)
        }
    }
}

/// "더 가벼운 선택": 자주 마시는 음료 대신 마실 만한 음료. 사진과 글자가 좌우로 번갈아 선다.
struct RecommendSwaps: View {
    let alternatives: [LighterAlternative]
    let onAdd: (QuickDrink) -> Void

    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            DoubleRule()
            Text("더 가벼운 선택")
                .font(AppFont.pretendard(20, .black, relativeTo: .title3))
                .tracking(AppFont.displayTracking(for: 20))
                .accessibilityAddTraits(.isHeader)
                .padding(.top, 9)
                .padding(.bottom, 12)
            VStack(alignment: .leading, spacing: 14) {
                ForEach(Array(alternatives.enumerated()), id: \.element.id) { index, item in
                    row(item, isFlipped: !index.isMultiple(of: 2))
                }
            }
        }
        .padding(.horizontal, 20)
        .padding(.top, 32)
    }

    @ViewBuilder
    private func row(_ item: LighterAlternative, isFlipped: Bool) -> some View {
        let photo = DrinkPhoto(drink: item.quick.selection.drink)
            .overlay(alignment: .bottomTrailing) {
                AddButton(name: item.quick.name) { onAdd(item.quick) }.padding(4)
            }
        Group {
            if typeSize.isAccessibilitySize {
                VStack(alignment: .leading, spacing: 10) {
                    photo.frame(height: 176)
                    text(item)
                }
            } else {
                HStack(spacing: 14) {
                    if isFlipped { text(item) }
                    photo.frame(width: 132)
                    if !isFlipped { text(item) }
                }
                .frame(minHeight: 136)
                .fixedSize(horizontal: false, vertical: true)
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("recommend-swap")
    }

    private func text(_ item: LighterAlternative) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("\(item.base.name) 대신")
                .font(AppFont.pretendard(12, .regular, relativeTo: .caption))
                .foregroundStyle(.secondary)
                .lineLimit(typeSize.isAccessibilitySize ? nil : 1)
                .truncationMode(.middle)
            if let saved = item.saved {
                BigFigure(value: saved, side: item.side, size: 58, sign: "−")
                    .foregroundStyle(RecommendStyle.figure(item.side))
                    .padding(.top, 2)
                    .padding(.bottom, 8)
            }
            DrinkTitle(name: item.quick.name)
                .font(AppFont.pretendard(16, .bold, relativeTo: .callout))
                .tracking(-0.3)
                .padding(.bottom, 3)
            Text(item.quick.meta)
                .font(AppFont.pretendard(12, .regular, relativeTo: .caption))
                .foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

// MARK: - 카드

/// 1순위. 사진이 화면 양끝까지 닿고 글자는 왼쪽 빈자리에 선다.
private struct LeadCard: View {
    let pick: DrinkRecommendation
    let side: CupSide
    let onAdd: () -> Void

    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.trackedSides) private var trackedSides

    private static let height: CGFloat = 316

    private var drink: Drink { pick.quick.selection.drink }

    var body: some View {
        let scene = RecommendPhoto.lead(for: drink, side: side)
        Group {
            if typeSize.isAccessibilitySize {
                VStack(alignment: .leading, spacing: 14) {
                    photo(scene)
                        .frame(height: Self.height)
                        .overlay(alignment: .bottomTrailing) { addButton }
                    text(isDark: false).padding(.horizontal, 20)
                }
            } else {
                text(isDark: scene?.isDark == true)
                    .frame(width: 210, alignment: .leading)
                    .padding(.leading, 20)
                    .padding(.top, 16)
                    .padding(.bottom, 18)
                    .frame(maxWidth: .infinity, minHeight: Self.height, alignment: .topLeading)
                    // 최소 높이를 안쪽까지 넘겨 이름이 칸 바닥에 붙게 한다.
                    .fixedSize(horizontal: false, vertical: true)
                    .background { photo(scene) }
                    .overlay(alignment: .bottomTrailing) { addButton }
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("recommend-lead")
    }

    private var addButton: some View {
        AddButton(name: pick.quick.name, action: onAdd)
            .padding(.trailing, 14)
            .padding(.bottom, 12)
    }

    /// 1순위용 장면이 없는 음료는 오른쪽 칸에만 사진(없으면 음료 색 원)을 놓아 글자와 겹치지 않게 한다.
    @ViewBuilder
    private func photo(_ scene: RecommendPhoto?) -> some View {
        if let scene {
            FillImage(name: scene.assetName)
                .background(scene.isDark ? RecommendStyle.night : RecommendStyle.wall)
        } else {
            HStack(spacing: 0) {
                RecommendStyle.wall
                DrinkPhoto(drink: drink, badgeSize: 132).frame(width: 172)
            }
        }
    }

    private func text(isDark: Bool) -> some View {
        let sub = isDark ? Color.white.opacity(0.72) : Color.primary.opacity(0.78)
        return VStack(alignment: .leading, spacing: 0) {
            Text(RecommendationText.reason(pick.reason))
                .font(AppFont.pretendard(12, .medium, relativeTo: .caption))
                .foregroundStyle(sub)
            if let amount = pick.quick.selection.amount(side) {
                BigFigure(value: amount, side: side, size: side == .sugar ? 128 : 104)
                    .foregroundStyle(isDark ? Color.white : RecommendStyle.figure(side))
                    .padding(.top, 6)
                    .padding(.leading, -3)
            }
            Spacer(minLength: 12)
            DrinkTitle(name: pick.quick.name)
                .font(AppFont.pretendard(22, .black, relativeTo: .title2))
                .tracking(AppFont.displayTracking(for: 22))
                .foregroundStyle(isDark ? Color.white : Color.primary)
                .frame(maxWidth: typeSize.isAccessibilitySize ? .infinity : 176, alignment: .leading)
                .padding(.bottom, 5)
            Group {
                Text(pick.quick.meta)
                if trackedSides.contains(side.other) {
                    Text(verbatim: "\(side.other.label) \(Amount.text(pick.quick.selection.amount(side.other), unit: side.other.unit))")
                }
            }
            .font(AppFont.pretendard(12, .regular, relativeTo: .caption))
            .foregroundStyle(sub)
        }
    }
}

/// 2·3순위. 사진 → 숫자 → 이유 → 이름 → 브랜드.
private struct PickCard: View {
    let pick: DrinkRecommendation
    let side: CupSide
    let photoHeight: CGFloat
    let figureSize: CGFloat
    let onAdd: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            DrinkPhoto(drink: pick.quick.selection.drink)
                .frame(height: photoHeight)
                .overlay(alignment: .bottomTrailing) {
                    AddButton(name: pick.quick.name, action: onAdd).padding(4)
                }
            if let amount = pick.quick.selection.amount(side) {
                BigFigure(value: amount, side: side, size: figureSize)
                    .foregroundStyle(RecommendStyle.figure(side))
                    .padding(.top, 10)
                    .padding(.bottom, 7)
            }
            Text(RecommendationText.reason(pick.reason))
                .font(AppFont.pretendard(12, .medium, relativeTo: .caption))
                .foregroundStyle(.secondary)
            DrinkTitle(name: pick.quick.name)
                .font(AppFont.pretendard(16, .bold, relativeTo: .callout))
                .tracking(-0.3)
                .padding(.top, 2)
                .padding(.bottom, 4)
            Text(pick.quick.meta)
                .font(AppFont.pretendard(12, .regular, relativeTo: .caption))
                .foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity, alignment: .topLeading)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("recommend-pick")
    }
}

// MARK: - 조각

/// 음료 이름. 한 줄에 안 들어가면 띄어쓰기에서 비슷한 길이 두 줄로 나눈다(`TitleLines`).
struct DrinkTitle: View {
    let name: String

    var body: some View {
        ViewThatFits(in: .horizontal) {
            Text(verbatim: name).lineLimit(1)
            if let lines = TitleLines.balanced(name) {
                Text(verbatim: lines).lineLimit(2).accessibilityLabel(Text(verbatim: name))
            }
            Text(verbatim: name)
        }
        .fixedSize(horizontal: false, vertical: true)
    }
}

/// Anton 큰 숫자 + 단위. 10 미만은 소수 한 자리, 그 위는 정수.
private struct BigFigure: View {
    let value: Double
    let side: CupSide
    let size: CGFloat
    var sign = ""

    private var number: String { Amount.number(value < 10 ? value : value.rounded()) }

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: size * 0.03) {
            Text(verbatim: sign + number)
                .font(.custom(CupHero.fontName, fixedSize: size))
            Text(verbatim: side.unit)
                .font(.custom(CupHero.fontName, fixedSize: size * 0.36))
        }
        .fixedSize()
        .frame(height: size * 0.95)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: "\(side.label) \(sign)\(number) \(side.unit)"))
    }
}

/// 음료 사진. 맞는 컷이 없으면 음료 색 원.
private struct DrinkPhoto: View {
    let drink: Drink
    var badgeSize: CGFloat = 84

    var body: some View {
        if let photo = RecommendPhoto.card(for: drink) {
            FillImage(name: photo.assetName)
        } else {
            RecommendStyle.wall
                .overlay { LiquidBadge(color: drink.liquid, size: badgeSize) }
                .accessibilityHidden(true)
        }
    }
}

/// 칸을 채우고 넘친 부분은 자른다. 사진이 칸 크기를 정하지 않게 빈 칸 위에 얹는다.
private struct FillImage: View {
    let name: String

    var body: some View {
        Color.clear
            .overlay {
                Image(name)
                    .resizable()
                    .scaledToFill()
                    .allowsHitTesting(false)
            }
            .clipped()
            .accessibilityHidden(true)
    }
}

/// 제호 괘선(페이월 제호와 같은 두 줄).
private struct DoubleRule: View {
    var body: some View {
        VStack(spacing: 1) {
            Rectangle().frame(height: 1)
            Rectangle().frame(height: 1)
        }
        .foregroundStyle(Color.ink)
        .accessibilityHidden(true)
    }
}

private struct AddButton: View {
    let name: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: "plus")
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(.tint)
                .frame(width: 40, height: 40)
                .background(.white.opacity(0.92), in: Circle())
                .overlay(Circle().strokeBorder(Color.accentColor.opacity(0.35)))
                .tapTarget()
        }
        .buttonStyle(PressScaleStyle())
        .accessibilityLabel("\(name) 기록")
        .accessibilityIdentifier("recommend-add")
    }
}
