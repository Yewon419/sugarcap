import OSLog
import SwiftData
import SwiftUI
import WidgetKit

/// 설정(SPEC §4.4). 오늘 화면 모서리 버튼으로 여는 시트다(2026-10-05 하단 탭 제거).
/// 2026-10-05 프로토타입 v4 확정 = 네이티브 목록 하나. 하루 기준·조금씩 줄이기는 추이 화면으로 옮겼다(대표님 "설정 탭에 안 어울리는 기능").
/// 2026-11-21 대표님 "설정탭에서 하루 기준 바꿀 수 있게"로 하루 기준 줄을 다시 둔다. 누르면 추이와 같은 하루 기준 화면.
/// 시간 → Pro·복원·소개·개인정보 → 테스트(TestFlight·Debug에서 개발자 모드를 켰을 때만).
struct SettingsView: View {
    /// 오늘 화면이 만든 색인을 그대로 받는다(메뉴 상세정보 검색용, 편의점 색인을 다시 만들지 않는다).
    let catalog: CatalogIndex
    /// 테스트 카드에서 고른 일. 오늘 화면이 시트를 닫은 뒤 실행한다.
    let onTestAction: (SettingsTestAction) -> Void

    @Query private var settingsRows: [AppSettings]
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Group {
                // 설정 행은 루트가 첫 프레임에 만든다(`RootView.ensureSettings`).
                if let settings = settingsRows.first {
                    SettingsContent(settings: settings, catalog: catalog, onTestAction: onTestAction)
                } else {
                    ProgressView()
                }
            }
            .navigationTitle("설정")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("닫기") { dismiss() }
                        .accessibilityIdentifier("settings-close")
                }
            }
        }
    }
}

/// 시각 글자(기기 지역 형식). 하루 경계·마감 시각은 2026-11-03부터 설정에서 못 바꾼다.
enum HourChoices {
    static func label(_ hour: Int) -> String {
        let date = Calendar.current.date(bySettingHour: hour, minute: 0, second: 0, of: Date()) ?? Date()
        return date.formatted(.dateTime.hour())
    }
}

private struct SettingsContent: View {
    @Bindable var settings: AppSettings
    let catalog: CatalogIndex
    let onTestAction: (SettingsTestAction) -> Void

    @State private var showsPaywall = false
    @State private var paywallOrigin = PaywallOrigin.settings
    @State private var showsOnboarding = false
    @State private var showsManual = false
    @State private var isRestoring = false
    @State private var alertMessage: String?
    @State private var isTestBuild = false
    /// 테스트 카드를 여는 개발자 모드. 맨 아래 버전 줄을 7번 연달아 누르면 켜고 끈다(대표님 2026-11-03).
    /// UI 테스트는 실행 인자 `-developerMode YES`로 켠다.
    @AppStorage(DeveloperMode.key) private var isDeveloperMode = false
    @State private var confirmsFirstRun = false
    @State private var confirmsReset = false
    @AppStorage(AppClock.dayOffsetKey, store: SharedDefaults.store) private var dayOffset = 0
    @AppStorage(CloseReminder.enabledKey) private var isReminderOn = false
    @AppStorage(UsageConsent.key) private var consentAnswer: Bool?
    @State private var showsConsentText = false
    @AppStorage("cupSet.sugar", store: SharedDefaults.cupSetStore) private var testSugarCupSet: String?
    @AppStorage("cupSet.caffeine", store: SharedDefaults.cupSetStore) private var testCaffeineCupSet: String?
    /// 테스트 카드의 앱 언어. 빈 문자열 = 기기 설정. 다시 켜야 바뀌어서 화면에 보이는 언어와 다를 수 있다.
    @State private var testAppLanguage = AppLanguageOverride.current() ?? ""
    /// 별명(호감도 Lv7부터, §4.9 2026-10-11). 저장은 기기 설정이라 바꾸면 `renamed`로 행을 다시 그린다.
    @State private var namingSide: CupSide?
    @State private var nicknameDraft = ""
    @State private var renamed = 0
    @State private var showsInventory = false
    @State private var showsMenuInfo = false
    /// 컵 스킨 안내(`CupSkinGuide`) 설정 단계. 보관함 줄 자리(화면 좌표)에 구멍을 낸다.
    @AppStorage(CupSkinGuide.stageKey) private var cupSkinGuideStage = 0
    @AppStorage(CupSkinGuide.countKey) private var cupSkinGuideCount = 3
    @State private var inventoryRowFrame: CGRect = .zero
    @State private var limitSide: CupSide?
    @Query private var goals: [ReductionGoal]
    @Query private var gifts: [GiftEvent]
    @Query private var trades: [TradeOffer]
    /// 「하루 마감법」은 한 번이라도 마감한 뒤에 보인다.
    @Query private var settlements: [DaySettlement]

    @Query private var affinities: [Affinity]
    @Environment(\.modelContext) private var context
    @Environment(ProStore.self) private var pro

    private static let logger = Logger(subsystem: "com.sugarcap.app", category: "settings")

    /// 컵 스킨 안내의 설정 단계: 보관함 줄을 짚고, 누르면 보관함으로 들어간다.
    @ViewBuilder
    private var cupSkinCoach: some View {
        if cupSkinGuideStage == CupSkinGuide.settingsStage, !showsInventory, inventoryRowFrame != .zero {
            CoachSpotlight(
                title: CupSkinGuide.title, index: cupSkinGuideCount - 2, count: cupSkinGuideCount,
                message: "보관함에 모은 컵 스킨이 있어요", hole: inventoryRowFrame
            ) {
                cupSkinGuideStage = CupSkinGuide.inventoryStage
                showsInventory = true
            }
        }
    }

    var body: some View {
        List {
            // 보관함(대표님 2026-10-24). 맨 위 줄, 오른쪽에 병뚜껑 개수.
            Section {
                Button {
                    showsInventory = true
                } label: {
                    HStack {
                        Text("보관함")
                        Spacer()
                        Image(systemName: "seal.fill")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                        Text("\(capCount)").foregroundStyle(.secondary)
                        Image(systemName: "chevron.right")
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(.tertiary)
                    }
                    .rowText()
                    .contentShape(Rectangle())
                    .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { inventoryRowFrame = $0 }
                }
                .accessibilityIdentifier("open-inventory")
            } footer: {
                Text("모은 병뚜껑·컵 스킨·물건을 볼 수 있어요.")
            }

            Section {
                ForEach(CupSide.allCases) { side in
                    Toggle(side.label, isOn: Binding(get: { settings.tracks(side) }, set: { setTracks($0, side) }))
                        // 마지막 하나는 끌 수 없다. 둘 다 끄면 기록할 게 없다.
                        .disabled(settings.tracks(side) && !settings.tracks(side.other))
                        .rowText()
                        .accessibilityIdentifier("track-\(side.rawValue)")
                }
            } header: {
                Text("기록할 것")
            } footer: {
                Text("끈 쪽도 음료 값은 계속 저장돼요. 다시 켜면 지난 기록이 그대로 보여요.")
            }

            Section {
                ForEach(settings.trackedSides) { side in
                    limitRow(side)
                }
            } header: {
                Text("하루 기준")
            }

            // 메뉴 국가(SPEC §9.9). 처음엔 기기 지역을 따르고, 여기서 고르면 그 값으로 굳는다.
            Section {
                Picker(String(localized: "메뉴 국가"), selection: Binding(get: { settings.menuCountry }, set: setMenuCountry)) {
                    ForEach(MenuCountry.allCases, id: \.self) { country in
                        Text(country.name).tag(country)
                    }
                }
                .pickerStyle(.menu)
                .rowText()
                .accessibilityIdentifier("menu-country")
                // 메뉴 상세정보(대표님 2026-12-12). 당·카페인과 공식값인지 추정값인지를 메뉴마다 본다.
                Button {
                    showsMenuInfo = true
                } label: {
                    linkRow(String(localized: "메뉴 상세정보"), trailing: "chevron.right")
                }
                .accessibilityIdentifier("open-menu-info")
            } footer: {
                Text("브랜드와 메뉴가 이 나라 것으로 바뀌어요. 지난 기록은 그대로예요.")
            }

            // 하루가 바뀌는 시각·마감 여는 시각은 고정이다(대표님 2026-11-03 "못 바꾸게 버튼 없애"). 저장 값은 그대로 쓴다.
            Section {
                Toggle("알림", isOn: Binding(get: { isReminderOn }, set: setReminder))
                    .rowText()
                    .accessibilityIdentifier("close-reminder")
            } footer: {
                Text("아침 8시 30분과 오후 2시엔 기록을, 저녁 8시엔 마감을, 밤 10시엔 아직 안 먹였으면 먹이기를 알려 줘요.")
            }

            if !nameableSides.isEmpty {
                Section {
                    ForEach(nameableSides) { side in
                        nicknameRow(side)
                    }
                } header: {
                    Text("별명")
                }
                .id(renamed)
            }

            // 사용설명서(대표님 2026-11-05). 펼치면 안내를 연습 음료로 다시 본다. 「하루 마감법」은 첫 마감 뒤에 붙는다.
            Section {
                DisclosureGroup(isExpanded: $showsManual) {
                    Button {
                        onTestAction(.drinkGuide)
                    } label: {
                        linkRow(String(localized: "음료 기록법"), trailing: "chevron.right")
                    }
                    .accessibilityIdentifier("guide-drink")
                    Button {
                        onTestAction(.cupSkinGuide)
                    } label: {
                        linkRow(String(localized: "컵 스킨 바꾸는 법"), trailing: "chevron.right")
                    }
                    .accessibilityIdentifier("guide-cup-skin")
                    Button {
                        onTestAction(.widgetGuide)
                    } label: {
                        linkRow(String(localized: "위젯 다는 법"), trailing: "chevron.right")
                    }
                    .accessibilityIdentifier("guide-widget")
                    if settlements.contains(where: \.isClosed) {
                        Button {
                            onTestAction(.closeGuide)
                        } label: {
                            linkRow(String(localized: "하루 마감법"), trailing: "chevron.right")
                        }
                        .accessibilityIdentifier("guide-close")
                    }
                } label: {
                    Text("사용설명서").rowText()
                }
            }

            Section {
                // 출시 무료 기간에는 살 것이 없어 Pro 줄·구매 복원을 숨긴다(`LaunchPricing`).
                if !LaunchPricing.everythingFree {
                    proRow
                    Button {
                        restore()
                    } label: {
                        HStack {
                            Text("구매 복원")
                            Spacer()
                            if isRestoring { ProgressView() }
                        }
                        .rowText()
                    }
                    .disabled(isRestoring)
                    .accessibilityIdentifier("restore-purchases")
                }
                Button {
                    showsOnboarding = true
                } label: {
                    linkRow(String(localized: "앱 소개 다시 보기"), trailing: "chevron.right")
                }
                .accessibilityIdentifier("replay-onboarding")
            }

            // 이용 기록 동의(SPEC §9.10, `design/proto/consent.html` 설정 화면). 끄면 확인 없이 바로 꺼지고 쌓인 기록도 지운다.
            Section {
                if let privacy = AppLinks.privacyPolicy {
                    Link(destination: privacy) {
                        linkRow(String(localized: "개인정보처리방침"), trailing: "arrow.up.right")
                    }
                }
                Toggle("이용 기록 제공(선택)", isOn: Binding(get: { consentAnswer == true }, set: setUsageConsent))
                    .rowText()
                    .accessibilityIdentifier("usage-consent")
            } header: {
                Text("개인정보")
            } footer: {
                VStack(alignment: .leading, spacing: 2) {
                    Text("서비스 개선을 위한 이용 기록 수집·이용에 동의합니다.")
                    Button("전문 보기") { showsConsentText = true }
                        .font(AppFont.pretendard(13, .medium, relativeTo: .footnote))
                        .foregroundStyle(Color.ink)
                        .frame(minHeight: 44)
                        .accessibilityIdentifier("consent-text")
                }
            }

            if isTestBuild && isDeveloperMode { testSection }

            // 편의점 음료 출처 표기는 필수다(SPEC §2, 식약처 공공데이터). 편의점이 든 카탈로그(한국)에서만 보인다.
            Section {
            } footer: {
                VStack(spacing: 4) {
                    Text("슈가캡 \(Self.appVersion) · 메뉴 데이터 \(catalog.catalog.builtAtDate?.formatted(date: .abbreviated, time: .omitted) ?? catalog.catalog.builtAt)")
                    if catalog.catalog.brands.contains(where: { $0.id == CatalogIndex.convenienceStoreID }) {
                        Text("편의점 음료: 식품의약품안전처 식품영양성분 데이터베이스")
                    }
                }
                .font(AppFont.pretendard(11, .regular, relativeTo: .caption2))
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity)
                .contentShape(Rectangle())
                .onTapGesture(count: DeveloperMode.tapCount) { toggleDeveloperMode() }
                .accessibilityIdentifier("settings-version")
            }
        }
        .scrollContentBackground(.hidden)
        .background(Color.wall.ignoresSafeArea())
        .overlay { cupSkinCoach }
        .navigationDestination(isPresented: $showsInventory) { InventoryView() }
        .navigationDestination(isPresented: $showsMenuInfo) { MenuInfoView(catalog: catalog) }
        .navigationDestination(item: $limitSide) { side in
            LimitDetailView(side: side)
        }
        .task {
            #if DEBUG
            if UserDefaults.standard.bool(forKey: "screenshotInventory") { showsInventory = true }
            if UserDefaults.standard.string(forKey: "screenshotMenuInfo") != nil { showsMenuInfo = true }
            #endif
            await CloseReminder.refresh()
            isTestBuild = await TestBuild.isActive()
        }
        .confirmationDialog("앱을 초기화할까요?", isPresented: $confirmsReset, titleVisibility: .visible) {
            Button("초기화", role: .destructive) { onTestAction(.resetAll) }
                .accessibilityIdentifier("confirm-reset")
        } message: {
            Text("기록·마감·선물·설정을 전부 지우고 앱 소개부터 다시 시작해요.")
        }
        .confirmationDialog("첫 실행으로 되돌릴까요?", isPresented: $confirmsFirstRun, titleVisibility: .visible) {
            Button("되돌리기", role: .destructive) { onTestAction(.firstRun) }
                .accessibilityIdentifier("confirm-first-run")
        } message: {
            Text("기록은 그대로 두고 앱 소개와 로슈·카인 소개를 처음부터 다시 봐요.")
        }
        .alert(
            "별명",
            isPresented: Binding(get: { namingSide != nil }, set: { if !$0 { namingSide = nil } }),
            presenting: namingSide
        ) { side in
            TextField(side.defaultCharacterName, text: $nicknameDraft)
                .accessibilityIdentifier("settings-nickname-field")
            Button("저장") {
                Nickname.save(nicknameDraft, for: side.characterID)
                renamed += 1
                // 알림 문구는 예약할 때 굳으니 별명을 바꾸면 다시 예약한다(꺼져 있으면 아무것도 안 함).
                Task { await CloseReminder.refresh() }
            }
            .accessibilityIdentifier("settings-nickname-save")
            Button("취소", role: .cancel) {}
        } message: { side in
            Text("\(Nickname.maxLength)자까지예요. 비워 두면 원래 이름(\(side.defaultCharacterName))으로 돌아가요.")
        }
        .sheet(isPresented: $showsPaywall) {
            PaywallView(feature: nil, origin: paywallOrigin)
        }
        .sheet(isPresented: $showsConsentText) {
            ConsentTextSheet()
        }
        .alert(
            alertMessage ?? "",
            isPresented: Binding(get: { alertMessage != nil }, set: { if !$0 { alertMessage = nil } })
        ) {
            Button("확인", role: .cancel) {}
        }
        // 온보딩 화면을 그대로 전체 화면으로 띄운다. 완료 플래그는 건드리지 않는다.
        .fullScreenCover(isPresented: $showsOnboarding) {
            OnboardingView(
                brands: catalog.catalog.brands,
                onStart: { showsOnboarding = false },
                onClose: { showsOnboarding = false }
            )
        }
    }

    /// 켠 면마다 한 줄: 이름 · (줄이는 중) · 지금 기준. 추이 끝줄 `limitLink`와 같은 화면을 연다.
    private func limitRow(_ side: CupSide) -> some View {
        let isReducing = goals.contains { $0.side == side.rawValue }
        return Button {
            limitSide = side
        } label: {
            HStack {
                Text(side.label)
                Spacer()
                if isReducing {
                    Text("줄이는 중").foregroundStyle(.secondary)
                }
                Text("\(Amount.number(side.limit(settings.limits))) \(side.unit)")
                    .monospacedDigit()
                    .foregroundStyle(.secondary)
                Image(systemName: "chevron.right")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(.tertiary)
            }
            .rowText()
            .contentShape(Rectangle())
        }
        .accessibilityIdentifier("settings-limit-\(side.rawValue)")
    }

    private func setTracks(_ isOn: Bool, _ side: CupSide) {
        guard isOn || settings.tracks(side.other) else {
            Self.logger.fault("마지막 남은 기록 면을 끄려 함(\(side.rawValue, privacy: .public)), 무시")
            return
        }
        settings.setTracks(isOn, for: side)
        do {
            try context.save()
            WidgetCenter.shared.reloadAllTimelines()
        } catch {
            Self.logger.error("기록할 것 저장 실패(\(side.rawValue, privacy: .public) \(isOn)): \(String(describing: error), privacy: .public)")
            context.rollback()
            alertMessage = String(localized: "설정을 저장하지 못했어요.")
        }
    }

    /// 루트가 이 값을 보고 카탈로그를 갈아 끼운다. 저장에 실패하면 되돌려 화면과 저장 상태를 맞춘다.
    private func setMenuCountry(_ country: MenuCountry) {
        settings.menuCountryCode = country.rawValue
        do {
            try context.save()
        } catch {
            Self.logger.error("메뉴 국가 저장 실패(\(country.rawValue, privacy: .public)): \(String(describing: error), privacy: .public)")
            context.rollback()
            alertMessage = String(localized: "설정을 저장하지 못했어요.")
        }
    }

    /// App Store 빌드에서는 아무 일도 하지 않는다(테스트 카드가 없는 빌드).
    private func toggleDeveloperMode() {
        guard isTestBuild else { return }
        isDeveloperMode.toggle()
        alertMessage = isDeveloperMode ? String(localized: "개발자 모드를 켰어요.") : String(localized: "개발자 모드를 껐어요.")
    }

    /// 스위치가 바로 움직이게 값부터 바꾸고, 보내기·지우기는 뒤에서 한다.
    private func setUsageConsent(_ on: Bool) {
        consentAnswer = on
        Task { await ConsentPrompt.answer(granted: on) }
    }

    /// 켜면 권한부터 묻는다. 거절돼 있으면 스위치는 꺼진 채로 iOS 설정을 안내한다.
    private func setReminder(_ on: Bool) {
        guard on else {
            CloseReminder.disable()
            UsageReporter.shared?.log(UsageEvents.reminderAnswered(place: .settings, result: .turnedOff))
            return
        }
        Task {
            let granted = await CloseReminder.enable()
            UsageReporter.shared?.log(
                UsageEvents.reminderAnswered(place: .settings, result: granted ? .granted : .denied))
            if !granted {
                alertMessage = String(localized: "iOS 설정 > 슈가캡 > 알림에서 알림을 허용해 주세요.")
            }
        }
    }

    /// 테스트 카드(2026-10-05 프로토 v4). 먹이기·정산·레벨업은 저장 없이 열고, Pro 스위치·대기 자세는 앱을 다시 켜면 원래대로 돌아간다.
    private var testSection: some View {
        Section {
            Button("먹이기 바로 보기") { onTestAction(.feeding) }
                .font(AppFont.pretendard(16, .regular, relativeTo: .body))
                .accessibilityIdentifier("test-feeding")
            Button("어제 정산 바로 보기") { onTestAction(.yesterdayGate) }
                .font(AppFont.pretendard(16, .regular, relativeTo: .body))
                .accessibilityIdentifier("test-yesterday")
            Button("주 목표 축하 바로 보기") { onTestAction(.weekKept) }
                .font(AppFont.pretendard(16, .regular, relativeTo: .body))
                .accessibilityIdentifier("test-week-kept")
            Button("캐릭터 소개 바로 보기") { onTestAction(.companionIntro) }
                .font(AppFont.pretendard(16, .regular, relativeTo: .body))
                .accessibilityIdentifier("test-intro")
            Button("첫날 안내 바로 보기") { onTestAction(.firstDayGuide) }
                .font(AppFont.pretendard(16, .regular, relativeTo: .body))
                .accessibilityIdentifier("test-first-day")
            Button("레벨업 무대 바로 보기") { onTestAction(.levelUp) }
                .font(AppFont.pretendard(16, .regular, relativeTo: .body))
                .accessibilityIdentifier("test-level-up")
            Button("거래 제안 바로 보기") { onTestAction(.trade) }
                .font(AppFont.pretendard(16, .regular, relativeTo: .body))
                .accessibilityIdentifier("test-trade")
            Menu {
                ForEach(StampRehearsal.allCases, id: \.self) { rehearsal in
                    Button(rehearsal.title) { onTestAction(.stampReward(rehearsal)) }
                }
            } label: {
                Text("스탬프 보상 바로 보기")
            }
                .font(AppFont.pretendard(16, .regular, relativeTo: .body))
                .accessibilityIdentifier("test-stamp-reward")
            Button("페이월 바로 보기") {
                paywallOrigin = .testCard
                showsPaywall = true
            }
                .font(AppFont.pretendard(16, .regular, relativeTo: .body))
                .accessibilityIdentifier("test-paywall")
            Button("알림 10초 뒤 보내기") { sendTestReminder() }
                .font(AppFont.pretendard(16, .regular, relativeTo: .body))
                .accessibilityIdentifier("test-reminder")
            // 산 것과 상관없이 켜고 끈다(대표님 2026-10-28). 앱을 다시 켜면 실제 구매 상태로 돌아간다.
            Toggle("Pro 사용", isOn: Binding(get: { pro.isPro }, set: { pro.overridePro($0) }))
                .rowText()
                .accessibilityIdentifier("test-pro")
            affinityStepper(.sugar)
            affinityStepper(.caffeine)
            idlePosePicker(.sugar)
            idlePosePicker(.caffeine)
            cupSetPicker(.sugar, selection: $testSugarCupSet)
            cupSetPicker(.caffeine, selection: $testCaffeineCupSet)
            appLanguagePicker
            Button("첫 실행으로 되돌리기", role: .destructive) { confirmsFirstRun = true }
                .font(AppFont.pretendard(16, .regular, relativeTo: .body))
                .accessibilityIdentifier("test-first-run")
            Button("지난 2달 데이터 채우기") { onTestAction(.fillData) }
                .font(AppFont.pretendard(16, .regular, relativeTo: .body))
                .accessibilityIdentifier("test-fill-data")
            Button { onTestAction(.advanceDay) } label: {
                HStack {
                    Text("하루 넘기기")
                    Spacer()
                    if dayOffset > 0 {
                        Text("+\(dayOffset)일")
                            .foregroundStyle(.secondary)
                            .monospacedDigit()
                    }
                }
            }
            .font(AppFont.pretendard(16, .regular, relativeTo: .body))
            .accessibilityIdentifier("test-advance-day")
            Button("앱 초기화", role: .destructive) { confirmsReset = true }
                .font(AppFont.pretendard(16, .regular, relativeTo: .body))
                .accessibilityIdentifier("test-reset")
            // 버전 줄 7번 누르기와 같은 스위치. 끄면 이 카드가 사라진다.
            Button("개발자 모드 끄기") { isDeveloperMode = false }
                .font(AppFont.pretendard(16, .regular, relativeTo: .body))
                .accessibilityIdentifier("test-developer-off")
        } header: {
            Text("테스트 · 개발자 모드")
        } footer: {
            Text("여기서 연 먹이기와 정산은 기록에 남지 않아요.")
        }
    }

    /// 대기 자세를 바로 고른다(`IdleTestPose`). 해금·컵 단계와 상관없이 그 자세로 선다. 앱을 다시 켜면 자동으로 돌아간다.
    private func idlePosePicker(_ side: CupSide) -> some View {
        let character = side.idleCast.character
        let names = side.idleCast.poseSet?.poses.keys.sorted() ?? []
        let selection = Binding(
            get: { IdleTestPose.shared.pose(for: character) ?? "" },
            set: { IdleTestPose.shared.set($0.isEmpty ? nil : $0, for: character) }
        )
        return Picker(selection: selection) {
            Text("자동").tag("")
            ForEach(names, id: \.self) { name in
                Text(verbatim: name).tag(name)
            }
        } label: {
            Text("\(side.characterName) 대기 자세")
        }
        .rowText()
        .accessibilityIdentifier("test-pose-\(side.rawValue)")
    }

    /// 기기 언어와 상관없이 앱 언어를 고른다(TestFlight 확인용, 대표님 2026-11-15). 앱을 완전히 닫았다가 다시 켜야 바뀐다.
    private var appLanguagePicker: some View {
        Picker(selection: $testAppLanguage) {
            Text("기기 설정").tag("")
            ForEach(AppLanguageOverride.choices, id: \.id) { choice in
                Text(verbatim: choice.name).tag(choice.id)
            }
        } label: {
            Text("앱 언어")
        }
        .rowText()
        .accessibilityIdentifier("test-app-language")
        .onChange(of: testAppLanguage) { _, language in
            AppLanguageOverride.set(language.isEmpty ? nil : language)
            alertMessage = String(localized: "앱을 완전히 닫았다가 다시 켜면 언어가 바뀌어요.")
        }
    }

    /// 가진 것과 상관없이 그 면의 잔을 고른다. 안 가진 잔은 앱을 다시 켜면 기본 잔으로 돌아간다(`CupSetChoice.dropUnowned`).
    private func cupSetPicker(_ side: CupSide, selection: Binding<String?>) -> some View {
        let items = (TradeCatalog.items + TradeCatalog.perks).filter { $0.side == side }
        let binding = Binding(
            get: { selection.wrappedValue.flatMap { TradeCatalog.item($0)?.side == side ? $0 : nil } ?? "" },
            set: { selection.wrappedValue = $0.isEmpty ? nil : $0 }
        )
        return Picker(selection: binding) {
            Text(side.defaultCupSetName).tag("")
            ForEach(items) { item in
                Text(item.name).tag(item.id)
            }
        } label: {
            Text("\(side.characterName) 잔")
        }
        .rowText()
        .accessibilityIdentifier("test-cup-\(side.rawValue)")
    }

    private func sendTestReminder() {
        Task {
            if !(await CloseReminder.sendTest()) {
                alertMessage = String(localized: "iOS 설정 > 슈가캡 > 알림에서 알림을 허용해 주세요.")
            }
        }
    }

    /// 호감도 단계를 바로 바꾼다. 그 단계의 시작 점수로 맞춘다.
    private func affinityStepper(_ side: CupSide) -> some View {
        let level = affinities.first { $0.character == side.characterID }?.level ?? 1
        return Stepper(
            value: Binding(get: { level }, set: { setAffinity(side, level: $0) }),
            in: 1...AffinityMath.maxLevel
        ) {
            HStack {
                Text("\(side.characterName) 호감도")
                Spacer()
                Text("\(level)단계").monospacedDigit().foregroundStyle(.secondary)
            }
        }
        .rowText()
    }

    private func setAffinity(_ side: CupSide, level: Int) {
        do {
            let affinity = try SettlementStore.affinity(for: side, in: context)
            affinity.points = AffinityMath.threshold(level: level)
            try context.save()
        } catch {
            Self.logger.error("호감도 바꾸기 실패(\(side.rawValue, privacy: .public) \(level)): \(String(describing: error), privacy: .public)")
            context.rollback()
            alertMessage = String(localized: "호감도를 바꾸지 못했어요.")
        }
    }

    /// 별명을 붙일 수 있는 캐릭터(호감도 `Nickname.unlockLevel` 이상). Debug `-screenshotNicknameRows YES`면 둘 다.
    private var nameableSides: [CupSide] {
        #if DEBUG
        if UserDefaults.standard.bool(forKey: "screenshotNicknameRows") { return CupSide.allCases }
        #endif
        return CupSide.allCases.filter { side in
            (affinities.first { $0.character == side.characterID }?.level ?? 1) >= Nickname.unlockLevel
        }
    }

    private func nicknameRow(_ side: CupSide) -> some View {
        let nickname = Nickname.stored(side.characterID)
        return Button {
            nicknameDraft = nickname ?? ""
            namingSide = side
        } label: {
            HStack {
                Text(side.defaultCharacterName)
                Spacer()
                Text(nickname ?? String(localized: "별명 붙이기")).foregroundStyle(.secondary)
                Image(systemName: "chevron.right")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(.tertiary)
            }
            .rowText()
            .contentShape(Rectangle())
        }
        .accessibilityIdentifier("settings-nickname-\(side.characterID)")
    }

    /// 병뚜껑 잔액(보관함 줄, §4.10).
    private var capCount: Int {
        CapBalance.current(gifts: gifts, trades: trades)
    }

    @ViewBuilder
    private var proRow: some View {
        if pro.isPro {
            HStack {
                Text("슈가캡 Pro")
                Spacer()
                Text("사용 중").foregroundStyle(.secondary)
            }
            .rowText()
            .accessibilityElement(children: .combine)
        } else {
            Button {
                paywallOrigin = .settings
                showsPaywall = true
            } label: {
                HStack {
                    Text("슈가캡 Pro")
                    Spacer()
                    Text("알아보기").foregroundStyle(.secondary)
                    Image(systemName: "chevron.right")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(.tertiary)
                }
                .rowText()
                .contentShape(Rectangle())
            }
            .accessibilityIdentifier("open-paywall")
        }
    }

    private func linkRow(_ title: String, trailing: String) -> some View {
        HStack {
            Text(title)
            Spacer()
            Image(systemName: trailing)
                .font(.footnote.weight(.semibold))
                .foregroundStyle(.tertiary)
        }
        .rowText()
        .contentShape(Rectangle())
    }

    /// 결과를 이 화면에서 바로 알린다. 페이월 밖에서는 `store.failure`가 그려지지 않는다.
    private func restore() {
        isRestoring = true
        Task {
            await pro.restore()
            isRestoring = false
            alertMessage = pro.isPro ? String(localized: "구매를 복원했어요.") : (pro.failure ?? String(localized: "복원할 구매가 없어요."))
        }
    }

    private static var appVersion: String {
        let info = Bundle.main.infoDictionary
        let version = info?["CFBundleShortVersionString"] as? String ?? "?"
        let build = info?["CFBundleVersion"] as? String ?? "?"
        return "\(version) (\(build))"
    }
}

extension View {
    /// 목록 행 글자. 버튼 행이 액센트 색으로 칠해지지 않게 잉크로 둔다. 설정 아래 화면(메뉴 상세정보)도 쓴다.
    func rowText() -> some View {
        font(AppFont.pretendard(16, .regular, relativeTo: .body))
            .foregroundStyle(Color.ink)
    }
}
