import SwiftUI

/// 설정 > 메뉴 상세정보(SPEC §4.4, 대표님 2026-12-12 "들어가면 당, 카페인, 그리고 추정값인지 등을 볼 수 있게").
/// 브랜드 목록 → 메뉴 목록 → 메뉴 상세를 설정 스택에 푸시한다. 기록 화면 숫자 옆에서 뺀 "추정" 여부와
/// 브랜드 잔 기준 안내(추정치 안내 포함)를 여기서 본다. 지금 고른 메뉴 국가의 카탈로그만 보인다.
/// 참고 화면이라 당·카페인 순 정렬·순위·비교는 두지 않는다(SPEC §1). 목록 줄에도 수치를 싣지 않는다.
struct MenuInfoView: View {
    let catalog: CatalogIndex

    @State private var openBrand: Brand?

    var body: some View {
        List {
            Section {
                ForEach(catalog.catalog.brands) { brand in
                    Button {
                        openBrand = brand
                    } label: {
                        HStack(spacing: 12) {
                            BrandBadge(brand: brand, size: 32)
                            Text(brand.name)
                            Spacer()
                            Text(catalog.drinks(brandID: brand.id).count.formatted())
                                .monospacedDigit()
                                .foregroundStyle(.secondary)
                            MenuInfoChevron()
                        }
                        .rowText()
                        .contentShape(Rectangle())
                    }
                    .accessibilityIdentifier("menu-info-brand-\(brand.id)")
                }
            }
        }
        .scrollContentBackground(.hidden)
        .background(Color.wall.ignoresSafeArea())
        .navigationTitle("메뉴 상세정보")
        .navigationBarTitleDisplayMode(.inline)
        .navigationDestination(item: $openBrand) { brand in
            MenuInfoBrandView(brand: brand, catalog: catalog)
        }
        .task {
            #if DEBUG
            // CI 스크린샷: `-screenshotMenuInfo bluebottle`이면 그 브랜드 메뉴 목록까지 연다.
            if let id = UserDefaults.standard.string(forKey: "screenshotMenuInfo"), let brand = catalog.brand(id: id) {
                openBrand = brand
            }
            #endif
        }
    }
}

/// 한 브랜드의 메뉴 목록. 검색은 기록 화면 브랜드 메뉴와 같은 규칙이고, 편의점처럼 메뉴가 많으면 검색부터 보여 준다.
/// 브랜드 잔 기준 안내는 여기선 추정치 안내까지 그대로 보인다(`Brand.servingNote`).
private struct MenuInfoBrandView: View {
    let brand: Brand
    let catalog: CatalogIndex

    @State private var query = ""
    @State private var openDrink: Drink?

    private var drinks: [Drink] { catalog.drinks(brandID: brand.id) }
    private var isSearchFirst: Bool { drinks.count > BrandMenuView.searchFirstThreshold }

    var body: some View {
        List {
            Section {
                SearchField(prompt: isSearchFirst ? String(localized: "제품 이름 검색") : String(localized: "메뉴 검색"), text: $query)
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets(top: 0, leading: 0, bottom: 0, trailing: 0))
            }
            Section {
                rows
            } footer: {
                VStack(alignment: .leading, spacing: 4) {
                    Text(brand.servingNote)
                    if brand.id == CatalogIndex.convenienceStoreID {
                        Text("편의점 음료: 식품의약품안전처 식품영양성분 데이터베이스")
                    }
                }
            }
        }
        .scrollContentBackground(.hidden)
        .background(Color.wall.ignoresSafeArea())
        .scrollDismissesKeyboard(.immediately)
        .navigationTitle(brand.name)
        .navigationBarTitleDisplayMode(.inline)
        .navigationDestination(item: $openDrink) { drink in
            MenuInfoDrinkView(drink: drink, brand: brand)
        }
        .task {
            #if DEBUG
            if let id = UserDefaults.standard.string(forKey: "screenshotMenuInfoDrink"), let drink = drinks.first(where: { $0.id == id }) {
                openDrink = drink
            }
            #endif
        }
    }

    @ViewBuilder
    private var rows: some View {
        let isQueryEmpty = DrinkQuery(query).isEmpty
        if isSearchFirst, isQueryEmpty {
            Text("제품 이름으로 찾아 주세요. 띄어쓰기는 상관없어요. 예: 바나나맛우유")
                .font(AppFont.pretendard(13, .regular, relativeTo: .footnote))
                .foregroundStyle(.secondary)
        } else {
            let found = isQueryEmpty ? drinks : catalog.drinks(brandID: brand.id, matching: DrinkQuery(query))
            let shown = isSearchFirst ? Array(found.prefix(BrandMenuView.searchFirstLimit)) : found
            if shown.isEmpty {
                Text("맞는 메뉴가 없어요.")
                    .font(AppFont.pretendard(13, .regular, relativeTo: .footnote))
                    .foregroundStyle(.secondary)
            }
            ForEach(shown) { drink in
                Button {
                    openDrink = drink
                } label: {
                    HStack(spacing: 12) {
                        LiquidBadge(color: drink.liquid, size: 36)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(drink.name)
                                .foregroundStyle(Color.ink)
                            if let meta = Self.meta(drink) {
                                Text(meta)
                                    .font(AppFont.pretendard(12, .regular, relativeTo: .caption))
                                    .foregroundStyle(.secondary)
                            }
                        }
                        Spacer()
                        MenuInfoChevron()
                    }
                    .font(AppFont.pretendard(16, .regular, relativeTo: .body))
                    .contentShape(Rectangle())
                }
                .accessibilityIdentifier("menu-info-drink-\(drink.id)")
            }
            if isSearchFirst, found.count > BrandMenuView.searchFirstLimit {
                Text("\(found.count.formatted())개 중 \(BrandMenuView.searchFirstLimit)개만 보여요. 이름을 더 입력해 주세요.")
                    .font(AppFont.pretendard(13, .regular, relativeTo: .footnote))
                    .foregroundStyle(.secondary)
            }
        }
    }

    /// 온도 · 첫 사이즈(기록 화면 브랜드 메뉴 줄과 같다).
    private static func meta(_ drink: Drink) -> String? {
        let parts = [drink.temperatureLabel, drink.servings.first.map { Serving.displaySize($0.sizeLabel) }]
            .compactMap { $0 }
            .filter { !$0.isEmpty }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }
}

/// 메뉴 한 잔의 상세. 사이즈마다 당·카페인과, 값마다 브랜드 공식값인지 추정값인지(`Serving.isEstimated(_:)`).
/// 추정은 면 단위라(게시 브랜드는 빈 쪽만 채운다) 잔 단위로 묶지 않고 값 옆에 붙인다. 값이 없으면 "미공개".
private struct MenuInfoDrinkView: View {
    let drink: Drink
    let brand: Brand

    var body: some View {
        List {
            Section {
                HStack(spacing: 14) {
                    LiquidBadge(color: drink.liquid, size: 52)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(drink.name)
                            .font(AppFont.pretendard(20, .bold, relativeTo: .title3))
                            .foregroundStyle(Color.ink)
                            .accessibilityAddTraits(.isHeader)
                        Text(brand.name)
                            .font(AppFont.pretendard(13, .regular, relativeTo: .footnote))
                            .foregroundStyle(.secondary)
                    }
                }
                .padding(.vertical, 4)
                .accessibilityElement(children: .combine)
                if let nameEn = drink.nameEn, !nameEn.isEmpty, nameEn != drink.name {
                    MenuInfoRow(title: String(localized: "영문 이름"), value: nameEn)
                }
                if !drink.category.isEmpty {
                    MenuInfoRow(title: String(localized: "분류"), value: drink.category)
                }
                if let temperature = drink.temperatureLabel {
                    MenuInfoRow(title: String(localized: "온도"), value: temperature)
                }
            }

            ForEach(drink.servings) { serving in
                Section {
                    MenuInfoRow(
                        title: CupSide.sugar.label, value: Self.amount(serving.sugarG, .sugar),
                        source: Self.source(serving.sugarG, serving.isEstimated(.sugar))
                    )
                    if serving.caffeineVariants.isEmpty {
                        MenuInfoRow(
                            title: CupSide.caffeine.label, value: Self.amount(serving.caffeineMg, .caffeine),
                            source: Self.source(serving.caffeineMg, serving.isEstimated(.caffeine))
                        )
                    } else {
                        // 원두에 따라 카페인이 갈리는 잔(더벤티). 변형마다 한 줄.
                        ForEach(serving.caffeineVariants, id: \.label) { variant in
                            MenuInfoRow(
                                title: "\(CupSide.caffeine.label) · \(variant.label)",
                                value: Self.amount(variant.caffeineMg, .caffeine),
                                source: Self.source(variant.caffeineMg, serving.isEstimated(.caffeine))
                            )
                        }
                    }
                    if let range = serving.caffeineRange {
                        MenuInfoRow(title: String(localized: "카페인 구간"), value: "\(range.numbers) \(CupSide.caffeine.unit)")
                    }
                } header: {
                    Text(verbatim: Self.sizeTitle(serving))
                        .textCase(nil)
                }
            }

            Section {
                Text(brand.servingNote)
                    .font(AppFont.pretendard(15, .regular, relativeTo: .subheadline))
                    .foregroundStyle(Color.ink)
                if brand.id == CatalogIndex.convenienceStoreID {
                    Text("편의점 음료: 식품의약품안전처 식품영양성분 데이터베이스")
                        .font(AppFont.pretendard(15, .regular, relativeTo: .subheadline))
                        .foregroundStyle(Color.ink)
                }
            } header: {
                Text("브랜드 안내")
            }
        }
        .scrollContentBackground(.hidden)
        .background(Color.wall.ignoresSafeArea())
        .navigationTitle("")
        .navigationBarTitleDisplayMode(.inline)
    }

    /// "Tall · 355 ml". 용량을 게시하지 않은 잔은 사이즈 이름만.
    private static func sizeTitle(_ serving: Serving) -> String {
        let size = Serving.displaySize(serving.sizeLabel)
        guard let volume = serving.volumeMl else { return size }
        return "\(size) · \(volume.formatted()) ml"
    }

    private static func amount(_ value: Double?, _ side: CupSide) -> String {
        guard let value else { return String(localized: "미공개") }
        return "\(Amount.number(value)) \(side.unit)"
    }

    /// 값이 있을 때만 공식/추정을 붙인다. 미공개 값엔 붙이지 않는다.
    private static func source(_ value: Double?, _ isEstimated: Bool) -> String? {
        guard value != nil else { return nil }
        return isEstimated ? String(localized: "추정") : String(localized: "공식")
    }
}

/// 상세 한 줄: 이름 왼쪽, 값 오른쪽, 값 뒤에 작은 보조 글자(공식/추정). 큰 글자에선 값을 이름 아래로 내린다.
private struct MenuInfoRow: View {
    let title: String
    let value: String
    var source: String?

    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        let layout = typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 4))
            : AnyLayout(HStackLayout(alignment: .firstTextBaseline, spacing: 8))
        layout {
            Text(title)
                .foregroundStyle(Color.ink)
            if !typeSize.isAccessibilitySize { Spacer(minLength: 8) }
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text(value)
                    .monospacedDigit()
                    .foregroundStyle(Color.ink)
                if let source {
                    Text(source)
                        .font(AppFont.pretendard(13, .regular, relativeTo: .footnote))
                        .foregroundStyle(.secondary)
                }
            }
        }
        .font(AppFont.pretendard(16, .regular, relativeTo: .body))
        .accessibilityElement(children: .combine)
    }
}

private struct MenuInfoChevron: View {
    var body: some View {
        Image(systemName: "chevron.right")
            .font(.footnote.weight(.semibold))
            .foregroundStyle(.tertiary)
    }
}
