import SwiftUI
import UIKit

/// 첫 실행 맨 앞 단계(대표님 2026-11-06): 영상을 틀기 전에 메뉴 국가를 고르고 앱 언어를 확인한다.
/// 모양은 `design/proto/locale-map.html` v5(대표님 2026-12-07 확정): 가운데 세계지도에서 대륙을 누르면 그 대륙 나라 목록
/// (가까운 나라부터)으로 넘어가고, 「‹ 대륙」으로 돌아온다. 돋보기는 이름 검색 시트. 아래 줄은 지금 고른 나라와 다음 버튼이라
/// App Store 나라 그대로 쓸 사람은 화살표 한 번이면 된다. 나라는 App Store 판매 지역 174곳(`RegionTable`).
/// 언어는 iOS가 정한다. 언어 단추는 iOS 설정으로 안내하는 시트를 띄우고, 거기서 바꾸면 iOS가 앱을 다시 띄워
/// 온보딩 전이라 이 화면으로 돌아온다(앱 안에서 바꾸지 않는다, 대표님 결정).
/// 메뉴 국가는 고르는 즉시 저장되고 카페인 하루 기준도 그 나라 권고량을 따른다(`OnboardingView.setRegion`).
struct LocaleCheck: View {
    /// 지금 고른 나라. 판매 지역 밖이거나 예전 `global` 저장값이면 nil이고 "그 밖의 지역"으로 보인다.
    let region: MenuRegion?
    /// App Store 나라. 목록과 아래 줄에 「App Store 나라」로 표시한다.
    let storefrontRegion: MenuRegion?
    let onRegion: (MenuRegion) -> Void
    let onNext: () -> Void

    @Environment(\.openURL) private var openURL
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.locale) private var locale
    @State private var isAskingLanguage = false
    @State private var isSearching = false
    /// nil이면 지도, 아니면 그 대륙 나라 목록.
    @State private var continent: Continent?
    /// 목록을 열 때 정한 순서. 고를 때마다 다시 세우면 고른 나라가 맨 위로 튀어 오른다.
    @State private var listOrder: [MenuRegion] = []

    private let table = RegionTable.bundled

    /// 지금 앱이 쓰는 언어를 그 언어로 적는다. 읽지 못하는 언어로 떠도 자기 언어 이름은 알아본다.
    static var languageName: String {
        switch Bundle.main.preferredLocalizations.first {
        case "ko": "한국어"
        case "zh-Hant": "繁體中文"
        default: "English"
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Group {
                if continent == nil { languageButton } else { backButton }
            }
            .padding(.leading, -12)
            header
                .padding(.top, 14)
            ZStack {
                if let continent {
                    countryList(continent)
                        .transition(stepTransition(forward: true))
                } else {
                    mapStep
                        .transition(stepTransition(forward: false))
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            summary
                .padding(.top, 12)
            Text("나중에 설정에서 언제든 바꿀 수 있어요.")
                .font(AppFont.pretendard(12, .regular, relativeTo: .caption))
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 14)
        }
        .foregroundStyle(Color.ink)
        .padding(.horizontal, 24)
        .padding(.bottom, 8)
        // 지도·아래 줄이 고정 폭이라 아주 큰 글자에서는 제목이 넘친다. 이 화면만 글자 상한을 둔다.
        .dynamicTypeSize(...DynamicTypeSize.xxLarge)
        .sensoryFeedback(.selection, trigger: region)
        .sheet(isPresented: $isAskingLanguage) {
            LanguageSheet(onOpen: openAppSettings, onCancel: { isAskingLanguage = false })
        }
        .sheet(isPresented: $isSearching) {
            RegionSearchSheet(selected: region, storefront: storefrontRegion, locale: locale, onPick: pickFromSearch)
        }
    }

    // MARK: 위

    private var languageButton: some View {
        Button {
            isAskingLanguage = true
        } label: {
            HStack(spacing: 5) {
                Text(verbatim: Self.languageName)
                    .font(AppFont.pretendard(14, .bold, relativeTo: .footnote))
                Image(systemName: "chevron.right")
                    .font(.system(size: 11, weight: .semibold))
            }
            .foregroundStyle(Color.ink)
            .padding(.horizontal, 12)
            .tapTarget()
        }
        .padding(.top, 4)
        .accessibilityIdentifier("locale-language")
    }

    private var backButton: some View {
        Button {
            withAnimation(stepAnimation) { continent = nil }
        } label: {
            HStack(spacing: 5) {
                Image(systemName: "chevron.left")
                    .font(.system(size: 11, weight: .semibold))
                Text("대륙")
                    .font(AppFont.pretendard(14, .bold, relativeTo: .footnote))
            }
            .foregroundStyle(Color.ink)
            .padding(.horizontal, 12)
            .tapTarget()
        }
        .padding(.top, 4)
        .accessibilityIdentifier("locale-back")
    }

    private var header: some View {
        HStack(alignment: .top, spacing: 8) {
            VStack(alignment: .leading, spacing: 10) {
                Text(continent?.name ?? String(localized: "메뉴 국가")).kicker()
                Text(continent == nil ? String(localized: "지금 있는 대륙은\n어디예요?") : String(localized: "어느 나라예요?"))
                    .font(AppFont.pretendard(30, .extraBold, relativeTo: .largeTitle))
                    .tracking(AppFont.displayTracking(for: 30))
                    .lineSpacing(3)
                    .minimumScaleFactor(0.7)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
            Button {
                isSearching = true
            } label: {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 19, weight: .semibold))
                    .foregroundStyle(Color.ink)
                    .tapTarget()
            }
            .padding(.trailing, -10)
            .accessibilityLabel(String(localized: "나라 찾기"))
            .accessibilityIdentifier("locale-search")
        }
    }

    // MARK: 지도 · 목록

    private var mapStep: some View {
        VStack(spacing: 18) {
            Spacer(minLength: 12)
            WorldMap(selected: region?.continent, onPick: open)
                .padding(.horizontal, -12)
            Text("지도에서 대륙을 눌러 주세요")
                .font(AppFont.pretendard(13, .medium, relativeTo: .footnote))
                .foregroundStyle(.secondary)
            Spacer(minLength: 12)
        }
    }

    private func countryList(_ continent: Continent) -> some View {
        ScrollView {
            LazyVStack(spacing: 0) {
                ForEach(listOrder) { item in
                    RegionRow(region: item, isOn: item == region, note: note(for: item, always: false), locale: locale) {
                        onRegion(item)
                    }
                }
            }
            .padding(.vertical, 6)
        }
        .scrollIndicators(.hidden)
        .padding(.horizontal, -24)
        .padding(.top, 14)
        .accessibilityIdentifier("locale-list-\(continent.rawValue)")
    }

    private func open(_ picked: Continent) {
        listOrder = table.ordered(table.regions(in: picked), origin: region ?? storefrontRegion, locale: locale)
        withAnimation(stepAnimation) { continent = picked }
    }

    private func pickFromSearch(_ picked: MenuRegion) {
        onRegion(picked)
        listOrder = table.ordered(table.regions(in: picked.continent), origin: picked, locale: locale)
        continent = picked.continent
    }

    private var stepAnimation: Animation { .easeOut(duration: 0.25) }

    private func stepTransition(forward: Bool) -> AnyTransition {
        guard !reduceMotion else { return .opacity }
        return .asymmetric(
            insertion: .move(edge: forward ? .trailing : .leading),
            removal: .move(edge: forward ? .leading : .trailing)
        )
        .combined(with: .opacity)
    }

    // MARK: 아래 줄

    private var summary: some View {
        HStack(spacing: 14) {
            HStack(spacing: 14) {
                Image(region?.flagAsset ?? "flag-global")
                    .resizable()
                    .scaledToFill()
                    .frame(width: 44, height: 44)
                    .clipShape(Circle())
                    .overlay(Circle().strokeBorder(Color.ink.opacity(0.12), lineWidth: 1))
                VStack(alignment: .leading, spacing: 3) {
                    Text(region?.name(in: locale) ?? MenuCountry.global.name)
                        .font(AppFont.pretendard(19, .extraBold, relativeTo: .title3))
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                    Text(region.flatMap { note(for: $0, always: true) } ?? Self.brands(for: .global))
                        .font(AppFont.pretendard(12, .regular, relativeTo: .caption))
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            }
            .accessibilityElement(children: .combine)
            .accessibilityLabel(String(localized: "메뉴 국가"))
            .accessibilityValue(region?.name(in: locale) ?? MenuCountry.global.name)
            .accessibilityIdentifier("locale-country")
            Spacer(minLength: 8)
            nextButton
        }
    }

    private var nextButton: some View {
        Button(action: onNext) {
            Image(systemName: "arrow.right")
                .font(.system(size: 22, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 64, height: 64)
                .background(Color.ink, in: Circle())
        }
        .buttonStyle(PressScaleStyle())
        .accessibilityLabel(String(localized: "다음"))
        .accessibilityIdentifier("onboarding-locale-next")
    }

    /// 「App Store 나라」 표시와 그 나라 카탈로그 브랜드. 목록에서는 카탈로그 없는 나라에 붙이지 않는다(`always`가 false).
    private func note(for item: MenuRegion, always: Bool) -> String? {
        var parts: [String] = []
        if item == storefrontRegion { parts.append(String(localized: "App Store 나라")) }
        if item.catalog != .global || always { parts.append(Self.brands(for: item.catalog)) }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    /// 그 나라 카탈로그의 앞쪽 브랜드(`data/catalog*.json` 표기 그대로). 한국은 17곳이라 셋만 적고 나머지는 "외".
    /// 카탈로그 없는 나라는 브랜드 없이 기본 메뉴만 있다.
    static func brands(for country: MenuCountry) -> String {
        switch country {
        case .kr: String(localized: "\("스타벅스 · 메가MGC커피 · 컴포즈커피") 외")
        case .us: "Starbucks · Dutch Bros"
        case .tw: "cama café · 可不可熟成紅茶"
        case .gb: "Caffè Nero · Pret · Greggs · Tim Hortons"
        case .ie: "Insomnia"
        case .ca: "Starbucks · Booster Juice"
        case .au: "Starbucks · Zarraffa's Coffee"
        case .global: String(localized: "흔한 카페 메뉴 (값은 추정)")
        }
    }

    private func openAppSettings() {
        isAskingLanguage = false
        guard let url = URL(string: UIApplication.openSettingsURLString) else { return }
        openURL(url)
    }
}

/// 나라 한 줄: 원형 국기, 이름, (있으면) 브랜드, 고른 나라엔 체크. 누르면 바탕만 옅게 깔린다(목록 줄은 줄이지 않는다).
struct RegionRow: View {
    let region: MenuRegion
    let isOn: Bool
    let note: String?
    let locale: Locale
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 14) {
                Image(region.flagAsset)
                    .resizable()
                    .scaledToFill()
                    .frame(width: 32, height: 32)
                    .clipShape(Circle())
                    .overlay(Circle().strokeBorder(Color.ink.opacity(0.12), lineWidth: 1))
                VStack(alignment: .leading, spacing: 2) {
                    Text(region.name(in: locale))
                        .font(AppFont.pretendard(16, isOn ? .bold : .medium, relativeTo: .body))
                    if let note {
                        Text(note)
                            .font(AppFont.pretendard(12, .regular, relativeTo: .caption))
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
                Spacer(minLength: 8)
                Image(systemName: "checkmark")
                    .font(.system(size: 15, weight: .semibold))
                    .opacity(isOn ? 1 : 0)
            }
            .foregroundStyle(Color.ink)
            .padding(.horizontal, 24)
            .frame(minHeight: 56)
            .contentShape(Rectangle())
        }
        .buttonStyle(RowHighlightStyle())
        .accessibilityAddTraits(isOn ? .isSelected : [])
        .accessibilityIdentifier("locale-region-\(region.code)")
    }
}

private struct RowHighlightStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .background(Color.ink.opacity(configuration.isPressed ? 0.06 : 0))
    }
}

/// 이름으로 찾기. 검색어가 없으면 「가까운 나라」(App Store 나라에 가까운 다섯) 다음 대륙별 이름순.
/// 찾는 말은 그 언어 이름, 영어 이름, 두 글자 코드(`RegionTable.search`).
struct RegionSearchSheet: View {
    let selected: MenuRegion?
    let storefront: MenuRegion?
    let locale: Locale
    let onPick: (MenuRegion) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var query = ""

    private let table = RegionTable.bundled

    var body: some View {
        NavigationStack {
            List {
                if query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    Section(String(localized: "가까운 나라")) {
                        ForEach(table.ordered(table.regions, origin: storefront ?? selected, locale: locale).prefix(5)) { row($0) }
                    }
                    ForEach(continentOrder, id: \.self) { continent in
                        Section(continent.name) {
                            ForEach(table.ordered(table.regions(in: continent), origin: nil, locale: locale)) { row($0) }
                        }
                    }
                } else {
                    let hits = table.ordered(table.search(query, locale: locale), origin: selected ?? storefront, locale: locale)
                    if hits.isEmpty {
                        ContentUnavailableView.search(text: query)
                            .listRowBackground(Color.clear)
                    } else {
                        ForEach(hits) { row($0) }
                    }
                }
            }
            .listStyle(.plain)
            .scrollContentBackground(.hidden)
            .background(Color.wall)
            .navigationTitle(String(localized: "나라 찾기"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(String(localized: "완료")) { dismiss() }
                        .accessibilityIdentifier("locale-search-done")
                }
            }
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: Text("나라 이름 검색"))
        }
        .presentationDetents([.large])
        .presentationBackground(Color.wall)
    }

    private var continentOrder: [Continent] {
        guard let first = (selected ?? storefront)?.continent else { return Continent.allCases }
        return [first] + Continent.allCases.filter { $0 != first }
    }

    private func row(_ item: MenuRegion) -> some View {
        RegionRow(region: item, isOn: item == selected, note: nil, locale: locale) {
            onPick(item)
            dismiss()
        }
        .listRowInsets(EdgeInsets())
        .listRowBackground(Color.wall)
    }
}

/// 언어는 앱 안에서 바꾸지 않는다. iOS 설정의 이 앱 화면으로 보낸다.
private struct LanguageSheet: View {
    let onOpen: () -> Void
    let onCancel: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("언어는\niOS 설정에서 바꿔요")
                .font(AppFont.pretendard(22, .extraBold, relativeTo: .title2))
                .tracking(AppFont.displayTracking(for: 22))
                .lineSpacing(3)
                .fixedSize(horizontal: false, vertical: true)
            Text("설정 › 슈가캡 › 언어")
                .font(AppFont.pretendard(14, .regular, relativeTo: .subheadline))
                .foregroundStyle(.secondary)
                .padding(.top, 10)
            Button(action: onOpen) {
                Text("설정 열기")
                    .ctaLabel()
                    .foregroundStyle(.white)
                    .background(Color.ink, in: Capsule())
            }
            .buttonStyle(PressScaleStyle())
            .padding(.top, 22)
            .accessibilityIdentifier("locale-open-settings")
            Button(action: onCancel) {
                Text("그대로 두기")
                    .font(AppFont.pretendard(14, .medium, relativeTo: .footnote))
                    .foregroundStyle(Color.ink.opacity(0.72))
                    .frame(maxWidth: .infinity)
                    .tapTarget()
            }
            .padding(.top, 4)
        }
        .foregroundStyle(Color.ink)
        .padding(.horizontal, 24)
        .padding(.top, 28)
        .dynamicTypeSize(...DynamicTypeSize.xxLarge)
        .presentationDetents([.height(300)])
        .presentationBackground(Color.wall)
    }
}
